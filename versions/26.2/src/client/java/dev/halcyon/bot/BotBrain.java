package dev.halcyon.bot;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Decides what the bot does each tick. One plan runs at a time; falling onto someone overrides most of them. */
final class BotBrain {
	enum Plan {
		DUEL("Trading hits"), LAUNCH("Wind launch"), CATCH("Pearl catch"), GRAPPLE("Pearl grapple"), LUNGE("Spear lunge"),
		LANCE("Charging lance"), GUARD("Shielding"), DODGE("Dodging a dive"), SIDESTEP("Sidestepping"), HEAL("Eating"), EAT("Eating steak"), COUNTER("Counter launch"), ROCKET("Rocket mace"), DIVE("Diving"), IDLE("Waiting");

		final String title;

		Plan(String title) {
			this.title = title;
		}
	}

	private record Seen(Vec3 pos, Vec3 vel, boolean ground, boolean blocking, boolean spearUp, boolean spear) {
	}

	/** Set by the tests to rehearse a single plan. */
	static volatile Plan rehearse;

	private final Player bot;
	private final Hands hands;
	private final FightModule moves;
	private final Skill skill;
	private final Random random = new Random();
	private final ArrayDeque<Seen> memory = new ArrayDeque<>();
	/** How often each technique actually connected. */
	final Map<String, Integer> tally = new LinkedHashMap<>();

	private LivingEntity target;
	private Seen seen;
	private Vec3 lastTargetPos;
	Plan plan = Plan.IDLE;
	private int step, planTicks, think = 20;
	private String flash = "";
	private int flashTicks;

	private int strafeSide = 1, strafeTicks;
	private float errorYaw, errorPitch;
	private int totemDelay;
	private Vec3 catchOrigin;
	private Ballistics.Catch throwing;
	private boolean highCatch;
	private int airTicks;
	private Plan lastPlan;
	private boolean airLunged, spearHit;
	/** Ticks left to make them pay for a miss. */
	private int punish;
	private Vec3 escape = Vec3.ZERO;
	private int hurtBefore;

	/** Only the bot that plays for you learns; null for practice bots. */
	Learned learned;
	/** Keeps a totem in the off hand from the start instead of a shield. */
	boolean totemFirst;
	/** Push away from other enemies close by, and how many of them there are. */
	Vec3 crowd = Vec3.ZERO;
	int others;
	private String choice, choiceIn = "";
	private double choiceHealth, choiceTheirs;
	private int healRest;
	/** Trained numbers for the kit in hand; set from outside only while training. */
	Tactics tactics;
	/** Where they are heading on the whole, which is what counts when they strafe. */
	private Vec3 course = Vec3.ZERO;
	/** The next ground hit sprints and knocks back; after it the sprint is let go for a moment. */
	private boolean knock;
	private int tap;
	/** Only rocket smashes, whenever there is something to fly with. */
	boolean rocketsOnly;
	/** The glide was ended by us, but the flag still says otherwise. */
	private boolean stale;
	private int rocketRest, armoured, lastSmash = -1000;
	/** Blocks to dive from, or 0 for the trained height. */
	double rocketHeight;
	/** Ticks from one rocket to the next. */
	int rocketGap = 12;
	/** Off: with nothing to fly with it waits instead of fighting on foot. */
	boolean fightOn = true;
	/** Health to eat a golden apple at, or below zero for the trained one. */
	double healBelow = -1;
	/** Ticks between the last two rocket smashes. */
	int cycle;

