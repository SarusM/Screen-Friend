package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;

/**
 * One thing the friend is currently doing. Exactly one behavior is active at a
 * time; {@link dev.screenfriend.core.Friend} ticks it until {@link #isDone()}.
 */
public interface Behavior {

	/** Called once per client tick while active. */
	void tick(Friend friend);

	boolean isDone();

	/**
	 * Called when the behavior is aborted early (screen closed, rescue click,
	 * friend dismissed, disconnect). Must undo any visual side effects
	 * (hidden slots, offset drags) — it is NOT called after normal completion.
	 */
	default void cancel(Friend friend) {
	}

	/** Short name for the debug overlay/log. */
	default String name() {
		return getClass().getSimpleName();
	}

	/** True while the behavior deliberately walks past the screen border. */
	default boolean allowsOffscreen() {
		return false;
	}

	/**
	 * True for pranks (HUD-bar theft, item stealing, hotbar dragging). Their
	 * targets are global, so the scene runs at most one prank at a time.
	 */
	default boolean isPrank() {
		return false;
	}
}
