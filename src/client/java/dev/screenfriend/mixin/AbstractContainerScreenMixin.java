package dev.screenfriend.mixin;

import dev.screenfriend.screen.ItemTheftController;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the friend "carries" a stack, the real stack is still sitting in its
 * slot (see {@link ItemTheftController}); this suppresses only that one
 * slot's item rendering so the theft looks real. No-op unless a theft is in
 * progress.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {

	@Inject(method = "renderSlot", at = @At("HEAD"), cancellable = true)
	private void screenFriend$hideStolenStack(GuiGraphics graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
		if (ItemTheftController.isHiddenSlot(slot)) {
			ci.cancel();
		}
	}
}
