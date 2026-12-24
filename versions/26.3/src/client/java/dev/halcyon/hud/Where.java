package dev.halcyon.hud;

import dev.halcyon.mixin.TabListAccessor;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Finds out which region you are playing in. Servers with several of them write it into the tab list or the
 * sidebar; others give it away in their address or in the name of the machine behind it. Nothing is sent to
 * anyone but the DNS server you use anyway.
 */
final class Where {
	record Place(String flag, String name, String shard) {
	}

	static final Place UNKNOWN = new Place("", "Unknown region", ""), HOME = new Place("", "Singleplayer", "");
	private static final Pattern WRITTEN = Pattern.compile("(?<![a-z])(eu|europe|na|us|usa|north america|as|asia|oce|oceania|au|australia|sa|south america)[\\s_-]*(central|east|west|north|south|southeast)?(?![a-z])[\\s_-]*(#\\s?\\d+|\\d{1,3})?", Pattern.CASE_INSENSITIVE);
	private static final Pattern LABEL = Pattern.compile("(?:region|location|server|shard|proxy|node)\\W{0,4}([a-z ]{2,20}#?\\d*)", Pattern.CASE_INSENSITIVE);
	private static final Pattern SHORT = Pattern.compile("(?<![A-Za-z])(EU|NA|OCE|AU|ASIA)(?![A-Za-z])[\\s_-]*(#\\s?\\d+|\\d{1,3}(?!\\d))?"), PLACES = Pattern.compile("(?i)(?<![a-z])(frankfurt|germany|nuremberg|falkenstein|amsterdam|netherlands|london|paris|france|warsaw|poland|helsinki|finland|stockholm|sweden|new york|virginia|ashburn|miami|dallas|texas|chicago|los angeles|california|seattle|singapore|tokyo|japan|sydney|australia|melbourne|sao paulo|brazil)(?![a-z])");
	private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
	private static String host = "";
	private static volatile Place found;
	private static Place now = HOME;
	private static int wait;

	private Where() {
	}

	static Place get() {
		return now;
	}

	static void tick() {
		if (--wait > 0) return;
		wait = 40;
		Minecraft mc = Minecraft.getInstance();
		if (mc.isLocalServer() || mc.getCurrentServer() == null) {
			now = HOME;
			host = "";
			return;
		}
		String ip = mc.getCurrentServer().ip.toLowerCase(Locale.ROOT).split(":")[0];
		if (!ip.equals(host)) {
			host = ip;
			found = address(ip);
			if (found == null) lookUp(mc);
		}
		Place told = written(mc);
		now = told != null ? told : found != null ? found : near(mc);
	}

	/** Nobody says where it is: your time zone tells where you are, your ping how far away the server is. */
	private static Place near(Minecraft mc) {
		var info = mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		if (info == null || info.getLatency() <= 0) return UNKNOWN;
		return near(java.time.ZoneId.systemDefault().getId(), java.util.TimeZone.getDefault().getRawOffset() / 3600000.0, info.getLatency());
	}

	private static Place near(String zone, double hours, int ping) {
		String[] by;
		int[] upTo;
		if (zone.startsWith("Australia") || zone.startsWith("Pacific/A") || hours >= 9.5) {
			by = new String[] {"oce", "asia", "us west", "us east", "eu"};
			upTo = new int[] {80, 145, 195, 245};
		} else if (hours >= 5) {
			by = new String[] {"asia", "oce", "eu", "us west"};
			upTo = new int[] {90, 140, 200};
		} else if (hours >= -1) {
			by = new String[] {"eu", "us east", "us west", "asia", "oce"};
			upTo = new int[] {70, 125, 170, 240};
		} else if (hours > -5.5 && hours < -4.5) {
			by = new String[] {"us east", "us west", "eu", "asia"};
			upTo = new int[] {50, 80, 150};
		} else if (hours >= -4.5) {
			by = new String[] {"sa", "us east", "eu"};
			upTo = new int[] {70, 170};
		} else {
			by = new String[] {"us west", "us east", "eu", "asia"};
			upTo = new int[] {45, 90, 160};
		}
		int i = 0;
		while (i < upTo.length && ping > upTo[i]) i++;
		String[] p = by[i].split(" ");
		Place at = named(p[0], p.length > 1 ? p[1] : "", "");
		return new Place(at.flag(), "≈ " + at.name(), "");
	}

	/** The name the machine behind the address goes by; big hosts put the city into it. */
	private static void lookUp(Minecraft mc) {
		if (mc.getConnection() == null || !(mc.getConnection().getConnection().getRemoteAddress() instanceof InetSocketAddress at) || at.getAddress() == null) return;
		String asked = host;
		Thread t = new Thread(() -> {
			Place p = address(at.getAddress().getCanonicalHostName().toLowerCase(Locale.ROOT));
			if (p != null && asked.equals(host)) found = p;
		}, "Glasune region");
		t.setDaemon(true);
		t.start();
	}

	private static Place written(Minecraft mc) {
		var tab = (TabListAccessor) mc.gui.hud.getTabList();
		Place p = read(tab.halcyon$header());
		if (p == null) p = read(tab.halcyon$footer());
		if (p != null) return p;
		var board = mc.level.getScoreboard();
		var side = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (side != null) for (var line : board.listPlayerScores(side)) {
			Component text = line.display() != null ? line.display() : PlayerTeam.formatNameForTeam(board.getPlayersTeam(line.owner()), Component.literal(line.owner()));
			p = read(text);
			if (p != null) return p;
		}
		return read(mc.getCurrentServer().motd);
	}

