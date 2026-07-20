package dev.screenfriend.core;

/** Monotonic wall-clock milliseconds for real-time easing and cooldowns. */
public final class Clock {

	private Clock() {
	}

	public static long millis() {
		return System.nanoTime() / 1_000_000L;
	}
}
