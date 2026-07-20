package dev.screenfriend.core;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.config.FriendConfig;
import dev.screenfriend.config.MobSpec;
import dev.screenfriend.core.behavior.BatHangBehavior;
import dev.screenfriend.core.behavior.Behavior;
import dev.screenfriend.core.behavior.DragHotbarBehavior;
import dev.screenfriend.core.behavior.IdleBehavior;
import dev.screenfriend.core.behavior.MoveHudBarBehavior;
import dev.screenfriend.core.behavior.SitBehavior;
import dev.screenfriend.core.behavior.StealItemBehavior;
import dev.screenfriend.core.behavior.WanderBehavior;
import dev.screenfriend.render.ScreenParticles;
import dev.screenfriend.screen.ItemTheftController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2f;

import java.util.Random;

/**
 * One creature of the on-screen scene ({@link FriendManager} owns the list).
 * Lives entirely in GUI-scaled screen coordinates; ticked at 20 TPS from
 * {@code END_CLIENT_TICK}, rendered every frame with positions interpolated
 * between the previous and current tick. Each friend has its own
 * {@link MobSpec} (model, texture, size) and its own animation puppet.
 */
public final class Friend {

	/** Model/texture/size for this friend; swapped in place by scene sync. */
	public MobSpec spec;

	private final PuppetHolder puppet = new PuppetHolder(this);

	public final Vector2f pos = new Vector2f();
	public final Vector2f prevPos = new Vector2f();
	public final Vector2f velocity = new Vector2f();
	/** Extra body yaw relative to "facing the viewer" (degrees). */
	public float yaw;
	public float prevYaw;

	/** Visual copy of the stack being carried; real stack stays in its slot. */
	public ItemStack carried = ItemStack.EMPTY;

	public final Random random = new Random();

	private Behavior behavior = new IdleBehavior(20);

	// Hop gait state (rabbits, slimes, frogs): movement happens in arcs.
	private boolean airborne;
	private int hopAirTicks;
	private int hopDuration;
	private int hopRestTicks;
	private final Vector2f hopVelocity = new Vector2f();
	/** Visual height above the "ground line" while hopping (negative = up). */
	private float hopY;
	private float prevHopY;
	/** How far the friend has folded into a seat: 0 standing, 1 seated. */
	private float sitBlend;
	private float prevSitBlend;
	private int tickCounter;

	/**
	 * How far the seated pose lowers the model, as a fraction of its height.
	 * A biped's borrowed riding pose seats it on its hips, about 3/8 of standing
	 * height up, minus a little for the folded legs' thickness — so without this
	 * the mob perches on nothing.
	 */
	private static final float SIT_DROP = 0.32f;

	/** Ticks to fold into the seat, and to get back up. */
	private static final float SIT_BLEND_PER_TICK = 1.0f / 10.0f;

	Friend(MobSpec spec, float startX, float startY) {
		this.spec = spec;
		pos.set(startX, startY);
		prevPos.set(pos);
	}

	public PuppetHolder puppet() {
		return puppet;
	}

	// ---- simulation ------------------------------------------------------

	void tick(Minecraft minecraft) {
		prevPos.set(pos);
		prevYaw = yaw;
		prevHopY = hopY;
		prevSitBlend = sitBlend;
		tickCounter++;

		behavior.tick(this);
		if (behavior.isDone()) {
			behavior = pickNextBehavior(minecraft);
		}

		if (puppet.gait() == PuppetHolder.Gait.HOP) {
			applyHopGait();
		} else {
			airborne = false;
			hopY = 0;
			if (puppet.leavesWalkTrail()
					&& velocity.lengthSquared() > 0.16f && tickCounter % 3 == 0) {
				ScreenParticles.trail(pos.x, pos.y, puppet.particleColor());
			}
		}

		pos.add(velocity);
		clampToScreen();

		if (velocity.lengthSquared() > 0.01f) {
			// bodyRot 180 = facing the viewer; positive yaw turns the model
			// toward screen-left (same convention as the vanilla inventory
			// preview, which computes bodyRot from "mouse left of center").
			// Walking down-screen faces the camera, walking left faces left.
			float target = (float) Math.toDegrees(Math.atan2(-velocity.x, velocity.y));
			yaw += wrapDegrees(target - yaw) * 0.35f;
		}

		// Derived, not set by the behavior, and read after the swap above: a sit
		// followed straight by another sit never leaves the seated state, so
		// nothing flickers between them. Re-asserted every tick so the state
		// also survives the puppet being rebuilt mid-sit (a config change).
		puppet.setSitting(behavior instanceof SitBehavior);

		// A pack-seated friend gets its pose from the pack's riding animation,
		// which flips as a boolean the moment the puppet mounts — so the drop
		// has to arrive with it, or the friend sits in mid-air and slides down
		// after. Only the hand-folded vanilla pose can ease in, because that
		// fold reads this same blend and moves with it.
		float seated = puppet.isSitting() ? 1.0f : 0.0f;
		float rate = puppet.usesPackModel() ? 1.0f : SIT_BLEND_PER_TICK;
		sitBlend += Math.clamp(seated - sitBlend, -rate, rate);

		puppet.tickAnimation();
	}

