package dev.screenfriend.screen;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.core.Friend;
import dev.screenfriend.core.FriendManager;
import dev.screenfriend.core.ScreenGeom;
import dev.screenfriend.core.behavior.FleeBehavior;
import dev.screenfriend.hud.HudOffsets;
import dev.screenfriend.hud.OffsetElement;
import dev.screenfriend.render.FriendRenderer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import dev.screenfriend.core.Clock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.joml.Vector2f;

/**
 * Everything that happens while a {@link Screen} is open: rendering the
 * friend above the screen, rescue clicks, and letting the player drag a
 * displaced HUD bar back home (only possible with a screen open — during
 * normal play the mouse is grabbed by the game, so bars return on their
 * own cooldown instead).
 *
 * <p>Input rule: clicks pass through the friend except when they land
 * directly on it or its carried item.
 */
public final class ScreenHooks {

	/** Bar currently being dragged home by the player, or null. */
	private static OffsetElement playerDragging;

	private ScreenHooks() {
	}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			ScreenEvents.afterRender(screen).register(ScreenHooks::afterRender);
			ScreenMouseEvents.allowMouseClick(screen).register(ScreenHooks::onMouseClick);
			ScreenMouseEvents.allowMouseDrag(screen).register(ScreenHooks::onMouseDrag);
			ScreenMouseEvents.allowMouseRelease(screen).register(ScreenHooks::onMouseRelease);
			ScreenEvents.remove(screen).register(ScreenHooks::onScreenClosed);
		});
	}

	private static void afterRender(Screen screen, net.minecraft.client.gui.GuiGraphics graphics,
			int mouseX, int mouseY, float partialTick) {
		if (Minecraft.getInstance().level == null || !FriendManager.isActive()) {
			return;
		}
		if (screen instanceof FriendCustomizeScreen) {
			return; // the panel has its own preview; don't walk over it
		}
		HudOffsets.update(Clock.millis());
		graphics.nextStratum(); // above the screen's own content
		FriendRenderer.render(graphics, partialTick);
	}

	private static boolean onMouseClick(Screen screen, MouseButtonEvent event) {
		if (Minecraft.getInstance().level == null || !FriendManager.isActive()) {
			return true;
		}
		double x = event.x();
		double y = event.y();

		// Rescue: click the thieving friend or its carried item mid-steal.
		if (ItemTheftController.isStealing()) {
			for (Friend friend : FriendManager.all()) {
				if (friend.behavior().isPrank()
						&& (friend.isHit(x, y) || FriendRenderer.isCarriedItemHit(friend, x, y))) {
					rescue(friend);
					return false;
				}
			}
		}

		// Poke a friend → it flees. Everything else passes through.
		Friend poked = FriendManager.friendAt(x, y);
		if (poked != null) {
			poked.setBehavior(new FleeBehavior());
			FriendManager.backOffPranks(5);
			return false;
		}

		// Grab a displaced bar to drag it back.
		OffsetElement bar = displacedBarAt(x, y);
		if (bar != null) {
			playerDragging = bar;
			HudOffsets.drag(bar, HudOffsets.Holder.PLAYER,
					(float) x - ScreenGeom.barCenter(bar).x,
					(float) y - ScreenGeom.barCenter(bar).y);
			return false;
		}
		return true;
	}

	private static boolean onMouseDrag(Screen screen, MouseButtonEvent event, double deltaX, double deltaY) {
		if (playerDragging == null) {
			return true;
		}
		Vector2f center = ScreenGeom.barCenter(playerDragging);
		HudOffsets.drag(playerDragging, HudOffsets.Holder.PLAYER,
				(float) event.x() - center.x, (float) event.y() - center.y);
		return false;
	}

	private static boolean onMouseRelease(Screen screen, MouseButtonEvent event) {
		if (playerDragging == null) {
			return true;
		}
		Vector2f target = HudOffsets.target(playerDragging);
		if (target.length() < 12.0f) {
			// Close enough: snap home and clear the cooldown.
			HudOffsets.drag(playerDragging, HudOffsets.Holder.PLAYER, 0, 0);
			HudOffsets.release(playerDragging, Clock.millis(), 0);
		} else {
			HudOffsets.release(playerDragging, Clock.millis(),
					ConfigIO.get().hudReturnSeconds);
		}
		playerDragging = null;
		return false;
	}

	private static void onScreenClosed(Screen screen) {
		playerDragging = null;
		if (ItemTheftController.isStealing()) {
			ItemTheftController.abort();
			for (Friend friend : FriendManager.all()) {
				friend.carried = net.minecraft.world.item.ItemStack.EMPTY;
			}
		}
	}

	private static void rescue(Friend friend) {
		ItemTheftController.abort();
		friend.carried = net.minecraft.world.item.ItemStack.EMPTY;
		friend.setBehavior(new FleeBehavior());
		FriendManager.backOffPranks(20);
	}

	private static OffsetElement displacedBarAt(double x, double y) {
		for (OffsetElement element : OffsetElement.values()) {
			HudOffsets.Offset offset = HudOffsets.get(element);
			if (offset.isZero() || HudOffsets.holder(element) == HudOffsets.Holder.FRIEND) {
				continue;
			}
			Vector2f center = ScreenGeom.barCenter(element).add(HudOffsets.rendered(element));
			Vector2f half = ScreenGeom.barHalfSize(element);
			if (x >= center.x - half.x && x <= center.x + half.x
					&& y >= center.y - half.y && y <= center.y + half.y) {
				return element;
			}
		}
		return null;
	}
}