	private static Place read(Component text) {
		if (text == null) return null;
		for (String raw : text.getString().split("\n")) {
			String line = plain(raw);
			// Two letters mean little by themselves: they count behind "Region:" or with a direction or number.
			Matcher label = LABEL.matcher(line), m = WRITTEN.matcher(line);
			if (label.find()) {
				Matcher in = WRITTEN.matcher(label.group(1));
				if (in.find()) return place(in);
			}
			while (m.find()) if (m.group(2) != null || m.group(3) != null && m.group(3).startsWith("#") || m.group(1).length() > 4) return place(m);
			Matcher city = PLACES.matcher(line);
			if (city.find()) return address(city.group(1).toLowerCase(Locale.ROOT).replace(' ', '~'));
			Matcher two = SHORT.matcher(line);
			// In a whole sentence two capitals can be anything.
			if (line.strip().length() <= 40 && two.find()) return named(two.group(1).toLowerCase(Locale.ROOT), "", two.group(2) == null ? "" : "#" + two.group(2).replaceAll("\\D", ""));
		}
		return null;
	}

	/** Many servers write in small capitals. */
	private static String plain(String s) {
		StringBuilder b = new StringBuilder(s.length());
		for (char c : s.toCharArray()) {
			int i = SMALL.indexOf(c);
			b.append(i < 0 || c == 'x' ? c : (char) ('A' + i));
		}
		return b.toString();
	}

	private static Place place(Matcher m) {
		String area = m.group(1).toLowerCase(Locale.ROOT), side = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT), shard = m.group(3) == null ? "" : "#" + m.group(3).replaceAll("\\D", "");
		return named(area, side, shard);
	}

	private static Place named(String area, String side, String shard) {
		String big = side.isEmpty() ? "" : " " + Character.toUpperCase(side.charAt(0)) + side.substring(1);
		return switch (area) {
			case "eu", "europe" -> new Place(side.equals("central") ? "de" : side.equals("west") ? "nl" : side.equals("east") ? "pl" : side.equals("north") ? "fi" : "eu", side.isEmpty() ? "Europe" : "EU" + big, shard);
			case "na", "us", "usa", "north america" -> new Place("us", side.isEmpty() ? "North America" : (area.startsWith("us") ? "US" : "NA") + big, shard);
			case "as", "asia" -> new Place(side.isEmpty() || side.contains("south") ? "sg" : "jp", "Asia" + big, shard);
			case "sa", "south america" -> new Place("br", "South America", shard);
			default -> new Place("au", "Oceania", shard);
		};
	}

	/** Host names: cities, airport codes and the names the big hosts give their regions. */
	private static Place address(String name) {
		Matcher cloud = Pattern.compile("(eu|us|ap|sa|ca|na)-(central|east|west|north|south|southeast|northeast)").matcher(name);
		if (cloud.find()) {
			String a = cloud.group(1), s = cloud.group(2);
			if (a.equals("ap")) return s.equals("northeast") ? named("asia", "east", "") : named("asia", "southeast", "");
			return named(a.equals("ca") ? "na" : a, s, "");
		}
		Place wide = name.contains("oceania") || name.contains("australia") || name.startsWith("auc") ? named("oce", "", "") : null;
		for (String part : name.split("[.\\-_0-9]+")) {
			Place p = switch (part) {
				case "fra", "frankfurt", "de", "fsn", "nbg", "nuremberg", "falkenstein", "dus", "muc", "ber", "germany" -> named("eu", "central", "");
				case "ams", "amsterdam", "nl", "netherlands" -> named("eu", "west", "");
				case "lon", "london", "lhr", "uk" -> new Place("gb", "EU West", "");
				case "par", "paris", "cdg", "gra", "rbx", "sbg", "fr", "france" -> new Place("fr", "EU West", "");
				case "waw", "warsaw", "pl", "poland" -> named("eu", "east", "");
				case "hel", "helsinki", "fi", "sto", "finland", "stockholm", "sweden" -> named("eu", "north", "");
				case "eu", "europe" -> named("eu", "", "");
				case "nyc", "ewr", "ash", "iad", "atl", "mia", "bhs", "east", "new~york", "virginia", "ashburn", "miami" -> named("us", "east", "");
				case "dal", "dallas", "dfw", "chi", "ord", "chicago", "stl", "texas" -> named("us", "central", "");
				case "lax", "sjc", "sea", "sfo", "pdx", "west", "los~angeles", "california", "seattle" -> named("us", "west", "");
				case "na", "us", "usa" -> named("na", "", "");
				case "sin", "sg", "singapore", "hkg", "asia", "as" -> named("asia", "", "");
				case "tyo", "nrt", "tokyo", "jp", "japan" -> named("asia", "east", "");
				case "syd", "sydney", "mel", "oce", "au", "australia", "melbourne", "oceania" -> named("oce", "", "");
				case "gru", "br", "sao", "brazil", "sao~paulo" -> named("sa", "", "");
				default -> null;
			};
			// "eu" is good, "poland" behind it is better.
			if (p != null && !part.equals("eu") && !part.equals("europe") && !part.equals("na") && !part.equals("us") && !part.equals("usa")) return p;
			if (p != null && wide == null) wide = p;
		}
		return wide;
	}
}