	/**
	 * Build the behavior for a hand-triggered event, or null if this friend
	 * can't do it right now (the manager then asks the next friend).
	 */
	Behavior buildTriggeredBehavior(EventTrigger requested, Minecraft minecraft) {
		return switch (requested) {
			case SIT -> puppet.canSit() ? new SitBehavior(randomSitTicks()) : null;
			case ROOST -> puppet.canHang() ? new BatHangBehavior(this) : null;
			case MOVE_HUD_BAR -> MoveHudBarBehavior.tryCreate(this);
			case STEAL_ITEM -> StealItemBehavior.tryCreate(minecraft, this);
			case DRAG_HOTBAR -> new DragHotbarBehavior();
		};
	}

	private int randomSitTicks() {
		return 20 * 3 + random.nextInt(20 * 12); // 3-15 s
	}

	private Behavior pickNextBehavior(Minecraft minecraft) {
		FriendConfig config = ConfigIO.get();
		boolean screenOpen = minecraft.screen != null;
		boolean stealPossible = minecraft.screen instanceof AbstractContainerScreen<?> screen
				&& ItemTheftController.hasStealableSlot(screen);

		// One prank at a time across the whole scene: the shared scheduler
		// times them, and whichever friend asks first performs it.
		MischiefScheduler.Prank prank = FriendManager.prankInProgress() ? null
				: FriendManager.scheduler().tick(config, Clock.millis(),
						config.canMoveHudBars, stealPossible, config.canDragHotbar && !screenOpen);

		if (prank != null) {
			dev.screenfriend.ScreenFriendClient.LOGGER.debug("Friend starts prank: {}", prank);
			switch (prank) {
				case MOVE_HUD_BAR -> {
					MoveHudBarBehavior moveBar = MoveHudBarBehavior.tryCreate(this);
					if (moveBar != null) {
						return moveBar;
					}
				}
				case STEAL_ITEM -> {
					StealItemBehavior steal = StealItemBehavior.tryCreate(minecraft, this);
					if (steal != null) {
						return steal;
					}
				}
				case DRAG_HOTBAR -> {
					return new DragHotbarBehavior();
				}
			}
		}

		// No prank: mob-specific loafing first — bats roost upside down at the
		// top of the window, tamables and bipeds plop down a while.
		if (puppet.canHang() && random.nextFloat() * 100.0f < config.roostChancePercent) {
			return new BatHangBehavior(this);
		}
		if (puppet.canSit() && random.nextFloat() * 100.0f < config.sitChancePercent) {
			return new SitBehavior(randomSitTicks());
		}
		// Otherwise idle a moment or wander somewhere new.
		return random.nextFloat() < 0.35f
				? new IdleBehavior(20 + random.nextInt(60))
				: new WanderBehavior(this);
	}

