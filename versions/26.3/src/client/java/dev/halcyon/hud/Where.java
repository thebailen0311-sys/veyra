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
		now = told != null ? told : found != null ? found : UNKNOWN;
	}

	/** The name the machine behind the address goes by; big hosts put the city into it. */
	private static void lookUp(Minecraft mc) {
		if (mc.getConnection() == null || !(mc.getConnection().getConnection().getRemoteAddress() instanceof InetSocketAddress at) || at.getAddress() == null) return;
		String asked = host;
		Thread t = new Thread(() -> {
			Place p = address(at.getAddress().getCanonicalHostName().toLowerCase(Locale.ROOT));
			if (p != null && asked.equals(host)) found = p;
		}, "Veyra region");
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
		if (side == null) return null;
		for (var line : board.listPlayerScores(side)) {
			Component text = line.display() != null ? line.display() : PlayerTeam.formatNameForTeam(board.getPlayersTeam(line.owner()), Component.literal(line.owner()));
			p = read(text);
			if (p != null) return p;
		}
		return null;
	}

	private static Place read(Component text) {
		if (text == null) return null;
		for (String line : text.getString().split("\n")) {
			// Two letters mean little by themselves: they count behind "Region:" or with a direction or number.
			Matcher label = LABEL.matcher(line), m = WRITTEN.matcher(line);
			if (label.find()) {
				Matcher in = WRITTEN.matcher(label.group(1));
				if (in.find()) return place(in);
			}
			while (m.find()) if (m.group(2) != null || m.group(3) != null && m.group(3).startsWith("#") || m.group(1).length() > 4) return place(m);
		}
		return null;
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
		for (String part : name.split("[.\\-_0-9]+")) {
			Place p = switch (part) {
				case "fra", "frankfurt", "de", "fsn", "nbg", "nuremberg", "falkenstein", "dus", "muc", "ber" -> named("eu", "central", "");
				case "ams", "amsterdam", "nl" -> named("eu", "west", "");
				case "lon", "london", "lhr", "uk" -> new Place("gb", "EU West", "");
				case "par", "paris", "cdg", "gra", "rbx", "sbg", "fr" -> new Place("fr", "EU West", "");
				case "waw", "warsaw", "pl" -> named("eu", "east", "");
				case "hel", "helsinki", "fi", "sto" -> named("eu", "north", "");
				case "eu", "europe" -> named("eu", "", "");
				case "nyc", "ewr", "ash", "iad", "atl", "mia", "bhs", "east" -> named("us", "east", "");
				case "dal", "dallas", "dfw", "chi", "ord", "chicago", "stl" -> named("us", "central", "");
				case "lax", "sjc", "sea", "sfo", "pdx", "west" -> named("us", "west", "");
				case "na", "us", "usa" -> named("na", "", "");
				case "sin", "sg", "singapore", "hkg", "asia", "as" -> named("asia", "", "");
				case "tyo", "nrt", "tokyo", "jp" -> named("asia", "east", "");
				case "syd", "sydney", "mel", "oce", "au" -> named("oce", "", "");
				case "gru", "br", "sao" -> named("sa", "", "");
				default -> null;
			};
			if (p != null) return p;
		}
		return null;
	}
}
