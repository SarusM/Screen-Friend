package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import org.joml.Vector2f;

/**
 * Bats only: fly up to the top edge of the window and latch upside down
 * (the vanilla resting animation renders the bat hanging by its feet), doze
 * there for a while, then let go and resume normal life.
 *
 * <p>The perch height puts the top of the model's bounding box at the screen
 * edge: the renderer draws the model {@code scale} pixels tall above the feet
 * line, and the resting pose hangs the bat from the top of that box — so the
 * feet visually grip the window edge.
 */
public final class BatHangBehavior implements Behavior {

	private enum Phase {
		FLY_UP, HANG, DONE
	}

	private final Vector2f perch = new Vector2f();
	private Phase phase = Phase.FLY_UP;
	private int hangTicks;
	private int flyTimeout = 20 * 10; // give up if the perch is unreachable

	public BatHangBehavior(Friend friend) {
		perch.set(
				24 + friend.random.nextFloat() * (ScreenGeom.width() - 48),
				friend.spec.scale + 2);
		hangTicks = 20 * (6 + friend.random.nextInt(14)); // roost 6-20 s
	}

	@Override
	public void tick(Friend friend) {
		switch (phase) {
			case FLY_UP -> {
				boolean arrived = friend.walkTowards(perch, 2.2f, 3.0f);
				if (--flyTimeout <= 0 && !arrived) {
					phase = Phase.DONE; // couldn't get there; never latched
					return;
				}
				if (arrived) {
					phase = Phase.HANG;
					friend.stop();
					friend.pos.set(perch);
					// Flying up-screen leaves the model facing away; hang
					// facing the viewer like a proper roosting bat.
					friend.yaw = 0;
				}
			}
			case HANG -> {
				// Pin to the perch; re-assert each tick so the latch survives
				// puppet rebuilds and stray velocity from other systems.
				friend.stop();
				friend.pos.set(perch);
				friend.puppet().setHanging(true);
				if (--hangTicks <= 0) {
					friend.puppet().setHanging(false);
					phase = Phase.DONE;
				}
			}
			case DONE -> {
			}
		}
	}

	@Override
	public boolean isDone() {
		return phase == Phase.DONE;
	}

	@Override
	public void cancel(Friend friend) {
		friend.puppet().setHanging(false);
	}

	@Override
	public boolean allowsOffscreen() {
		// The perch sits above the normal 24px top clamp for small scales.
		return true;
	}
}
