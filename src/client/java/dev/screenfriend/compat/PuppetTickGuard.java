package dev.screenfriend.compat;

/**
 * Marks the window in which a Screen Friend puppet runs its own entity tick.
 *
 * <p>Puppets are ticked so their vanilla animations play, but a tick is also
 * where a mob throws its ambient effects into the world — a blaze's smoke, a
 * glow squid's sparkles, an enderman's portal motes. The puppet sits at the
 * player's position (so [EMF] doesn't LOD its animation), so those effects
 * would erupt inside the player, even though the friend itself only ever lives
 * on the HUD. {@code ClientLevelMixin} reads this flag to drop particles
 * spawned inside the window; the on-screen friend gets its own screen-space
 * specks from {@code ScreenParticles} instead.
 *
 * <p>Ticking is single-threaded (client thread), so a plain counter is enough;
 * the counter (rather than a boolean) just keeps nesting harmless.
 */
public final class PuppetTickGuard {

	private static int depth;

	private PuppetTickGuard() {
	}

	public static void begin() {
		depth++;
	}

	public static void end() {
		if (depth > 0) {
			depth--;
		}
	}

	public static boolean active() {
		return depth > 0;
	}
}
