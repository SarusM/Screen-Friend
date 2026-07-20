package dev.screenfriend.core;

import dev.screenfriend.config.FriendConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Rolls the dice on when the next prank happens and which one it is.
 * Pure logic: the caller reports which pranks are currently possible.
 */
public final class MischiefScheduler {

	public enum Prank {
		MOVE_HUD_BAR,
		STEAL_ITEM,
		DRAG_HOTBAR
	}

	private final Random random = new Random();
	private long nextPrankAtMillis = -1;

	/**
	 * @return the prank to start now, or {@code null} if it is not time yet
	 *         (or nothing is possible / Peaceful mode).
	 */
	public Prank tick(FriendConfig config, long nowMillis, boolean hudBarPossible,
			boolean stealPossible, boolean hotbarPossible) {
		if (config.aggressiveness.frequencyMultiplier <= 0) { // Peaceful
			nextPrankAtMillis = -1;
			return null;
		}

		if (nextPrankAtMillis < 0) {
			schedule(config, nowMillis);
			return null;
		}

		if (nowMillis < nextPrankAtMillis) {
			return null;
		}

		List<Prank> pool = new ArrayList<>(3);
		if (hudBarPossible && config.canMoveHudBars) pool.add(Prank.MOVE_HUD_BAR);
		if (stealPossible && config.canStealItems) pool.add(Prank.STEAL_ITEM);
		if (hotbarPossible && config.canDragHotbar) pool.add(Prank.DRAG_HOTBAR);

		if (pool.isEmpty()) {
			// Nothing possible right now — retry soon instead of burning the roll.
			nextPrankAtMillis = nowMillis + 2000;
			return null;
		}

		schedule(config, nowMillis);
		return pool.get(random.nextInt(pool.size()));
	}

	private void schedule(FriendConfig config, long nowMillis) {
		double seconds = config.mischiefMinSeconds
				+ random.nextDouble() * (config.mischiefMaxSeconds - config.mischiefMinSeconds);
		seconds /= config.aggressiveness.frequencyMultiplier;
		nextPrankAtMillis = nowMillis + (long) (seconds * 1000);
	}

	/** Push the next prank out (e.g. right after being rescued-from). */
	public void backOff(long nowMillis, int seconds) {
		nextPrankAtMillis = Math.max(nextPrankAtMillis, nowMillis + seconds * 1000L);
	}

	public void reset() {
		nextPrankAtMillis = -1;
	}
}
