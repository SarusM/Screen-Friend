package dev.screenfriend.mixin;

import dev.screenfriend.screen.ItemTheftController;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The HUD hotbar stays visible underneath container screens. If the friend
 * is "carrying" a stack that lives in a hotbar slot, hide it on the HUD
 * hotbar as well — identity check against the exact stack instance, so this
 * can never hide the wrong item. No-op unless a theft is in progress.
 */
@Mixin(Gui.class)
public abstract class GuiHotbarSlotMixin {

	@Inject(method = "renderSlot", at = @At("HEAD"), cancellable = true)
	private void screenFriend$hideStolenHotbarStack(GuiGraphics graphics, int x, int y,
			DeltaTracker deltaTracker, Player player, ItemStack stack, int seed, CallbackInfo ci) {
		if (ItemTheftController.isHiddenStack(stack)) {
			ci.cancel();
		}
	}
}
