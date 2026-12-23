package dev.halcyon.bot;

import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Lets bots duel each other as fast as the computer can, and moves the {@link Tactics} toward whatever wins.
 * Each generation tries several variations against the current best; the better a variation did, the more of it
 * is kept. Only used by the tests, never while you play.
 */
public final class Trainer {
	private static final int PAIRS = 12, LONGEST = 2400;
	private final MinecraftServer server;
	private final ServerLevel level;
	private final int kit;
	private static final String[] KITS = {"spear mace", "mace", "rocket mace"};
	private final Random random = new Random(7);
	private final double x0, y0, z0;
	private final Consumer<String> say;
	private final Ring[] rings = new Ring[PAIRS];
	private long ticks;
	private int serial;

	/** One duel after the other at one spot. */
	private final class Ring {
		final double x;
		BotPlayer a, b;
		Tactics first, second;
		Skill skillA, skillB;
		int age, games, want;
		double score;

		Ring(int index) {
			x = x0 + 2000 + index * 160;
		}

		void set(Tactics first, Tactics second, Skill skillA, Skill skillB, int want) {
			this.first = first;
			this.second = second;
			this.skillA = skillA;
			this.skillB = skillB;
			this.want = want;
			games = 0;
			score = 0;
			clear();
		}

		void clear() {
			if (a != null) server.getPlayerList().remove(a);
			if (b != null) server.getPlayerList().remove(b);
			a = b = null;
		}

		boolean done() {
			return games >= want;
		}

		void step() {
			if (done()) return;
			if (a == null) {
				a = spawn(x, first, skillA);
				b = spawn(x + 7, second, skillB);
				age = 0;
			}
			a.brain.setTarget(b);
			b.brain.setTarget(a);
			boolean over = !a.isAlive() || !b.isAlive() || a.isRemoved() || b.isRemoved();
			if (!over && ++age < LONGEST) return;
			double mine = worth(a), theirs = worth(b);
			score += over ? mine > theirs ? 1 : mine < theirs ? 0 : 0.5 : 0.5 + Math.max(-0.35, Math.min(0.35, (mine - theirs) / 100));
			games++;
			clear();
		}

		private double worth(BotPlayer p) {
			return !p.isAlive() || p.isRemoved() ? -1 : p.getHealth() + p.getAbsorptionAmount() + 20 * p.getInventory().countItem(Items.TOTEM_OF_UNDYING);
		}
	}

	private Trainer(MinecraftServer server, int kit, double x, double y, double z, Consumer<String> say) {
		this.server = server;
		this.level = server.overworld();
		this.kit = kit;
		this.x0 = x;
		this.y0 = y;
		this.z0 = z;
		this.say = say;
		for (int i = 0; i < PAIRS; i++) rings[i] = new Ring(i);
	}

