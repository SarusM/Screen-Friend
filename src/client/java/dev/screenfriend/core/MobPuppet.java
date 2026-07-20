package dev.screenfriend.core;

import dev.screenfriend.ScreenFriendClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.animal.turtle.Turtle;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * A client-only living entity used purely as an animation puppet — never
 * added to the level. One shared pipeline for BOTH the on-screen friend and
 * the customization panel preview, so fixes (real ticking for keyframed
 * animations, zombification/shiver opt-outs, safe fallbacks) apply to both.
 *
 * <p>The puppet is re-anchored to the local player's position every tick, and
 * each tick deliberately "walks" the friend's world-equivalent distance from
 * that anchor: {@code calculateEntityAnimation} derives the walk cycle from the
 * per-tick position delta. That delta stays exactly the motion we mean no
 * matter where the anchor is, because {@link #tick} sets the entity to the
 * anchor, snapshots it as the previous position, THEN steps it by the walked
 * distance — the player's own travel between ticks never enters the delta.
 *
 * <p>Following the player (rather than a fixed point far away) keeps the puppet
 * within a block of the camera. That matters for [EMF] Entity Model Features,
 * whose animation LOD throttles the frame rate of models past
 * {@code animationLODDistance} blocks: a puppet pinned dozens of blocks up drew
 * its walk cycle at a fraction of the frame rate (visible choppiness). The
 * position is otherwise invisible — the HUD draw places the model by an
 * explicit translation, and its light is forced full-bright — so this is a
 * no-op without EMF.
 */
public final class MobPuppet {

	/**
	 * Height above the player's feet to anchor the puppet, in blocks. Small so
	 * EMF sees the puppet right next to the camera (no animation LOD), inside
	 * the player's own air column rather than the floor block.
	 */
	private static final double ANCHOR_HEIGHT = 0.5;

	private final LivingEntity entity;
	private Vec3 anchor;
	private boolean tickingBroken;
	/** Adaptive damper for mobs whose walk animation overdrives (creaking). */
	private float paceScale = 1.0f;
	private boolean sitting;
	/** Client-only vehicle that makes a seated biped a real passenger. */
	private Entity seat;
	/**
	 * The renderer the model probes below were answered against. The dispatcher
	 * builds new renderers on every resource reload, so comparing identities
	 * re-answers the probes the moment a pack is enabled or disabled mid-session
	 * — a cached "vanilla model" from before a reload had this puppet hand-posing
	 * parts the new pack model no longer draws.
	 */
	private Object probedRenderer;
	private boolean humanoid;
	private boolean packModel;
	/** Whether the pack model's own animation can express the seat at all. */
	private boolean packSeats;

	private MobPuppet(LivingEntity entity, Vec3 anchor) {
		this.entity = entity;
		this.anchor = anchor;
	}

	/** @return null if the type cannot be instantiated as a living entity. */
	public static MobPuppet create(EntityType<?> type, ClientLevel level) {
		try {
			Entity created = type.create(level, EntitySpawnReason.LOAD);
			if (created instanceof LivingEntity living) {
				prepare(living);
				return new MobPuppet(living, anchor());
			}
		} catch (RuntimeException e) {
			ScreenFriendClient.LOGGER.warn("Could not create '{}' as a screen puppet",
					EntityType.getKey(type), e);
		}
		return null;
	}

	private static Vec3 anchor() {
		Minecraft minecraft = Minecraft.getInstance();
		Vec3 base = minecraft.player != null ? minecraft.player.position() : Vec3.ZERO;
		return base.add(0, ANCHOR_HEIGHT, 0);
	}

	private static void prepare(LivingEntity living) {
		living.setSilent(true);
		living.setInvulnerable(true);
		living.noPhysics = true;
		// Opt out of ambient "distress" shaking: piglins/hoglins zombifying
		// outside the Nether, striders shivering outside lava.
		if (living instanceof AbstractPiglin piglin) piglin.setImmuneToZombification(true);
		if (living instanceof Hoglin hoglin) hoglin.setImmuneToZombification(true);
		if (living instanceof Strider strider) strider.setSuffocating(false);
	}

	public LivingEntity entity() {
		return entity;
	}

	/**
	 * Run the puppet's real client tick so keyframed/ambient animations play
	 * (axolotl, breeze, bat, squid, dragon, …), walking it {@code worldSpeed}
	 * blocks so the tick itself drives the walk cycle. Types whose tick throws
	 * fall back to minimal animation permanently instead of crashing.
	 *
	 * @param worldSpeed distance walked this tick, in blocks (0 = standing)
	 */
	public void tick(float worldSpeed) {
		// Re-anchor to the player each tick so the puppet stays next to the
		// camera (see class doc: keeps EMF from LOD-throttling its animation).
		// The walk delta below is unaffected — it is measured within this tick,
		// from the anchor, not across ticks.
		anchor = anchor();
		worldSpeed *= paceScale;
		if (entity instanceof Turtle) {
			// The turtle's land-crawl pose swings the flippers by up to
			// 8 RADIANS × limb swing — tuned for its barely-moving beach
			// shuffle. Any ordinary walking pace whirls them in full circles
			// (the pace ratchet can't see this: walkAnimation itself stays
			// under 1), so hold the turtle to a crawl.
			worldSpeed = Math.min(worldSpeed, 0.03f);
		}
		if (seat != null) {
			// Riding positions the passenger from its vehicle, so the seat has
			// to travel with the anchor or the puppet would be dragged away
			// from the camera and lose its animation LOD.
			seat.setPos(anchor.x, anchor.y, anchor.z);
		}
		entity.setPos(anchor.x, anchor.y, anchor.z);
		// Truthful motion state: renderers gate whole animations on it. The
		// dolphin only swims while deltaMovement is horizontally non-zero,
		// bee wings only flap while airborne — and inversely, a chicken
		// flaps in panic unless it IS on the ground.
		Vec3 motion = new Vec3(worldSpeed, 0.0, 0.0);
		entity.setDeltaMovement(motion);
		entity.setOnGround(!(entity instanceof FlyingAnimal) && !entity.isNoGravity());
		entity.fallDistance = 0;
		// Replicate ClientLevel.tickNonPassenger exactly: the LEVEL — not
		// Entity.tick() — captures the previous state and advances tickCount.
		// Since the puppet has no level, we are that level. Skipping the
		// increment freezes ageInTicks, and every ageInTicks-driven animation
		// (blaze rods, phantom wings) degenerates into a 20Hz partial-tick
		// sawtooth that looks like a hyper-fast twitch.
		entity.setOldPosAndRot();
		entity.tickCount++;
		// Give the tick a real position delta to measure: the client aiStep
		// runs calculateEntityAnimation, which routes the walked distance
		// through the mob's OWN updateWalkAnimation (default ×4 swing, frog
		// ×25, camel ×6 + dash gate, babies ×3 cycle rate). Hand-feeding
		// walkAnimation.update() instead bypassed those per-mob multipliers
		// AND fought the zero-delta update the tick applies to a pinned
		// entity, leaving every walk cycle slow at half amplitude. The pos is
		// re-anchored at the top of each tick, so the puppet never drifts.
		entity.setPos(anchor.x + worldSpeed, anchor.y, anchor.z);
		if (!tickingBroken) {
			// The tick is also where a mob throws its ambient effects into the
			// world (blaze smoke, glow-squid sparkles). The puppet stands at the
			// player, so without this guard they erupt inside them — see
			// ClientLevelMixin. finally, so a throwing tick can't leave the
			// world's own particles suppressed.
			dev.screenfriend.compat.PuppetTickGuard.begin();
			try {
				entity.tick();
			} catch (RuntimeException e) {
				tickingBroken = true;
				ScreenFriendClient.LOGGER.warn(
						"{} refuses to tick as a screen puppet; animations will be limited",
						EntityType.getKey(entity.getType()), e);
			} finally {
				dev.screenfriend.compat.PuppetTickGuard.end();
			}
			// The tick dampens deltaMovement; re-assert it so render-state
			// extraction (dolphin isMoving, bee isOnGround) sees the motion.
			entity.setDeltaMovement(motion);
			if (entity instanceof Squid squid
					&& squid.tentacleMovement >= (float) (Math.PI * 2)) {
				// The client clamps the tentacle cycle at 2π and waits for
				// the SERVER to send entity event 19 to restart it. The
				// puppet has no server, so be it: 2π ≡ 0, the loop stays
				// seamless.
				squid.handleEntityEvent((byte) 19);
			}
		}
		if (tickingBroken) {
			// No tick measured the walk: apply vanilla's default formula.
			entity.walkAnimation.update(Math.min(worldSpeed * 4.0f, 1.0f), 0.4f, 1.0f);
		}
		// Mobs like the creaking tune updateWalkAnimation for a far slower
		// natural pace (distance ×25, swing capped at 3), so our screen pace
		// overdrives them into a frantic stomp. Probe the response and
		// ratchet the fed pace into the vanilla full-walk band (swing ≤ 1),
		// recovering gently if we overshot downward.
		float swing = entity.walkAnimation.speed();
		if (swing > 1.0f) {
			paceScale /= swing;
		} else if (paceScale < 1.0f && swing < 0.8f && worldSpeed > 0.01f) {
			paceScale = Math.min(1.0f, paceScale * 1.05f);
		}
		if (entity instanceof Strider strider) {
			strider.setSuffocating(false); // its own tick re-evaluates "am I cold"
		}
	}

	/**
	 * Point the model. Applied after {@link #tick} so it wins over whatever
	 * body/head rotation the entity's own tick computed.
	 *
	 * @param bodyYaw absolute body yaw in degrees (180 = facing the viewer)
	 */
	public void setFacing(float bodyYaw) {
		if (entity instanceof EnderDragon) {
			// The dragon model is built facing +Z — backwards vs every other
			// mob — and its renderer reads yaw from the flight history its
			// own tick records, not from the render-state bodyRot override.
			bodyYaw += 180.0f;
		}
		entity.yBodyRotO = entity.yBodyRot;
		entity.yHeadRotO = entity.yHeadRot;
		entity.yRotO = entity.getYRot();
		entity.yBodyRot = bodyYaw;
		entity.yHeadRot = bodyYaw;
		entity.setYRot(bodyYaw);
		entity.setXRot(0.0f);
	}

	/** Hop take-off → model-level reactions where the mob supports them. */
	public void startJumpAnimation() {
		if (entity instanceof Slime slime) {
			slime.targetSquish = 1.0f; // stretch on take-off, like a real slime jump
		}
		if (entity instanceof Rabbit rabbit) {
			try {
				rabbit.startJumping(); // 10-tick leg animation, advanced by its own aiStep
			} catch (RuntimeException ignored) {
			}
		}
	}

	/** Hop landing. */
	public void landAnimation() {
		if (entity instanceof Slime slime) {
			slime.targetSquish = -0.5f; // squash on landing
		}
	}

	// ---- sitting / roosting ---------------------------------------------

	/**
	 * Mobs that can sit: the tamables (cat, wolf, parrot), whose renderers read
	 * {@code isInSittingPose} straight off the entity, and a biped — folded into
	 * the borrowed riding pose when its model is vanilla, or seated as a real
	 * passenger when a pack supplies the model. A pack model whose animation
	 * never reads {@code is_riding} can't show either, so such a mob doesn't sit
	 * at all: a seat request that draws nothing would leave only the drop,
	 * sliding the friend down the screen for no visible reason.
	 */
	public boolean canSit() {
		if (entity instanceof TamableAnimal) {
			return true;
		}
		if (!isHumanoid()) {
			return false;
		}
		probeModel();
		return !packModel || packSeats;
	}

	/**
	 * True for mobs drawn through a {@link HumanoidRenderState} (zombies,
	 * skeletons, endermen, piglins, …, modded bipeds included). Probed with a
	 * blank render state so it tracks the actual model rather than a
	 * hand-maintained list of entity classes.
	 */
	public boolean isHumanoid() {
		probeModel();
		return humanoid;
	}

	/**
	 * Answer the three model questions — humanoid render state? pack-supplied
	 * model? pack able to seat it? — against the CURRENT renderer, re-answering
	 * whenever a resource reload has produced a new one. Probing failures keep
	 * the previous answers and retry on the next call rather than latching.
	 */
	private void probeModel() {
		net.minecraft.client.renderer.entity.EntityRenderer<? super LivingEntity, ?> renderer;
		try {
			renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
		} catch (RuntimeException noRenderer) {
			return;
		}
		if (renderer == probedRenderer) {
			return;
		}
		try {
			humanoid = renderer.createRenderState() instanceof HumanoidRenderState;
		} catch (RuntimeException e) {
			humanoid = false;
		}
		try {
			packModel = renderer
					instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> living
					&& dev.screenfriend.compat.EmfCompat.isModelReplaced(living.getModel());
			packSeats = packModel && PackVariants.packAnimatesRiding(entity);
		} catch (RuntimeException e) {
			packModel = false;
			packSeats = false;
		}
		probedRenderer = renderer;
	}

	/**
	 * Sitting is a synced-data flag on tamables, so only goals — which never
	 * run on a client-only puppet — could fight it.
	 */
	public void setSitting(boolean sitting) {
		// Asked to sit but unable to show it (a reload can bring in a pack
		// whose animation ignores riding, mid-sit): hold "standing" instead,
		// so the drop that follows this flag never applies without a pose.
		sitting = sitting && canSit();
		this.sitting = sitting;
		if (entity instanceof TamableAnimal tamable) {
			tamable.setInSittingPose(sitting);
			return;
		}
		// A biped has no sitting flag, so give it the one state that every
		// animation system already knows how to pose: riding. Vanilla's
		// HumanoidModel folds the legs off isPassenger, and [EMF] reads its
		// own `is_riding` variable straight from Entity.isPassenger() — so a
		// resource pack that animates a mob in a boat (FreshAnimations does,
		// for most mobs) animates this too. Posing the model by hand reached
		// neither: a pack-supplied model draws through EMF's part tree, not
		// the vanilla ModelPart fields, so the fold silently did nothing and
		// left the friend with only its drop — sliding down the screen for no
		// reason.
		if (!usesPackModel()) {
			// The vanilla model is posed directly, a fraction at a time, so the
			// legs fold as the friend comes down rather than snapping shut.
			// Riding would defeat that: isPassenger swings them in one frame.
			// A reload can also swap the pack model back out mid-sit, so make
			// sure no passenger state lingers on the now-vanilla path.
			dismount();
			return;
		}
		if (sitting) {
			mount();
		} else {
			dismount();
		}
	}

	/**
	 * Whether a resource pack has supplied this mob's model through [EMF].
	 * Such a model draws through EMF's own part tree and runs the pack's
	 * animations, so the vanilla {@code ModelPart} fields we would pose are not
	 * what reaches the screen — the seat has to be asked for in a language the
	 * pack understands instead.
	 */
	public boolean usesPackModel() {
		probeModel();
		return packModel;
	}

	/**
	 * Seat the puppet on a client-only vehicle of its own. Never added to the
	 * level and never drawn — it exists only so the puppet reports itself as a
	 * passenger. Kept at the puppet's anchor so riding can't drag it away from
	 * the camera (see the class doc on [EMF]'s animation LOD).
	 */
	private void mount() {
		if (entity.isPassenger()) {
			return;
		}
		try {
			if (seat == null) {
				seat = EntityType.OAK_BOAT.create(entity.level(), EntitySpawnReason.LOAD);
				if (seat == null) {
					return;
				}
				seat.setInvisible(true);
				seat.noPhysics = true;
			}
			seat.setPos(entity.getX(), entity.getY(), entity.getZ());
			entity.startRiding(seat, true, true);
		} catch (RuntimeException refused) {
			ScreenFriendClient.LOGGER.warn("{} refuses to be seated as a screen puppet",
					EntityType.getKey(entity.getType()), refused);
			seat = null;
		}
	}

	private void dismount() {
		if (entity.isPassenger()) {
			try {
				entity.stopRiding();
			} catch (RuntimeException ignored) {
				// Worst case it stays seated; the next rebuild clears it.
			}
		}
	}

	public boolean isSitting() {
		return sitting;
	}

	public boolean canHang() {
		return entity instanceof Bat;
	}

	/**
	 * Bats: the resting flag plays the vanilla upside-down roost animation
	 * (the bat's own tick swaps its fly/rest {@code AnimationState}s, and the
	 * un-resting logic lives server-side, so the flag is stable here).
	 */
	public void setHanging(boolean hanging) {
		if (entity instanceof Bat bat) {
			bat.setResting(hanging);
		}
	}

	public boolean isHanging() {
		return entity instanceof Bat bat && bat.isResting();
	}

	// ---- cat variants ----------------------------------------------------

	/**
	 * Dress the puppet in the given vanilla variant id (cat, chicken, cow, pig,
	 * frog, wolf). Unknown ids — including one left over from a different mob —
	 * leave the spawn variant untouched. See {@link MobVariants}.
	 */
	public void applyVariant(String variantId) {
		MobVariants.apply(entity, variantId);
	}

	/**
	 * Feed the inputs that resource packs pick model/texture variants from.
	 *
	 * <p>OptiFine-convention packs (which both EMF and ETF implement) select a
	 * variant with rules over the entity itself — {@code name.N=Slenderman}
	 * matches a custom name, {@code weights.N} rolls against the entity's
	 * identity. Rather than enumerate variants, which no API exposes for an
	 * arbitrary pack, we hand the puppet those inputs and let the pack's own
	 * rules decide. Works for any mob and any such pack, with no per-mob code.
	 *
	 * @param name blank to leave the puppet unnamed
	 * @param seed 0 keeps the puppet's own identity; otherwise a stable reroll
	 */
	public void applyPackVariant(String name, int seed) {
		entity.setCustomName(name == null || name.isBlank()
				? null : net.minecraft.network.chat.Component.literal(name));
		if (seed > 0) {
			entity.setUUID(uuidForSeed(seed));
		}
	}

	/**
	 * The identity a seed stands for. Deterministic, so the same seed always
	 * resolves to the same pack variant — and so {@link PackVariants}, which
	 * probes seeds to discover skins, and this, which applies one, agree.
	 */
	public static java.util.UUID uuidForSeed(int seed) {
		return java.util.UUID.nameUUIDFromBytes(
				("screen_friend:variant:" + seed).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	/** Variant ids this puppet's mob can wear, empty when it has none. */
	public List<String> variantIds() {
		return MobVariants.idsFor(entity);
	}

	/** Put a villager puppet to a trade; ignored by every other mob. */
	public void applyProfession(String professionId) {
		MobVariants.applyProfession(entity, professionId);
	}
}
