package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import org.joml.Vector2f;

/** Pick a random point on screen and stroll there. */
public final class WanderBehavior implements Behavior {

	private static final float WALK_SPEED = 1.6f;

	private final Vector2f target = new Vector2f();
	private boolean arrived;
	private int safetyTicks = 20 * 15; // never wander forever

	public WanderBehavior(Friend friend) {
		target.set(
				16 + friend.random.nextFloat() * (ScreenGeom.width() - 32),
				32 + friend.random.nextFloat() * (ScreenGeom.height() - 40));
	}

	@Override
	public void tick(Friend friend) {
		arrived = friend.walkTowards(target, WALK_SPEED, 4.0f);
		safetyTicks--;
	}

	@Override
	public boolean isDone() {
		return arrived || safetyTicks <= 0;
	}
}