	private boolean wearsElytra() {
		return bot.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.ELYTRA);
	}

	private boolean canRocket() {
		return !hands.item(Kit.ROCKET).isEmpty() && (wearsElytra() || !hands.item(Kit.ELYTRA).isEmpty());
	}

	private double knob(Tactics.Knob k) {
		if (tactics == null) tactics = Tactics.of(canRocket() ? Kit.ROCKET_MACE : hands.item(Kit.SPEAR).isEmpty() ? Kit.MACE_KIT : Kit.SPEAR_MACE);
		return tactics.get(k);
	}

	private double healAt() {
		return healBelow >= 0 ? healBelow : knob(Tactics.Knob.HEAL);
	}

	private float errorYawGoal, errorPitchGoal;

	BotBrain(Player bot, Hands hands, Skill skill, FightModule moves) {
		this.bot = bot;
		this.hands = hands;
		this.skill = skill;
		this.moves = moves;
	}

	Player self() {
		return bot;
	}

	String status() {
		return flashTicks > 0 ? flash : plan.title;
	}

	void setTarget(LivingEntity target) {
		if (target != this.target) {
			memory.clear();
			lastTargetPos = null;
			begin(Plan.IDLE);
		}
		this.target = target;
	}

	private void landed(String technique) {
		tally.merge(technique, 1, Integer::sum);
		flash = technique;
		flashTicks = 30;
	}

	private boolean tries() {
		return random.nextFloat() < skill.technique();
	}

	private void begin(Plan next) {
		if (bot.isUsingItem() && next != plan) hands.release();
		if (next == Plan.DIVE) airLunged = spearHit = false;
		plan = next;
		step = 0;
		planTicks = 0;
	}

	// ---- main loop ----

	void tick() {
		planTicks++;
		if (flashTicks > 0) flashTicks--;
		if (punish > 0) punish--;
		if (tap > 0) tap--;
		if (rocketRest > 0) rocketRest--;
		airTicks = bot.onGround() ? 0 : airTicks + 1;

		if (target == null || !target.isAlive() || target instanceof Player p && p.isCreative() || target.isSpectator() || target.level() != bot.level()) {
			memory.clear();
			lastTargetPos = null;
			if (plan != Plan.IDLE) begin(Plan.IDLE);
			return;
		}
		watch();
		if (random.nextInt(6) == 0) {
			errorYawGoal = (float) random.nextGaussian() * skill.error();
			errorPitchGoal = (float) random.nextGaussian() * skill.error() * 0.6F;
		}
		// The hand drifts around the target, it does not twitch.
		errorYaw += (errorYawGoal - errorYaw) * 0.22F;
		errorPitch += (errorPitchGoal - errorPitch) * 0.22F;
		// The swap key acts on the item in hand at the end of this tick, so nothing else may change it.
		if (swapTotem()) return;

		boolean diving = !bot.onGround() && !bot.isInWater() && plan != Plan.CATCH && plan != Plan.LUNGE && plan != Plan.LANCE && plan != Plan.GRAPPLE && plan != Plan.ROCKET
			&& (bot.fallDistance > 1 || plan == Plan.DIVE || airTicks > 3 && bot.getY() > guess(0).y + 2.2);
		if (diving) {
			if (plan != Plan.DIVE) begin(Plan.DIVE);
			dive();
			return;
		}
		if (plan == Plan.DIVE) begin(Plan.DUEL);

		boolean dodging = plan == Plan.GUARD || plan == Plan.COUNTER || plan == Plan.DODGE || plan == Plan.SIDESTEP;
		if (plan == Plan.ROCKET) {
			rocket();
			return;
		}
		// A flight is the best way out of a dive as well.
		boolean flies = rocketsOnly && (canRocket() || !fightOn);
		if (flies && (plan == Plan.DUEL || plan == Plan.IDLE)) choose();
		else if (flies) dodging = false;
		else if (!dodging && plan != Plan.CATCH && threatened()) defend();
		else if (!dodging && plan != Plan.CATCH && charged()) sidestepFrom();
		else if (plan == Plan.DUEL || plan == Plan.IDLE) choose();

		switch (plan) {
			case LAUNCH -> launch();
			case CATCH -> pearlCatch();
			case GRAPPLE -> grapple();
			case LUNGE -> lunge();
			case LANCE -> lance();
			case GUARD -> guard();
			case DODGE -> dodge();
			case SIDESTEP -> sidestep();
			case COUNTER -> counter();
			case ROCKET -> rocket();
			case HEAL -> eat(Kit.APPLE);
			case EAT -> eat(Kit.FOOD);
			default -> {
				if (fightOn) duel();
				else {
					aimAtBody();
					if (wearsElytra() && !canRocket()) dress(Kit.CHEST);
				}
			}
		}
		if (bot.isInWater() || bot.horizontalCollision && bot.onGround()) hands.jump = true;
	}

	/** Stores what is visible now and recalls what a person with this reaction time would be acting on. */
	private void watch() {
		Vec3 pos = target.position();
		Vec3 vel = lastTargetPos == null || lastTargetPos.distanceToSqr(pos) > 25 ? Vec3.ZERO : pos.subtract(lastTargetPos);
		lastTargetPos = pos;
		course = course.lerp(vel, 0.12);
		memory.addFirst(new Seen(pos, vel, target.onGround(), target.isBlocking(),
			target.isUsingItem() && target.getUseItem().has(DataComponents.KINETIC_WEAPON), target.getMainHandItem().has(DataComponents.PIERCING_WEAPON)));
		while (memory.size() > skill.reaction() + 1) memory.removeLast();
		seen = memory.getLast();
	}

	/** Best guess of where the target's feet will be this many ticks from now. */
	private Vec3 guess(int ahead) {
		int ticks = Math.min(memory.size() - 1, skill.reaction()) + ahead;
		Vec3 p = seen.pos;
		double vy = seen.vel.y;
		if (!seen.ground) {
			for (int i = 0; i < ticks; i++) {
				p = p.add(0, vy, 0);
				vy = (vy - 0.08) * 0.98;
			}
		}
		// People change direction; trust far predictions less.
		double trust = Math.min(ticks, 8) + Math.max(0, ticks - 8) * 0.35;
		// The next few ticks follow what they do now, everything after that the way they drift on the whole.
		double near = Math.min(trust, 4), far = trust - near;
		return new Vec3(p.x + seen.vel.x * near + course.x * far, Math.max(p.y, seen.pos.y - 12), p.z + seen.vel.z * near + course.z * far);
	}

	private double gap() {
		return guess(0).subtract(bot.position()).horizontalDistance();
	}

	// ---- aiming ----

	private void aim(Vec3 point) {
		// Where our eyes will be when this direction counts.
		Vec3 d = point.subtract(bot.getEyePosition().add(hands.motion().scale(hands.lag())));
		// Right above or below them every direction is the same one; following it would only spin the head.
		if (d.horizontalDistance() < 0.22 && Math.abs(d.y) > 0.6) {
			turn(bot.getYRot(), d.y < 0 ? 90 : -90);
			return;
		}
		turn((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90) + errorYaw, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())) + errorPitch);
	}

	private void aimAtBody() {
		Vec3 feet = guess(1 + hands.lag());
		double eye = bot.getEyeY() + hands.motion().y * hands.lag();
		aim(new Vec3(feet.x, Mth.clamp(eye, feet.y + 0.5, feet.y + 1.45), feet.z));
	}

	/** Turns the way a hand does: quick over large angles, easing in at the end, never past the limit. */
	private void turn(float yaw, float pitch) {
		float dy = Mth.wrapDegrees(yaw - bot.getYRot()), dp = Mth.clamp(pitch, -90, 90) - bot.getXRot();
		float size = Mth.sqrt(dy * dy + dp * dp);
		if (size < 0.001F) return;
		float move = Math.min(skill.turn(), size > 6 ? size * 0.84F + 2.5F : size);
		hands.look(bot.getYRot() + dy / size * move, bot.getXRot() + dp / size * move);
	}

	private boolean facing(float yaw, float pitch, float tolerance) {
		return Math.abs(Mth.wrapDegrees(yaw - bot.getYRot())) < tolerance && Math.abs(pitch - bot.getXRot()) < tolerance;
	}

	/** The same question the crosshair answers for a player: is the target under it, close enough and not behind a wall? */
	private boolean onTarget(double min, double max) {
		Vec3 eye = bot.getEyePosition(), look = bot.getLookAngle();
		AABB box = target.getBoundingBox();
		if (box.contains(eye)) return min <= 0;
		var hit = box.clip(eye, eye.add(look.scale(max)));
		if (hit.isEmpty() || hit.get().distanceTo(eye) < min) return false;
		return bot.level().clip(new ClipContext(eye, hit.get(), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot)).getType() == HitResult.Type.MISS;
	}

	private boolean shieldFacesMe(boolean blocking) {
		if (!blocking) return false;
		Vec3 to = bot.position().subtract(target.position()).multiply(1, 0, 1).normalize();
		return to.dot(Vec3.directionFromRotation(0, target.getYHeadRot())) > 0;
	}

	/** Straight above, a shield covers more than the front half. */
	private boolean coveredFromAbove(boolean blocking) {
		if (!blocking) return false;
		Vec3 to = bot.position().subtract(target.position()).multiply(1, 0, 1);
		return to.length() < 0.8 || to.normalize().dot(Vec3.directionFromRotation(0, target.getYHeadRot())) > -0.15;
	}

	// ---- choosing ----

	private boolean ready(int slot) {
		ItemStack stack = hands.item(slot);
		return !stack.isEmpty() && !bot.getCooldowns().isOnCooldown(stack);
	}

	private boolean openSky(int blocks) {
		Vec3 from = bot.getEyePosition();
		return bot.level().clip(new ClipContext(from, from.add(0, blocks, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot)).getType() == HitResult.Type.MISS;
	}

	private void choose() {
		if (plan == Plan.IDLE) begin(Plan.DUEL);
		// Healing does not wait for its turn.
		if (healRest > 0) healRest--;
		else if (bot.onGround() && health() <= healAt() + (healBelow < 0 && others > 1 ? 2 : 0) && ready(Kit.APPLE)) {
			settle();
			begin(Plan.HEAL);
			healRest = 50;
			return;
		}
		if (rocketsOnly && !fightOn || rocketsOnly && canRocket()) {
			if (!bot.onGround()) return;
			if (!canRocket()) hands.restock();
			else if (!hands.item(Kit.MACE).isEmpty() && openSky(6)) begin(lastPlan = Plan.ROCKET);
			return;
		}
		// A dash costs three hunger and does nothing at six or less, so eat before that point.
		int food = bot.getFoodData().getFoodLevel();
		if (rehearse == null && bot.onGround() && ready(Kit.FOOD) && (food <= 9 || food <= 14 && gap() > 8)) {
			settle();
			begin(Plan.EAT);
			return;
		}
		// The mace kit has no steak; golden apples fill you up as well.
		if (rehearse == null && bot.onGround() && food <= 7 && !ready(Kit.FOOD) && healRest <= 0 && ready(Kit.APPLE)) {
			settle();
			begin(Plan.HEAL);
			healRest = 50;
			return;
		}
		if (!bot.onGround() || --think > 0) return;
		think = (int) knob(Tactics.Knob.THINK) + random.nextInt((int) Math.max(1, knob(Tactics.Knob.SPREAD))) + Math.round((1 - skill.technique()) * 16);
		hands.restock();

		double gap = gap();
		if (rehearse != null) {
			begin(rehearse);
			return;
		}
		if (!tries()) return;

		FightModule s = moves;
		boolean mace = !s.style.is("Spear"), spear = !s.style.is("Mace");
		Plan[] plans = {Plan.CATCH, Plan.LAUNCH, Plan.LANCE, Plan.LUNGE, Plan.GRAPPLE, Plan.ROCKET, Plan.DUEL};
		double[] weight = new double[plans.length];
		if (s.pearlCatch.on && mace && gap < 16 && ready(Kit.PEARL) && ready(Kit.WIND) && openSky(14)) weight[0] = knob(Tactics.Knob.CATCH);
		boolean dash = s.lunge.on && canDash();
		if (mace && gap < knob(Tactics.Knob.NEAR) + (dash ? 4.5 : 0) && ready(Kit.WIND) && openSky(7)) weight[1] = knob(Tactics.Knob.LAUNCH);
		if (dash && spear && gap > 6 && gap < 15) weight[2] = knob(Tactics.Knob.LANCE) * (mace ? 1 : 2);
		if (dash && gap > 5.5 && gap < 13) weight[3] = knob(Tactics.Knob.LUNGE) * (spear ? 1 : 0.5);
		boolean running = seen.vel.dot(guess(0).subtract(bot.position()).normalize()) > 0.15;
		if (s.grapple.on && ready(Kit.PEARL) && (gap > 11 || gap > 5.5 && running || gap > 3 && seen.pos.y - bot.getY() > 3)) weight[4] = knob(Tactics.Knob.GRAPPLE) * (running || !seen.ground ? 1.3 : 0.7);
		// Trading blows on the ground is only the gap filler while something cools down.
		weight[6] = mace ? knob(Tactics.Knob.DUEL) : gap < 4.5 ? 3 : 0.8;
		// With more than one of them around, the air is the safer place.
		if (others > 0) {
			weight[0] *= 1.5;
			weight[1] *= 1.4;
			weight[6] *= 0.8;
		}
		if (mace && canRocket() && gap < 40 && openSky(16)) weight[5] = rocketsOnly ? 1000 : knob(Tactics.Knob.ROCKET);
		settle();
		if (learned != null) for (int i = 0; i < plans.length; i++) weight[i] *= Math.max(plans[i] == Plan.CATCH || plans[i] == Plan.LAUNCH ? 1 : plans[i] == Plan.GRAPPLE ? 0.8 : 0, learned.favour(opponent(), plans[i].name(), situation()));

		// Doing the same thing twice in a row is easy to read.
		for (int i = 0; i < plans.length - 1; i++) if (plans[i] == lastPlan) weight[i] *= plans[i] == Plan.LAUNCH ? Math.min(1.2, knob(Tactics.Knob.REPEAT) * 1.75) : knob(Tactics.Knob.REPEAT);
		double roll = 0;
		for (double w : weight) roll += w;
		roll *= random.nextDouble();
		for (int i = 0; i < plans.length; i++) {
			roll -= weight[i];
			if (roll < 0) {
				choice = plans[i].name();
				choiceIn = situation();
				choiceHealth = health();
				choiceTheirs = theirs();
				if (plans[i] != Plan.DUEL) begin(lastPlan = plans[i]);
				return;
			}
		}
	}

	private boolean canDash() {
		return !hands.item(Kit.SPEAR).isEmpty() && (bot.getFoodData().getFoodLevel() > 6 || bot.getAbilities().mayfly);
	}

	/** Ticks until the item in hand is fully charged; a spear does nothing before that. */
	private int charging() {
		return (int) Math.ceil((1 - bot.getAttackStrengthScale(0)) * bot.getCurrentItemAttackStrengthDelay());
	}

	private double health() {
		return bot.getHealth() + bot.getAbsorptionAmount();
	}

	private double theirs() {
		return target.getHealth() + target.getAbsorptionAmount();
	}

	/** How far apart, who is ahead, and whether they are in the air: what a good move is depends on it. */
	private String situation() {
		double gap = gap(), lead = health() - theirs();
		return (gap < 4 ? "near" : gap < 9 ? "mid" : "far") + (lead > 5 ? " ahead" : lead < -5 ? " behind" : "") + (seen.ground ? "" : " air");
	}

	private String opponent() {
		return target.getStringUUID();
	}

	/** Looks back at the last decision: what did it cost, what did it bring? */
	private void settle() {
		if (learned == null || choice == null || target == null) return;
		learned.note(opponent(), choice, choiceIn, (choiceTheirs - theirs()) - (choiceHealth - health()));
		choice = null;
	}

	/** Called when a round is decided, so the last decision gets its verdict too. */
	void ended(boolean won) {
		if (learned != null && choice != null && target != null) learned.note(opponent(), choice, choiceIn, won ? 20 : -20);
		choice = null;
	}

	/** Someone other than the target is diving or charging at us. */
	void evade(Vec3 from, Vec3 moving, boolean dive) {
		if (!moves.defence.on || !bot.onGround() || plan == Plan.DODGE || plan == Plan.SIDESTEP || plan == Plan.GUARD || plan == Plan.CATCH && step > 0) return;
		begin(dive ? Plan.DODGE : Plan.SIDESTEP);
		escape = across(from, moving);
		hurtBefore = bot.hurtTime;
	}

	// ---- plans ----

	private void duel() {
		if (wearsElytra() && dress(Kit.CHEST)) return;
		FightModule s = moves;
		aimAtBody();
		double gap = gap();
		Vec3 toward = guess(0).subtract(bot.position()).multiply(1, 0, 1).normalize();
		Vec3 side = new Vec3(-toward.z, 0, toward.x).scale(strafeSide);
		if (--strafeTicks <= 0) {
			strafeTicks = (int) knob(Tactics.Knob.STRAFE) + random.nextInt(8 + (int) knob(Tactics.Knob.STRAFE));
			if (random.nextFloat() < 0.6F) strafeSide = -strafeSide;
		}

		boolean poke = s.style.is("Spear") && !hands.item(Kit.SPEAR).isEmpty();
		double reach = poke ? 4.5 : 3;
		// A spear cannot reach anyone closer than two blocks, so the safest place is right in front of it.
		double ideal = poke ? 3.7 : seen.spear ? 1.5 : knob(Tactics.Knob.GAP);
		if (punish > 0) ideal = 2.2;
		if (crowd.lengthSqr() > 0.01) {
			// Circle so that the others end up behind the one we are fighting.
			if (side.dot(crowd) < 0) {
				strafeSide = -strafeSide;
				side = side.scale(-1);
			}
			hands.walk(toward.scale(gap > ideal ? 0.7 : -0.4).add(side).add(crowd.scale(0.9)));
		} else if (gap > ideal + 1.4) hands.walk(toward);
		else if (gap > ideal) hands.walk(toward.add(side.scale(0.8)));
		else if (gap < ideal - 0.9) hands.walk(side.subtract(toward.scale(0.9)));
		else hands.walk(side);

		float meter = bot.getAttackStrengthScale(0.5F);
		if (poke) {
			hands.select(Kit.SPEAR);
			hands.sprint = gap > 4.8;
			if (gap > 8 && bot.onGround()) hands.jump = true;
			if (meter >= 1 && onTarget(2, reach)) hands.stab();
			return;
		}

		boolean shielded = shieldFacesMe(seen.blocking);
		hands.select(Kit.SWORD);
		boolean falling = !bot.onGround() && bot.fallDistance > 0;
		// Sprint in, but let go early enough that the server sees it before a falling hit.
		hands.sprint = gap > 3 && !(falling && gap < 4) && !(meter > 0.75F && !bot.onGround());
		if (gap > 9 && bot.onGround()) hands.jump = true;
		// A hit that sprints knocks back further; letting go right after it makes the next one count as well.
		boolean ram = knock && bot.onGround() && !shielded;
		if (ram) {
			hands.walk(toward);
			hands.sprint = tap == 0;
		}
		// Jumping as the knockback arrives turns part of it into your own movement.
		if (skill.technique() >= 0.8F && bot.hurtTime >= 9 && bot.onGround()) hands.jump = true;
		if (shielded) {
			if (onTarget(0, 3) && target.isBlocking()) {
				// Break it, and hit again with the axe before it can come back.
				hands.select(Kit.AXE);
				hands.attack(target);
				hands.attack(target);
				hands.select(Kit.SWORD);
				landed("Shield break");
			}
			return;
		}

		float perTick = 1 / bot.getCurrentItemAttackStrengthDelay();
		// Leave the ground so that the fall lines up with a full meter.
		if (!ram && bot.onGround() && gap < 3.4 && meter + perTick * knob(Tactics.Knob.JUMP) >= 1 && meter < 1 + perTick) hands.jump = true;
		if (meter < 1 || !onTarget(0, 3) || target.hurtTime > 1) return;
		boolean crit = falling && !bot.isSprinting();
		boolean worthWaiting = punish == 0 && !bot.onGround() && !crit && Ballistics.fallTicks(bot.getDeltaMovement().y, 0.01) <= knob(Tactics.Knob.CRIT);
		if (worthWaiting) return;
		if (ram && !bot.isSprinting()) return;
		knock = skill.technique() >= 0.7F && random.nextFloat() < knob(Tactics.Knob.KNOCK);
		tap = 2;
		if (s.attributeSwap.on && hands.item(Kit.BREACH).getItem() instanceof MaceItem && tries()) {
			// The hit is dealt with the sword's damage and speed but the breach mace's enchantment.
			hands.select(Kit.BREACH);
			hands.attack(target);
			hands.select(Kit.SWORD);
			landed("Breach swap");
		} else {
			hands.attack(target);
		}
	}

	/**
	 * Elytra on in the air, a rocket straight up until there is enough height, then nose down onto them. The
	 * chestplate goes back on just before contact: a smash does not count while gliding, but the speed and the
	 * fall stay. The wind burst of the mace throws the bot back up, however strong it is, and the next round
	 * starts from there without touching the ground.
	 */
	private void rocket() {
		Vec3 me = bot.position();
		double above = me.y - guess(0).y, vy = bot.getDeltaMovement().y;
		// Our own screen hears late that the chestplate ended a glide. Until then "still flying" is old news.
		if (!bot.isFallFlying() || bot.tickCount - armoured > 20) stale = false;
		boolean flying = bot.isFallFlying() && !stale;
		// How high this climb still goes by itself; a strong wind burst needs no rocket at all.
		double rise = 0;
		for (double v = vy; v > 0; v = (v - 0.08) * 0.98) rise += v;
		double want = rocketHeight > 0 ? rocketHeight : knob(Tactics.Knob.HEIGHT);
		boolean carried = !bot.onGround() && above + rise * 0.6 >= want;
		if (planTicks > 160 || !canRocket() && !flying || bot.isInWater()) {
			if (wearsElytra() && dress(Kit.CHEST)) return;
			begin(bot.onGround() ? Plan.DUEL : Plan.DIVE);
			return;
		}
		if (step == 0) {
			// Off the ground first, or straight out of the wind burst.
			if (bot.onGround()) {
				// Everything ready before the feet leave the floor, so the rocket goes off on the way up.
				turn(bot.getYRot(), -88);
				if (!wearsElytra()) dress(Kit.ELYTRA);
				// The head has the whole jump to finish turning up.
				if (wearsElytra()) hands.jump = true;
				return;
			}
			// Eyes stay on them while the burst alone is enough.
			if (carried) aimAtBody();
			else turn(bot.getYRot(), -88);
			if (!wearsElytra()) {
				dress(Kit.ELYTRA);
				return;
			}
			// Too low and sinking: land first, gliding along the floor leads nowhere.
			if (vy <= 0 && ground(0.6)) return;
			// Spread too early, wings that look down only eat the climb.
			if (stale || carried && above <= want * 0.6) return;
			hands.glide();
			if (!bot.isFallFlying()) return;
			step = 1;
		}
		if (step == 1) {
			if (!bot.isFallFlying()) {
				step = 0;
				return;
			}
			Vec3 over = guess(12).subtract(me).multiply(1, 0, 1);
			float yaw = (float) (Math.toDegrees(Math.atan2(over.z, over.x)) - 90);
			if (above >= want || carried && above > want * 0.6) {
				step = 2;
			} else {
				double lean = Math.min(35, over.horizontalDistance() * 2.5);
				// Nearly above them there is no side to lean to.
				if (over.horizontalDistance() < 2) turn(bot.getYRot(), -88);
				else turn(yaw, (float) (-88 + lean));
				if (rocketRest == 0 && bot.getXRot() < -40) {
					hands.select(Kit.ROCKET);
					hands.use(InteractionHand.MAIN_HAND);
					rocketRest = rocketGap;
				}
				return;
			}
		}
		if (step == 2) {
			if (bot.onGround()) {
				step = 0;
				return;
			}
			double speed = Math.max(0.6, bot.getDeltaMovement().length()), far = Math.max(0, target.getBoundingBox().getCenter().distanceTo(bot.getEyePosition()) - 2.4);
			int arrive = (int) Math.ceil(far / speed);
			Vec3 at = guess(Math.min(12, arrive) + hands.lag());
			aim(new Vec3(at.x, at.y + 1, at.z));
			boolean lance = flying && lances();
			if (lance && arrive <= 16) {
				// The lowered spear bites first and takes the totem; the mace follows before the hurt cooldown is over.
				if (!bot.isUsingItem()) {
					hands.select(Kit.SPEAR);
					hands.use(InteractionHand.MAIN_HAND);
				}
				double near = Math.sqrt(target.getBoundingBox().distanceToSqr(bot.getEyePosition()));
				spearHit = target.hurtTime >= 9 && hands.struck(target);
				if (!spearHit && near > speed * 1.6 + 0.6) {
					if (above < -1 || planTicks > 100) step = 0;
					return;
				}
				hands.release();
				if (wearsElytra()) dress(Kit.CHEST);
				armoured = bot.tickCount;
				stale = bot.isFallFlying();
				step = 3;
				return;
			}
			if (flying && arrive > (rocketHeight > 0 && rocketHeight < 10 ? 5 : knob(Tactics.Knob.PUSH)) && rocketRest == 0 && bot.getXRot() > 30) {
				hands.select(Kit.ROCKET);
				hands.use(InteractionHand.MAIN_HAND);
				rocketRest = rocketGap;
			}
			if (arrive > knob(Tactics.Knob.ARMOUR) || bot.fallDistance < 1.5) {
				// Missed and past them: up again from where we are.
				if (above < -1 || planTicks > 100) step = 0;
				return;
			}
			if (wearsElytra()) dress(Kit.CHEST);
			armoured = bot.tickCount;
			stale = bot.isFallFlying();
			step = 3;
			return;
		}
		// Falling with the speed of the dive, chestplate on.
		aimAtBody();
		if (wearsElytra()) dress(Kit.CHEST);
		Vec3 steer = guess(2).subtract(me).multiply(1, 0, 1);
		if (steer.horizontalDistance() > 0.4) hands.walk(steer);
		boolean shielded = moves.stunSlam.on && target.isBlocking() && coveredFromAbove(true);
		if (bot.onGround() || vy > 0.05) {
			step = 0;
			return;
		}
		// The chestplate ends the glide on the next server tick; our own screen hears about it later than that.
		if (bot.fallDistance <= 1.5 || bot.isFallFlying() && bot.tickCount - armoured < 1 + hands.lag()) return;
		hands.select(shielded ? Kit.AXE : Kit.MACE);
		if (!onTarget(0, 3)) {
			if (above < -0.5) step = 0;
			return;
		}
		if (shielded) hands.attack(target);
		hands.select(Kit.MACE);
		hands.attack(target);
		cycle = bot.tickCount - lastSmash;
		lastSmash = bot.tickCount;
		landed("Rocket smash");
		if (spearHit) landed("Through the totem");
		spearHit = false;
		if (cycle < 200) tally.merge("Rocket ticks", cycle, Integer::sum);
		if (cycle < 200) tally.merge("Rocket pairs", 1, Integer::sum);
		boolean on = rocketsOnly || random.nextDouble() * 20 < knob(Tactics.Knob.ROCKET);
		if (on && health() > healAt() * 0.6) begin(Plan.ROCKET);
		else begin(Plan.DIVE);
	}

	/** Worth it only when the spear alone takes the last hearts of someone who holds a totem. */
	private boolean lances() {
		boolean totem = target.getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) || target.getMainHandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING);
		return totem && !hands.item(Kit.SPEAR).isEmpty() && !target.isBlocking() && target.getHealth() + target.getAbsorptionAmount() <= 12;
	}

	/** Right click with a chest piece swaps it with the one that is worn. */
	private boolean dress(int role) {
		if (hands.item(role).isEmpty()) return false;
		hands.select(role);
		hands.use(InteractionHand.MAIN_HAND);
		return true;
	}

	private void launch() {
		if (!ready(Kit.WIND) || planTicks > 16) {
			begin(Plan.DUEL);
			return;
		}
		Vec3 to = guess(4).subtract(bot.position());
		float yaw = (float) (Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
		hands.select(Kit.WIND);
		turn(yaw, 90);
		hands.forward = 1;
		hands.sprint = to.horizontalDistance() > 3;
		if (bot.getXRot() > 84 && bot.onGround()) {
			hands.jump = true;
			hands.use(InteractionHand.MAIN_HAND);
			landed("Wind launch");
			// The spear charges on the way up, ready for the dash at the top.
			hands.select(canDash() ? Kit.SPEAR : Kit.MACE);
			begin(Plan.DIVE);
			airTicks = 1;
		}
	}

	/** Pearl up first, then a wind charge aimed at where that pearl really is. The longer the wait, the higher the catch. */
	private void pearlCatch() {
		if (step == 0) {
			if (planTicks <= 1) highCatch = wantsHeight();
			double floor = highCatch ? 13 : 7, ceiling = highCatch ? openSky(26) ? 24 : 18 : 14, yaw = 0;
			int ahead = highCatch ? 52 : 34;
			// Where they will be when we come down depends on the throw, and the throw on where they will be.
			for (int pass = 0; pass < 2; pass++) {
				Vec3 to = guess(Math.min(ahead, 40)).subtract(bot.position());
				yaw = Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
				throwing = Ballistics.catchToward(bot.getEyePosition(), carried(), yaw, Math.min(to.horizontalDistance(), 15), floor, ceiling);
				if (throwing == null) break;
				ahead = throwing.ticks() + Ballistics.fallTicks(0, throwing.height());
			}
			if (throwing == null || planTicks > 20 || !ready(Kit.PEARL) || !ready(Kit.WIND)) {
				begin(Plan.DUEL);
				return;
			}
			hands.select(Kit.PEARL);
			turn((float) yaw, (float) throwing.pitch());
			if (bot.getLookAngle().dot(Ballistics.direction(yaw, throwing.pitch())) > 0.9999) {
				hands.use(InteractionHand.MAIN_HAND);
				hands.select(Kit.WIND);
				catchOrigin = bot.position();
				step = 1;
				planTicks = 0;
				tally.merge("Catch try", 1, Integer::sum);
				if (throwing.delay() == 0) {
					hands.use(InteractionHand.MAIN_HAND);
					step = 2;
				}
			}
			return;
		}
		if (step == 1) {
			Ballistics.Pearl pearl = hands.pearl();
			Ballistics.Meeting m = pearl == null ? null : Ballistics.meet(pearl, bot.getEyePosition(), carried());
			if (m == null || planTicks > 14) {
				tally.merge(m == null ? "Catch lost" : "Catch late", 1, Integer::sum);
				begin(Plan.DUEL);
				return;
			}
			hands.select(Kit.WIND);
			if (planTicks >= throwing.delay() && bot.getLookAngle().dot(m.aim()) > (planTicks > throwing.delay() + 2 ? 0.9997 : 0.9999)) {
				hands.use(InteractionHand.MAIN_HAND);
				step = 2;
				planTicks = 0;
				return;
			}
			// Aim for the moment the charge can really leave, with the pearl moved on by then.
			for (int i = 0; i < hands.lag(); i++) {
				Ballistics.Pearl next = new Ballistics.Pearl(pearl.pos, pearl.vel);
				next.step();
				pearl = next;
			}
			Ballistics.Meeting then = hands.lag() == 0 ? m : Ballistics.meet(pearl, bot.getEyePosition().add(carried()), carried());
			if (then == null) then = m;
			turn((float) (Math.toDegrees(Math.atan2(then.aim().z, then.aim().x)) - 90), (float) -Math.toDegrees(Math.atan2(then.aim().y, then.aim().horizontalDistance())));
			if (hands.lag() == 0 && planTicks >= throwing.delay() && bot.getLookAngle().dot(m.aim()) > 0.99997) {
				hands.use(InteractionHand.MAIN_HAND);
				step = 2;
				planTicks = 0;
			}
			return;
		}
		hands.select(canDash() ? Kit.SPEAR : Kit.MACE);
		aimAtBody();
		double up = bot.getY() - catchOrigin.y;
		if (up > 5) {
			landed("Pearl catch");
			if (up > 13) tally.merge("High catch", 1, Integer::sum);
			begin(Plan.DIVE);
			airTicks = 1;
		} else if (planTicks > 36 || hands.pearl() == null && planTicks > 3) {
			tally.merge("Catch miss", 1, Integer::sum);
			begin(Plan.DUEL);
		}
	}

	/** A high catch hits far harder but takes over two seconds; under pressure the short one is the better trade. */
	private boolean wantsHeight() {
		if (!openSky(19) || moves.height.is("Short")) return false;
		if (moves.height.is("High")) return true;
		boolean pressed = gap() < 3.5 || charged() || !seen.ground || others > 1, running = seen.vel.horizontalDistance() > 0.24;
		return health() > 9 && random.nextFloat() < knob(Tactics.Knob.HIGH) * (pressed ? 0.3 : running ? 0.55 : 1);
	}

	private void grapple() {
		if (step == 0) {
			int[] flight = {12};
			double pitch = Double.NaN, yaw = 0;
			for (int pass = 0; pass < 3; pass++) {
				Vec3 at = guess(flight[0]);
				Vec3 to = at.subtract(bot.position());
				yaw = Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
				pitch = Ballistics.pitchTo(bot.getEyePosition().add(0, -0.1, 0), carried(), at.add(0, 0.3, 0), yaw, flight);
				if (Double.isNaN(pitch)) break;
			}
			if (Double.isNaN(pitch) || !ready(Kit.PEARL) || planTicks > 12) {
				begin(Plan.DUEL);
				return;
			}
			hands.select(Kit.PEARL);
			turn((float) yaw, (float) pitch);
			hands.forward = 1;
			hands.sprint = true;
			if (facing((float) yaw, (float) pitch, 1.5F)) {
				hands.use(InteractionHand.MAIN_HAND);
				catchOrigin = bot.position();
				step = 1;
				planTicks = 0;
			}
			return;
		}
		// The spear charges on the way, so a dash or a jab is ready on arrival.
		hands.select(canDash() ? Kit.SPEAR : Kit.SWORD);
		aimAtBody();
		hands.forward = 1;
		hands.sprint = true;
		boolean arrived = bot.position().distanceTo(catchOrigin) > 5 && hands.pearl() == null;
		if (arrived) landed("Pearl grapple");
		if (arrived || planTicks > 60 || hands.pearl() == null && planTicks > 3) {
			// Do not stand there after arriving: go straight up for the smash.
			boolean up = arrived && gap() < 7 && !moves.style.is("Spear") && ready(Kit.WIND) && openSky(7);
			begin(up ? Plan.LAUNCH : Plan.DUEL);
		}
	}

	/** Dash with the spear held and charged. It has to happen off the ground: friction eats it otherwise. */
	private void lunge() {
		aimAtBody();
		hands.select(Kit.SPEAR);
		double gap = gap();
		// Keep the distance while it charges; running in would waste the dash.
		hands.forward = step > 0 || gap > 8 ? 1 : gap < 6 ? -1 : 0;
		hands.strafe = step == 0 ? strafeSide : 0;
		hands.sprint = gap > 8 || step == 1;
		if (!canDash() || planTicks > 46 || gap < 2.4 && step == 0) {
			begin(Plan.DUEL);
			return;
		}
		if (step == 0) {
			// Jump one tick before the charge is full and dash on the next.
			if (bot.onGround() && charging() <= 1) {
				hands.jump = true;
				step = 1;
			}
			return;
		}
		if (step == 1) {
			if (bot.onGround() || charging() > 0) {
				if (bot.onGround()) step = 0;
				return;
			}
			Vec3 to = guess(3).subtract(bot.position());
			if (!facing((float) (Math.toDegrees(Math.atan2(to.z, to.x)) - 90), bot.getXRot(), 12)) return;
			hands.stab();
			landed("Spear lunge");
			step = 2;
			planTicks = 0;
			return;
		}
		// Carried by the dash; on landing next to them, take the fight upward.
		hands.sprint = false;
		if (bot.onGround() || planTicks > 14) {
			begin(gap < 7 && !moves.style.is("Spear") && ready(Kit.WIND) && openSky(7) ? Plan.LAUNCH : Plan.DUEL);
		}
	}

	private void lance() {
		aimAtBody();
		boolean waiting = step == 0 && gap() < 7;
		hands.forward = waiting ? gap() < 5.5 ? -1 : 0 : 1;
		hands.sprint = !waiting;
		if (step < 2) hands.select(Kit.SPEAR);
		if (step == 0) {
			if (planTicks > 46 || !canDash()) {
				begin(Plan.DUEL);
				return;
			}
			if (charging() <= 1 && bot.onGround()) {
				hands.jump = true;
				step = 1;
			}
		} else if (step == 1) {
			if (bot.onGround() || charging() > 0) {
				if (bot.onGround()) step = 0;
				return;
			}
			// Dash, then lower the spear straight away: it needs a moment before it hurts.
			hands.stab();
			hands.use(InteractionHand.MAIN_HAND);
			step = 2;
			planTicks = 0;
		} else {
			boolean hit = target.hurtTime >= 9 && hands.struck(target);
			if (hit) landed("Lance charge");
			if (hit || planTicks > 26 || !bot.isUsingItem() || gap() < 1.6) {
				hands.release();
				begin(Plan.DUEL);
			}
		}
	}

	/** Falling toward the target: steer, pick the opener for the situation, and swing at the last sensible moment. */
	private void dive() {
		FightModule s = moves;
		aimAtBody();
		Vec3 now = guess(0);
		int ticks = Ballistics.fallTicks(bot.getDeltaMovement().y, Math.max(0.2, bot.getY() - now.y - 1.2));
		Vec3 need = guess(Math.min(ticks, 20)).subtract(bot.position()).multiply(1, 0, 1);
		Vec3 drift = bot.getDeltaMovement().multiply(1, 0, 1).scale((1 - Math.pow(0.91, ticks)) / 0.09);
		Vec3 steer = need.subtract(drift);
		if (steer.horizontalDistance() > 0.25) hands.walk(steer);
		hands.sprint = steer.horizontalDistance() > 1.5;

		// What matters is the shield at the moment of contact, so look again once they are in reach.
		boolean shielded = coveredFromAbove(seen.blocking) || coveredFromAbove(target.isBlocking()) && bot.distanceTo(target) < 6;
		boolean stun = s.stunSlam.on && shielded;
		boolean spear = s.lunge.on && !s.style.is("Mace") && skill.technique() >= 0.5F;

		// Spear mace: wind for height, a dash across the gap, then the smash. The dash follows the level
		// part of the look, so the bot raises its eyes for it.
		int left = hands.holding(Kit.SPEAR) ? charging() : 24;
		// Only while it can still finish charging in the air; otherwise go for the smash as it is.
		if (spear && canDash() && !airLunged && airTicks > 3 && need.horizontalDistance() > 4 && bot.getY() - now.y > 2.5 && ticks > left + 3) {
			hands.select(Kit.SPEAR);
			float yaw = (float) (Math.toDegrees(Math.atan2(need.z, need.x)) - 90);
			turn(yaw, 8);
			if (left <= 0 && Math.abs(Mth.wrapDegrees(yaw - bot.getYRot())) < 9 && Math.abs(bot.getXRot()) < 25) {
				hands.stab();
				airLunged = true;
				landed("Air lunge");
			}
			return;
		}
		// Long drops leave time to lower the spear: it hits first at spear reach, the mace right behind it.
		if (spear && !stun && !shielded && skill.technique() >= 0.8F && MaceItem.canSmashAttack(bot) && bot.getY() - now.y > 5 && !bot.isUsingItem() && !spearHit) {
			hands.select(Kit.SPEAR);
			hands.use(InteractionHand.MAIN_HAND);
		}
		// A shield came up: the lowered spear would only bounce off, so go for the axe.
		if (stun && bot.isUsingItem()) hands.release();
		if (bot.isUsingItem() && bot.getUseItem().has(DataComponents.KINETIC_WEAPON)) {
			if (target.hurtTime >= 9 && hands.struck(target)) spearHit = true;
			if (!spearHit && !onTarget(0, 2.6)) return;
		}
		boolean reachSwap = s.reachSwap.on && !hands.item(Kit.SPEAR).isEmpty() && !stun && skill.technique() >= 0.5F;
		int opener = stun ? Kit.AXE : reachSwap ? Kit.SPEAR : s.attributeSwap.on ? Kit.SWORD : Kit.MACE;
		if (!hands.holding(Kit.WIND) || airTicks > 2) hands.select(opener);

		if (MaceItem.canSmashAttack(bot)) {
			if (stun && target.isBlocking() && onTarget(0, 3)) {
				// The axe takes the shield down; the mace follows in the same tick, before it can come back.
				hands.select(Kit.AXE);
				hands.attack(target);
				hands.select(Kit.MACE);
				hands.attack(target);
				landed("Stun slam");
				airLunged = spearHit = false;
				return;
			}
			boolean close = onTarget(0, 3), far = reachSwap && onTarget(2, 4.5);
			// Every further block of fall is more damage. Hold the swing while the next tick is still certain.
			double above = bot.getY() - target.getBoundingBox().maxY, speed = -bot.getDeltaMovement().y;
			if (skill.technique() >= 0.8F && need.horizontalDistance() < 1.5 && above > speed + knob(Tactics.Knob.HOLD)) return;
			if (!stun && (close || far)) {
				hands.select(Kit.MACE);
				hands.attack(target);
				if (spearHit) landed("Double pop");
				else landed(close ? s.attributeSwap.on ? "Attribute swap smash" : "Mace smash" : "Reach swap smash");
				// Wind burst throws us back up: the next round may dash again.
				airLunged = spearHit = false;
				return;
			}
		}

		// About to hit the floor from a height with nobody in reach: break the fall with a wind charge.
		boolean missed = bot.fallDistance > 7 && need.horizontalDistance() > 4 && skill.technique() >= 0.8F && ready(Kit.WIND);
		if (missed && ground(6)) {
			hands.select(Kit.WIND);
			turn(bot.getYRot(), 90);
			if (bot.getXRot() > 80 && ground(3.2)) hands.use(InteractionHand.MAIN_HAND);
		}
	}

	private boolean ground(double within) {
		Vec3 from = bot.position();
		return bot.level().clip(new ClipContext(from, from.add(0, -within, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot)).getType() != HitResult.Type.MISS;
	}

	// ---- staying alive ----

	/** Someone above and coming down with a mace is the one thing worth dropping everything for. */
	private boolean threatened() {
		double above = seen.pos.y - bot.getY();
		return !seen.ground && above > 1.8 && seen.vel.y < -0.15 && gap() < 5.5 + above * 0.25;
	}

	private void defend() {
		if (!moves.defence.on || !tries()) return;
		int impact = impact();
		boolean shield = shieldReady();
		// A shield needs five ticks to come up, and an axe in their hand means it will not hold.
		boolean axe = target.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES);
		if (shield && !axe && impact >= 6 && random.nextFloat() < knob(Tactics.Knob.GUARD)) begin(Plan.GUARD);
		else if (skill.technique() >= 0.9F && impact >= 3 && impact <= 8 && ready(Kit.WIND) && openSky(7) && random.nextFloat() < knob(Tactics.Knob.COUNTER)) begin(Plan.COUNTER);
		// Moving early only tells them where to steer. Wait until they can no longer correct.
		else if (impact <= knob(Tactics.Knob.DODGE)) {
			begin(Plan.DODGE);
			escape = across(guess(0), seen.vel);
			hurtBefore = bot.hurtTime;
		}
	}

	/** Up past them on a wind charge the moment they come down: their smash hits nothing, ours follows. */
	private void counter() {
		Vec3 to = guess(2).subtract(bot.position());
		hands.select(Kit.WIND);
		turn((float) (Math.toDegrees(Math.atan2(to.z, to.x)) - 90), 90);
		if (seen.ground || planTicks > 14 || !ready(Kit.WIND)) {
			begin(Plan.DUEL);
			return;
		}
		if (bot.getXRot() <= 84 || !bot.onGround() || impact() + skill.reaction() > 5) return;
		hands.jump = true;
		hands.use(InteractionHand.MAIN_HAND);
		landed("Counter launch");
		hands.select(Kit.MACE);
		begin(Plan.DIVE);
		airTicks = 1;
	}

	/** A shield in the off hand or, more often, in the hotbar. */
	private boolean shieldReady() {
		ItemStack shield = bot.getOffhandItem().is(Items.SHIELD) ? bot.getOffhandItem() : hands.item(Kit.SHIELD);
		return shield.is(Items.SHIELD) && !bot.getCooldowns().isOnCooldown(shield);
	}

	/** Ticks until a falling opponent is in mace reach. */
	private int impact() {
		return Ballistics.fallTicks(seen.vel.y, Math.max(0.5, seen.pos.y - bot.getY() - 2.5)) - skill.reaction();
	}

	/** Sideways to where they are coming from, toward the side we already lean to. */
	private Vec3 across(Vec3 from, Vec3 moving) {
		Vec3 line = moving.horizontalDistance() > 0.12 ? moving.multiply(1, 0, 1).normalize() : bot.position().subtract(from).multiply(1, 0, 1).normalize();
		if (line.lengthSqr() < 0.5) line = bot.getLookAngle().multiply(1, 0, 1).normalize();
		Vec3 side = new Vec3(-line.z, 0, line.x);
		double lean = side.dot(bot.position().subtract(from)) + side.dot(hands.motion()) * 4;
		return Math.abs(lean) < 0.05 ? side.scale(strafeSide) : side.scale(Math.signum(lean));
	}

	private void guard() {
		aimAtBody();
		boolean hotbar = !bot.getOffhandItem().is(Items.SHIELD);
		if (planTicks <= 1 && jabFirst()) return;
		if (hotbar) hands.select(Kit.SHIELD);
		else hands.select(Kit.SWORD);
		if (!bot.isUsingItem() && planTicks < 4) hands.use(hotbar ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
		// They pulled out an axe: the shield is about to go, so get out from under it instead.
		boolean axe = target.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES) && !seen.ground && planTicks > 2 && rehearse == null;
		if (axe) {
			hands.release();
			begin(Plan.DODGE);
			escape = across(guess(0), seen.vel);
			hurtBefore = bot.hurtTime;
			return;
		}
		boolean over = seen.ground && !seen.spearUp && rehearse == null || planTicks > 45 || planTicks > 4 && !bot.isUsingItem();
		if (over) {
			hands.release();
			hands.select(Kit.SWORD);
			if (planTicks > 5) landed("Shield up");
			missed(planTicks > 4);
		}
	}

	/** Spear reach beats mace reach: a jab on the way down pushes a diver off line. */
	private boolean jabFirst() {
		if (!moves.lunge.on || hands.item(Kit.SPEAR).isEmpty() || seen.ground || bot.isUsingItem()) return false;
		if (bot.getAttackStrengthScale(0.5F) < 1 || !onTarget(2.2, 4.5) || !tries()) return false;
		hands.select(Kit.SPEAR);
		hands.stab();
		hands.select(Kit.SWORD);
		landed("Air jab");
		return true;
	}

	private void dodge() {
		hands.select(Kit.SWORD);
		if (planTicks <= 2) aimAtBody();
		if (planTicks <= 2 && jabFirst()) return;
		// Turning into the run is what makes it quick; strafing alone would not clear the smash.
		float yaw = (float) (Math.toDegrees(Math.atan2(escape.z, escape.x)) - 90);
		if (!seen.ground && planTicks < 14) turn(yaw, 5);
		else aimAtBody();
		hands.walk(escape);
		hands.sprint = true;
		if (planTicks == 3 && bot.onGround()) hands.jump = true;
		if (seen.ground || planTicks > 22 || seen.vel.y > 0.2) missed(true);
	}

	/** Someone is dashing in, or running at us behind a lowered spear. */
	private boolean charged() {
		Vec3 to = bot.position().subtract(seen.pos).multiply(1, 0, 1);
		double gap = to.length(), closing = gap < 0.01 ? 0 : seen.vel.dot(to.normalize());
		if (gap > 11 || gap < 1.9) return false;
		boolean straight = closing > seen.vel.horizontalDistance() * 0.88;
		return seen.spearUp && closing > 0.12 || straight && closing > 0.5;
	}

	private void sidestepFrom() {
		if (!moves.defence.on || !bot.onGround() || !tries()) return;
		if (seen.spearUp && gap() < 4.5 && shieldReady()) {
			begin(Plan.GUARD);
			return;
		}
		begin(Plan.SIDESTEP);
		escape = across(seen.pos, seen.vel);
		hurtBefore = bot.hurtTime;
	}

	private void sidestep() {
		aimAtBody();
		hands.select(Kit.SWORD);
		hands.walk(escape);
		if (planTicks == 1 && gap() < 6) hands.jump = true;
		double closing = seen.vel.dot(bot.position().subtract(seen.pos).multiply(1, 0, 1).normalize());
		if (planTicks > 5 && closing < 0.1 || planTicks > 16) missed(true);
	}

	/** Back to work; if their attack went past, they are close, slow and out of cooldowns. */
	private void missed(boolean count) {
		boolean safe = bot.hurtTime == 0 || bot.hurtTime < hurtBefore;
		boolean dodged = plan == Plan.DODGE || plan == Plan.SIDESTEP;
		String what = plan == Plan.SIDESTEP ? "Sidestep" : "Dive dodge";
		begin(Plan.DUEL);
		if (!count || !safe) return;
		if (dodged) landed(what);
		punish = (int) knob(Tactics.Knob.PUNISH);
		think = 14;
	}

	private void eat(int meal) {
		Vec3 away = bot.position().subtract(guess(0)).multiply(1, 0, 1).normalize();
		float yaw = (float) (Math.toDegrees(Math.atan2(away.z, away.x)) - 90);
		if (step == 0) {
			// Make room first; eating in someone's face does not work.
			if (gap() < 5.5 && ready(Kit.PEARL) && moves.grapple.on && skill.technique() >= 0.5F) {
				hands.select(Kit.PEARL);
				turn(yaw, -28);
				if (facing(yaw, -28, 4)) {
					hands.use(InteractionHand.MAIN_HAND);
					step = 1;
				}
			} else step = 1;
			if (planTicks > 12) step = 1;
			return;
		}
		if (!bot.isUsingItem()) {
			if (step == 2 && planTicks > 30 || planTicks > 90 || !ready(meal)) {
				if (step == 2 && planTicks > 30) landed("Ate");
				begin(Plan.DUEL);
				return;
			}
			if (gap() > knob(Tactics.Knob.ROOM) || planTicks > 30) {
				hands.select(meal);
				hands.use(InteractionHand.MAIN_HAND);
				if (step == 1) planTicks = 0;
				step = 2;
			}
		}
		if (step == 2 && planTicks > 34) {
			begin(Plan.DUEL);
			return;
		}
		turn(yaw + 25 * strafeSide, 5);
		hands.forward = 1;
		hands.sprint = true;
		hands.jump = !bot.isUsingItem() && bot.onGround();
	}

	/** Keeps a totem in the off hand when the next hit could be the last. Takes as long as a hand would. */
	private boolean swapTotem() {
		boolean holding = bot.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
		float health = bot.getHealth() + bot.getAbsorptionAmount();
		boolean want = totemFirst || health < 11 || threatened() && !shieldReady();
		boolean back = !totemFirst && holding && health > 16 && !threatened();
		if (holding == want && !back || bot.isUsingItem()) {
			totemDelay = skill.reaction() + 3;
			return false;
		}
		if (--totemDelay > 0) return false;
		totemDelay = skill.reaction() + 3;
		return hands.totem(back);
	}

	/** Motion a thrown item inherits from the thrower. */
	private Vec3 carried() {
		Vec3 v = hands.motion();
		return new Vec3(v.x, bot.onGround() ? 0 : v.y, v.z);
	}
}
