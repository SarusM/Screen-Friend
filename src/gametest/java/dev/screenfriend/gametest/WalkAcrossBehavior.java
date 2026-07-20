package dev.screenfriend.gametest;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.behavior.Behavior;
import org.joml.Vector2f;

/** Test-only: walk straight to a fixed point (for facing-direction screenshots). */
public final class WalkAcrossBehavior implements Behavior {

	private final Vector2f target;
	private boolean arrived;

	public WalkAcrossBehavior(Vector2f target) {
		this.target = target;
	}

	@Override
	public void tick(Friend friend) {
		arrived = friend.walkTowards(target, 1.6f, 4.0f);
	}

	@Override
	public boolean isDone() {
		return arrived;
	}
}