	/**
	 * Movement in hops: behaviors keep steering via velocity as usual, but the
	 * gait only releases that motion in bursts — rest on the ground, then leap
	 * along a parabolic arc. The dummy entity gets launch/land events so mobs
	 * with real jump animation (slime squish, rabbit legs) react.
	 */
	private void applyHopGait() {
		if (airborne) {
			hopAirTicks++;
			float t = hopAirTicks / (float) hopDuration;
			hopY = -hopArcHeight() * 4.0f * t * (1.0f - t);
			velocity.set(hopVelocity);
			if (hopAirTicks >= hopDuration) {
				airborne = false;
				hopY = 0;
				hopRestTicks = 4 + random.nextInt(6);
				velocity.set(0, 0);
				puppet.onHopLand();
				ScreenParticles.burst(pos.x, pos.y, puppet.particleColor(), 7, 1.4f);
			}
		} else {
			Vector2f desired = new Vector2f(velocity);
			velocity.set(0, 0);
			hopY = 0;
			if (hopRestTicks > 0) {
				hopRestTicks--;
			} else if (desired.lengthSquared() > 0.02f) {
				airborne = true;
				hopAirTicks = 0;
				hopDuration = 8 + random.nextInt(4);
				// Compensate for rest time so average travel speed matches walking.
				hopVelocity.set(desired).mul((hopDuration + 8.0f) / hopDuration);
				if (hopVelocity.length() > 3.5f) {
					hopVelocity.normalize(3.5f);
				}
				velocity.set(hopVelocity);
				puppet.onHopLaunch();
				ScreenParticles.burst(pos.x, pos.y, puppet.particleColor(), 3, 0.8f);
			}
		}
	}

	private float hopArcHeight() {
		return spec.scale * 0.4f;
	}

	/** Replace the current behavior, cancelling the old one. */
	public void setBehavior(Behavior newBehavior) {
		behavior.cancel(this);
		behavior = newBehavior;
	}

	public Behavior behavior() {
		return behavior;
	}

	/**
	 * Steer toward {@code target}. Returns true once within {@code arriveDist}.
	 * Slows down on approach so movement looks organic, not robotic.
	 */
	public boolean walkTowards(Vector2f target, float speed, float arriveDist) {
		Vector2f delta = new Vector2f(target).sub(pos);
		float dist = delta.length();
		if (dist <= arriveDist) {
			velocity.mul(0.4f);
			return true;
		}
		float effective = Math.min(speed, dist * 0.25f + 0.3f);
		delta.normalize(effective);
		// Ease velocity toward the desired vector for smooth turns.
		velocity.lerp(delta, 0.45f);
		return false;
	}

	public void stop() {
		velocity.set(0, 0);
	}

	private void clampToScreen() {
		// Keep the feet inside the screen unless a behavior deliberately walks off.
		if (behavior.allowsOffscreen()) {
			return;
		}
		pos.x = Math.clamp(pos.x, 8, ScreenGeom.width() - 8);
		pos.y = Math.clamp(pos.y, 24, ScreenGeom.height() - 4);
	}

	// ---- render access ---------------------------------------------------

	public float renderX(float partialTick) {
		return org.joml.Math.lerp(prevPos.x, pos.x, partialTick);
	}

	public float renderY(float partialTick) {
		return org.joml.Math.lerp(prevPos.y, pos.y, partialTick)
				+ org.joml.Math.lerp(prevHopY, hopY, partialTick);
	}

	/**
	 * How far this friend has folded into its seat this frame, 0 to 1. Drives
	 * the leg fold and the drop onto the ground line together — apart, the legs
	 * snapped shut while the body slid down after them, and the friend read as
	 * teleporting instead of sitting.
	 */
	public float sitBlend(float partialTick) {
		float blend = org.joml.Math.lerp(prevSitBlend, sitBlend, partialTick);
		// Smoothstep: ease the ends, spend the speed in the middle.
		return blend * blend * (3.0f - 2.0f * blend);
	}

	/** How far to lower the model for the seated pose, in screen pixels. */
	public float sitOffset(float partialTick) {
		return spec.scale * SIT_DROP * sitBlend(partialTick);
	}

	public float renderYaw(float partialTick) {
		return prevYaw + wrapDegrees(yaw - prevYaw) * partialTick;
	}

	/** Screen-space bounding box hit test (for rescue clicks). */
	public boolean isHit(double mouseX, double mouseY) {
		float size = spec.scale;
		float feetY = pos.y + hopY;
		return mouseX >= pos.x - size * 0.6f && mouseX <= pos.x + size * 0.6f
				&& mouseY >= feetY - size * 1.1f && mouseY <= feetY + size * 0.15f;
	}

	private static float wrapDegrees(float degrees) {
		degrees %= 360.0f;
		if (degrees >= 180.0f) degrees -= 360.0f;
		if (degrees < -180.0f) degrees += 360.0f;
		return degrees;
	}
}
