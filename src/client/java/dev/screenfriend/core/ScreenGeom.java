package dev.screenfriend.core;

import dev.screenfriend.hud.OffsetElement;
import net.minecraft.client.Minecraft;
import org.joml.Vector2f;

/**
 * Screen-space helpers. Everything the friend does happens in GUI-scaled
 * coordinates (the same space {@code GuiGraphics} draws in), so GUI-scale
 * changes and window resizes are handled by simply re-reading these values.
 */
public final class ScreenGeom {

	private ScreenGeom() {
	}

	public static int width() {
		return Minecraft.getInstance().getWindow().getGuiScaledWidth();
	}

	public static int height() {
		return Minecraft.getInstance().getWindow().getGuiScaledHeight();
	}

	/**
	 * Vanilla on-screen center of a HUD bar (offset zero). Derived from the
	 * layout in {@code Gui.renderPlayerHealth}/{@code renderItemHotbar}:
	 * status bars sit in two 81px groups either side of screen center,
	 * 39px above the bottom; the hotbar is centered, 22px tall.
	 */
	public static Vector2f barCenter(OffsetElement element) {
		float w = width();
		float h = height();
		return switch (element) {
			case HEARTS -> new Vector2f(w / 2f - 91 + 40, h - 35);
			case FOOD -> new Vector2f(w / 2f + 91 - 40, h - 35);
			case ARMOR -> new Vector2f(w / 2f - 91 + 40, h - 45);
			case HOTBAR -> new Vector2f(w / 2f, h - 11);
		};
	}

	/** Half extents of a bar's clickable/grabbable box. */
	public static Vector2f barHalfSize(OffsetElement element) {
		return element == OffsetElement.HOTBAR ? new Vector2f(91, 11) : new Vector2f(41, 6);
	}

	/** Closest point on the screen border to {@code from}, pushed slightly outside. */
	public static Vector2f nearestEdgePoint(Vector2f from) {
		float w = width();
		float h = height();
		float dLeft = from.x;
		float dRight = w - from.x;
		float dTop = from.y;
		float dBottom = h - from.y;
		float min = Math.min(Math.min(dLeft, dRight), Math.min(dTop, dBottom));
		if (min == dLeft) return new Vector2f(-8, from.y);
		if (min == dRight) return new Vector2f(w + 8, from.y);
		if (min == dTop) return new Vector2f(from.x, -8);
		return new Vector2f(from.x, h + 8);
	}
}
