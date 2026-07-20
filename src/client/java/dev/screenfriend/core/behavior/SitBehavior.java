package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;

/**
 * Plop down and sit for a while. Tamables (cat, wolf, parrot) use their real
 * sitting pose; a biped is folded into one, or seated as a passenger when a
 * resource pack owns its model — see {@link dev.screenfriend.core.MobPuppet}.
 *
 * <p>The behavior does not touch the sitting flag itself. {@link Friend} derives
 * it from "the current behavior is a sit", which is what keeps one sit running
 * into the next seamlessly: clearing the flag here left a single tick of
 * standing between two sits, and a pack-supplied model restarts its whole
 * riding animation on that flicker — it read as the friend jumping up and
 * sitting back down in a fraction of a second.
 */
public final class SitBehavior implements Behavior {

	private int ticksLeft;

	public SitBehavior(int ticks) {
		this.ticksLeft = ticks;
	}

	@Override
	public void tick(Friend friend) {
		friend.velocity.mul(0.4f);
		ticksLeft--;
	}

	@Override
	public boolean isDone() {
		return ticksLeft <= 0;
	}
}
