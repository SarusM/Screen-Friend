package dev.screenfriend.core;

/**
 * A one-shot event the player asked for by hand (from the advanced settings
 * screen). At most one request is pending at a time; {@link Friend} consumes
 * it at the start of a tick, preempting whatever the friend was doing.
 *
 * <p>Requests that are merely situational stay pending until they become
 * possible — STEAL_ITEM waits for a container screen with a stealable slot —
 * but expire after a couple of minutes so a forgotten click doesn't strike
 * out of nowhere much later. Requests that are impossible for the current
 * mob outright (SIT on a slime, ROOST on anything but a bat) are dropped
 * immediately.
 */
public enum EventTrigger {
	SIT, ROOST, MOVE_HUD_BAR, STEAL_ITEM, DRAG_HOTBAR;

	private static final int PENDING_TTL_TICKS = 20 * 120;

	private static EventTrigger pending;
	private static int pendingTtl;

	public static void request(EventTrigger trigger) {
		pending = trigger;
		pendingTtl = PENDING_TTL_TICKS;
	}

	public static EventTrigger pending() {
		return pending;
	}

	public static void clear() {
		pending = null;
	}

	/** Called once per friend tick while a request waits for its moment. */
	public static void tickExpiry() {
		if (pending != null && --pendingTtl <= 0) {
			pending = null;
		}
	}
}
