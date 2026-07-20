package dev.screenfriend.compat;

/**
 * Marks the window in which Screen Friend asks a vanilla entity renderer to
 * build a render state for one of its puppets.
 *
 * <p>Most of the time the mod holds the freshly built state and tags it
 * directly. The customization-panel preview is the exception: it hands the
 * puppet to vanilla {@code InventoryScreen.renderEntityInInventoryFollowsMouse},
 * which builds (and immediately submits) the state itself, out of our reach.
 * Wrapping that call in this guard lets {@code EntityRendererMixin} tag the
 * state as it comes out of {@code createRenderState}.
 *
 * <p>Rendering is single-threaded (client render thread), so a plain counter is
 * enough; the counter (rather than a boolean) just keeps nesting harmless.
 */
public final class PuppetRenderGuard {

	private static int depth;

	private PuppetRenderGuard() {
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
