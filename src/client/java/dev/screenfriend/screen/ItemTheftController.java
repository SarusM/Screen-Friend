package dev.screenfriend.screen;

import dev.screenfriend.ScreenFriendClient;
import dev.screenfriend.config.FriendConfig;
import dev.screenfriend.config.ConfigIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Bookkeeping for an in-progress item theft.
 *
 * <p>The crucial design point: the stack NEVER leaves its slot until the very
 * end. "Carrying" is purely visual (the slot's rendering is suppressed via a
 * mixin and a copy floats next to the friend). Only when the friend reaches
 * the screen edge do we fire one real, vanilla container click —
 * {@code ClickType.THROW} with button 1, exactly what Ctrl+Q sends — so this
 * works on vanilla servers with the mod installed client-side only. A rescue
 * therefore needs no undo: we just stop hiding the slot.
 */
public final class ItemTheftController {

	private static AbstractContainerScreen<?> screen;
	private static Slot slot;
	private static ItemStack snapshot = ItemStack.EMPTY;

	private ItemTheftController() {
	}

	// ---- candidate selection --------------------------------------------

	public static boolean hasStealableSlot(AbstractContainerScreen<?> containerScreen) {
		return !candidates(containerScreen).isEmpty();
	}

	public static Slot pickSlot(AbstractContainerScreen<?> containerScreen, Random random) {
		List<Slot> candidates = candidates(containerScreen);
		return candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
	}

	private static List<Slot> candidates(AbstractContainerScreen<?> containerScreen) {
		Minecraft minecraft = Minecraft.getInstance();
		List<Slot> result = new ArrayList<>();
		if (minecraft.player == null) {
			return result;
		}
		FriendConfig config = ConfigIO.get();
		for (Slot candidate : containerScreen.getMenu().slots) {
			if (!(candidate.container instanceof Inventory)) {
				continue; // only steal from the player's own inventory
			}
			if (!candidate.hasItem() || !candidate.mayPickup(minecraft.player)) {
				continue;
			}
			ItemStack stack = candidate.getItem();
			if (config.protectedSlots.contains(candidate.getContainerSlot())) {
				continue;
			}
			if (config.protectNamedItems && stack.has(DataComponents.CUSTOM_NAME)) {
				continue;
			}
			String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			if (config.itemBlacklist.contains(itemId)) {
				continue;
			}
			result.add(candidate);
		}
		return result;
	}

	// ---- theft lifecycle --------------------------------------------------

	/** Start hiding the slot; the friend now appears to carry the stack. */
	public static void grab(AbstractContainerScreen<?> containerScreen, Slot grabbed) {
		screen = containerScreen;
		slot = grabbed;
		snapshot = grabbed.getItem().copy();
	}

	/**
	 * The theft is still legitimate: same screen is open and the slot still
	 * holds exactly what was grabbed. If the stack changed under us (server
	 * sync, another click), the carry visual is stale — caller must abort.
	 */
	public static boolean stillValid() {
		if (screen == null || slot == null) {
			return false;
		}
		if (Minecraft.getInstance().screen != screen) {
			return false;
		}
		ItemStack current = slot.getItem();
		return !current.isEmpty()
				&& ItemStack.isSameItemSameComponents(current, snapshot)
				&& current.getCount() == snapshot.getCount();
	}

	/**
	 * The one real, server-visible action in this mod: throw the whole stack
	 * out of the inventory through the vanilla container-click path.
	 */
	public static void throwOut() {
		Minecraft minecraft = Minecraft.getInstance();
		if (screen != null && slot != null && minecraft.gameMode != null && minecraft.player != null) {
			ScreenFriendClient.LOGGER.debug("Friend throws away {}", snapshot);
			minecraft.gameMode.handleInventoryMouseClick(
					screen.getMenu().containerId, slot.index, 1, ClickType.THROW, minecraft.player);
		}
		clear();
	}

	/** Rescue/abort: stop hiding the slot. Nothing real ever moved. */
	public static void abort() {
		clear();
	}

	private static void clear() {
		screen = null;
		slot = null;
		snapshot = ItemStack.EMPTY;
	}

	// ---- queries -----------------------------------------------------------

	/** Used by the container-screen mixin to suppress the stolen stack's rendering. */
	public static boolean isHiddenSlot(Slot rendered) {
		return slot != null && rendered == slot && Minecraft.getInstance().screen == screen;
	}

	/**
	 * Used by the Gui mixin: when the stolen slot is a hotbar slot, the HUD
	 * hotbar (still visible under the container screen) must hide it too.
	 * Identity comparison — the HUD renders the exact stack instance the
	 * menu slot wraps.
	 */
	public static boolean isHiddenStack(ItemStack rendered) {
		return slot != null && Minecraft.getInstance().screen == screen && slot.getItem() == rendered;
	}

	public static ItemStack snapshot() {
		return snapshot;
	}

	public static Slot slot() {
		return slot;
	}

	public static boolean isStealing() {
		return slot != null;
	}
}
