package dev.screenfriend.hud;

import dev.screenfriend.ScreenFriendClient;
import dev.screenfriend.render.FriendRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import dev.screenfriend.core.Clock;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Vector2f;

/**
 * HUD wiring. Two jobs:
 *
 * <ol>
 * <li>Wrap the vanilla health/food/armor/hotbar HUD elements so the offsets
 * in {@link HudOffsets} translate them. When an offset is zero the original
 * element renders untouched — behavior is 100% vanilla.</li>
 * <li>Register the friend itself as a late HUD layer (above chat) so it walks
 * on top of everything.</li>
 * </ol>
 */
public final class HudSetup {

	private HudSetup() {
	}

	public static void register() {
		wrap(VanillaHudElements.HEALTH_BAR, OffsetElement.HEARTS);
		wrap(VanillaHudElements.FOOD_BAR, OffsetElement.FOOD);
		wrap(VanillaHudElements.ARMOR_BAR, OffsetElement.ARMOR);
		wrap(VanillaHudElements.HOTBAR, OffsetElement.HOTBAR);

		HudElementRegistry.attachElementAfter(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(ScreenFriendClient.MOD_ID, "friend"),
				(graphics, deltaTracker) -> {
					if (Minecraft.getInstance().screen != null) {
						return; // drawn above the screen by ScreenHooks instead
					}
					HudOffsets.update(Clock.millis());
					FriendRenderer.render(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
				});
	}

	private static void wrap(Identifier vanillaId, OffsetElement element) {
		HudElementRegistry.replaceElement(vanillaId, original -> new OffsetHudElement(original, element));
	}

	private record OffsetHudElement(HudElement original, OffsetElement element) implements HudElement {
		@Override
		public void render(net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.client.DeltaTracker deltaTracker) {
			HudOffsets.update(Clock.millis());
			Vector2f offset = HudOffsets.rendered(element);
			if (HudOffsets.get(element).isZero()) {
				original.render(graphics, deltaTracker);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(offset.x, offset.y);
			original.render(graphics, deltaTracker);
			graphics.pose().popMatrix();
		}
	}
}
