package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import org.joml.Vector2f;

/** Scamper away after being caught (rescue click). */
public final class FleeBehavior implements Behavior {

	private static final float FLEE_SPEED = 3.2f;

	private final Vector2f target = new Vector2f();
	private boolean initialized;
	private boolean arrived;
	private int safetyTicks = 20 * 8;

	@Override
	public void tick(Friend friend) {
		if (!initialized) {
			// Run to a far corner-ish point away from the current position.
			float x = friend.pos.x < ScreenGeom.width() / 2f ? ScreenGeom.width() - 30 : 30;
			float y = friend.pos.y < ScreenGeom.height() / 2f ? ScreenGeom.height() - 40 : 40;
			target.set(x, y);
			initialized = true;
		}
		arrived = friend.walkTowards(target, FLEE_SPEED, 6.0f);
		safetyTicks--;
	}

	@Override
	public boolean isDone() {
		return arrived || safetyTicks <= 0;
	}
}
