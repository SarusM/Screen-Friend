package dev.screenfriend.compat;

import dev.screenfriend.ScreenFriendClient;
import java.lang.reflect.Field;

/**
 * Optional-dependency bridge to <a
 * href="https://modrinth.com/mod/entity-model-features">[EMF] Entity Model
 * Features</a> (the engine that drives Fresh Animations and other OptiFine-CEM
 * resource packs).
 *
 * <p><b>The problem.</b> EMF replaces vanilla entity models with the pack's
 * animated ones, but for anything drawn inside a GUI it forces the walk-cycle
 * inputs {@code limb_swing} / {@code limb_speed} to zero (<i>"entity isn't
 * actually walking in the gui"</i>). It re-asserts that zeroing at every stage of
 * the deferred render — including at flush time, from a backup of the render
 * state — so simply overwriting the value once doesn't stick. That is right for a
 * static inventory doll, but Screen Friend's puppets really are walking across
 * the HUD, so their legs freeze.
 *
 * <p><b>The fix.</b> EMF only zeroes because its {@code isInGui()} flag is set. So
 * for the span of one puppet's picture-in-picture render (which contains every
 * re-assert, right up to the flush) we clear that flag by reflection; EMF then
 * pulls the walk values straight from the render state's {@code walkAnimationPos}
 * / {@code walkAnimationSpeed}, which the puppet's ticked walk-animation already
 * populates. The flag is restored immediately afterward, so nothing else in the
 * GUI is affected. See {@code GuiEntityRendererMixin}.
 *
 * <p>With EMF absent — or on a future version whose internals moved — every
 * method here is a no-op, and vanilla (or whatever other model engine is
 * present) animates the walk from the same render-state fields as always.
 */
public final class EmfCompat {

	private static final String CONTEXT_CLASS =
			"traben.entity_model_features.models.animation.EMFAnimationEntityContext";

	/** EMF's global "an entity is being drawn in a GUI" flag ({@code public static boolean}). */
	private static final Field IS_IN_GUI;

	static {
		Field field = null;
		try {
			Class<?> context = Class.forName(CONTEXT_CLASS);
			field = context.getField("setIsInGui");
		} catch (ClassNotFoundException notInstalled) {
			// EMF simply isn't present — the common case, nothing to log.
		} catch (ReflectiveOperationException | RuntimeException moved) {
			ScreenFriendClient.LOGGER.warn(
					"[EMF] is installed but its animation context is not shaped as expected; "
							+ "on-screen mobs may not play their walking animation", moved);
		}
		IS_IN_GUI = field;
		if (IS_IN_GUI != null) {
			ScreenFriendClient.LOGGER.debug(
					"[EMF] detected — on-screen mobs will keep their walking animations.");
		}
	}

	/** Saved value of {@link #IS_IN_GUI} between {@link #beginPuppetRender} and {@link #endPuppetRender}. */
	private static boolean savedInGui;
	private static boolean active;

	private EmfCompat() {
	}

	public static boolean isAvailable() {
		return IS_IN_GUI != null;
	}

	/**
	 * Tell EMF this puppet is NOT a static GUI entity for the remainder of its
	 * picture-in-picture render, so its walk-cycle inputs are read from the
	 * render state instead of being zeroed. Render-thread only; pair with
	 * {@link #endPuppetRender()}.
	 */
	public static void beginPuppetRender() {
		if (IS_IN_GUI == null) {
			return;
		}
		try {
			savedInGui = IS_IN_GUI.getBoolean(null);
			IS_IN_GUI.setBoolean(null, false);
			active = true;
		} catch (IllegalAccessException ignored) {
			// getField only returns public fields, so this should not happen.
		}
	}

	/** Restore EMF's GUI flag after {@link #beginPuppetRender()}. */
	public static void endPuppetRender() {
		if (IS_IN_GUI == null || !active) {
			return;
		}
		try {
			IS_IN_GUI.setBoolean(null, savedInGui);
		} catch (IllegalAccessException ignored) {
		}
		active = false;
	}

	/** {@code traben.entity_model_features.models.IEMFModel#emf$isEMFModel()}. */
	private static final java.lang.reflect.Method IS_EMF_MODEL = screenFriend$findIsEmfModel();

	private static java.lang.reflect.Method screenFriend$findIsEmfModel() {
		try {
			return Class.forName("traben.entity_model_features.models.IEMFModel")
					.getMethod("emf$isEMFModel");
		} catch (ClassNotFoundException notInstalled) {
			return null;
		} catch (ReflectiveOperationException | RuntimeException moved) {
			ScreenFriendClient.LOGGER.warn(
					"[EMF] is installed but IEMFModel is not shaped as expected", moved);
			return null;
		}
	}

	/**
	 * Whether [EMF] has replaced this model with one of a resource pack's own
	 * (FreshAnimations and friends). Such a model draws through EMF's part tree
	 * and runs the pack's animation, so the vanilla {@code ModelPart} fields are
	 * no longer what reaches the screen — posing them by hand does nothing.
	 *
	 * <p>Anything that hand-poses a model has to ask this first and back out
	 * whole rather than half: a seated friend that gets its drop but not its
	 * leg fold is a mob sliding down the screen for no visible reason.
	 */
	public static boolean isModelReplaced(Object model) {
		if (IS_EMF_MODEL == null || model == null) {
			return false;
		}
		try {
			return IS_EMF_MODEL.invoke(model) instanceof Boolean replaced && replaced;
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return false;
		}
	}
}
