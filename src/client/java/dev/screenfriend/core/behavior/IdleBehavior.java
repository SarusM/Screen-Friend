package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;

/** Stand still for a while. The walk animation decays into the idle pose. */
public final class IdleBehavior implements Behavior {

	private int ticksLeft;

	public IdleBehavior(int ticks) {
		this.ticksLeft = ticks;
	}

	@Override
	public void tick(Friend friend) {
		friend.velocity.mul(0.6f);
		ticksLeft--;
	}

	@Override
	public boolean isDone() {
		return ticksLeft <= 0;
	}
}