	private BotPlayer spawn(double x, Tactics tactics, Skill skill) {
		String name = "t" + serial++;
		GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID("halcyon:" + name), name);
		ClientInformation info = new ClientInformation("en_us", 3, ChatVisiblity.HIDDEN, false, 127, HumanoidArm.RIGHT, false, false, ParticleStatus.MINIMAL);
		BotPlayer p = new BotPlayer(server, level, profile, info, skill);
		p.snapTo(x, y0, z0, 0, 0);
		FakeConnection line = new FakeConnection();
		server.getPlayerList().placeNewPlayer(line, p, CommonListenerCookie.createInitial(profile, false));
		line.attach(p);
		p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		p.setGameMode(GameType.SURVIVAL);
		p.snapTo(x, y0, z0, 0, 0);
		p.setDeltaMovement(0, 0, 0);
		Kit.give(p, skill.totems(), kit);
		p.brain.tactics = tactics;
		return p;
	}

	private void play(long until) {
		while (System.nanoTime() < until) {
			boolean busy = false;
			for (Ring r : rings) {
				r.step();
				busy |= !r.done();
			}
			if (!busy) return;
			level.tick(() -> true);
			while (level.getChunkSource().pollTask()) {
			}
			ticks++;
		}
	}

	/** The share of points the first side takes over this many duels. */
	private double match(Tactics a, Skill sa, Tactics b, Skill sb, int games) {
		for (Ring r : rings) r.set(a, b, sa, sb, Math.max(1, games / PAIRS));
		play(Long.MAX_VALUE);
		return Arrays.stream(rings).mapToDouble(r -> r.score / r.games).average().orElse(0);
	}

	/** Loads the arenas; give the world a few seconds after this. */
	public static void prepare(MinecraftServer server, double x, double z) {
		for (int i = 0; i < PAIRS; i++) {
			int cx = (int) (x + 2000 + i * 160) >> 4, cz = (int) z >> 4;
			for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) server.overworld().setChunkForced(cx + dx, cz + dz, true);
		}
	}

	/** Server thread. Trains for this long, then checks the result against where it started. */
	public static void train(MinecraftServer server, int kit, double x, double y, double z, double minutes, Path file, Consumer<String> say) {
		Trainer t = new Trainer(server, kit, x, y, z, say);
		try {
			t.run(minutes, file);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		} finally {
			for (Ring r : t.rings) r.clear();
		}
	}

	/** How the trained bot of the highest level does against each other level. */
	public static void ladder(MinecraftServer server, int kit, double x, double y, double z, int games, Consumer<String> say) {
		Trainer t = new Trainer(server, kit, x, y, z, say);
		Tactics best = Tactics.of(kit);
		Skill top = even(Skill.ALL[Skill.ALL.length - 1]);
		for (Skill s : Skill.ALL) say.accept(KITS[kit] + ": " + top.name() + " takes " + Math.round(t.match(best, top, best, even(s), games) * 100) + "% of the points against " + s.name());
		for (Ring r : t.rings) r.clear();
	}

	private static Skill even(Skill s) {
		return new Skill(s.name(), s.bot(), s.reaction(), s.turn(), s.error(), s.technique(), 2);
	}

	private void run(double minutes, Path file) throws java.io.IOException {
		Skill skill = new Skill("Training", "", 0, 140, 0.04F, 1, 1);
		Tactics start = new Tactics(), mean = Tactics.of(kit).copy();
		long begin = System.nanoTime(), end = begin + (long) (minutes * 60E9);
		double sigma = 0.12;
		int generation = 0, duels = 0;
		while (System.nanoTime() < end) {
			double[][] tries = new double[PAIRS][];
			for (int i = 0; i < PAIRS; i++) {
				// Every idea is tried together with its opposite, which cancels most of the luck.
				tries[i] = i % 2 == 0 ? Tactics.noise(random) : Arrays.stream(tries[i - 1]).map(v -> -v).toArray();
				rings[i].set(mean.moved(tries[i], sigma), mean, skill, skill, 10);
			}
			play(Long.MAX_VALUE);
			duels += PAIRS * 10;
			List<Integer> order = new ArrayList<>();
			for (int i = 0; i < PAIRS; i++) order.add(i);
			order.sort(Comparator.comparingDouble(i -> -rings[i].score));
			double[] step = new double[Tactics.Knob.values().length];
			double sum = 0;
			for (int k = 0; k < PAIRS / 2; k++) sum += Math.log(PAIRS / 2 + 0.5) - Math.log(k + 1);
			for (int k = 0; k < PAIRS / 2; k++) {
				double w = (Math.log(PAIRS / 2 + 0.5) - Math.log(k + 1)) / sum;
				for (int j = 0; j < step.length; j++) step[j] += w * tries[order.get(k)][j];
			}
			mean = mean.moved(step, sigma);
			sigma = Math.max(0.05, sigma * 0.975);
			mean.save(file);
			if (++generation % 5 == 1) say.accept((System.nanoTime() - begin) / 1000000000L + " s, " + ticks + " ticks, generation " + generation + ", " + duels + " duels, best variation took " + rings[order.getFirst()].score + " of 10");
		}
		double won = match(mean, skill, start, skill, 96);
		say.accept(String.format(java.util.Locale.ROOT, "%s: %d generations, %d duels, %d ticks in %.0f s; trained takes %.0f%% against untrained", KITS[kit], generation, duels, ticks, (System.nanoTime() - begin) / 1E9, won * 100));
		mean.save(file);
	}
}
