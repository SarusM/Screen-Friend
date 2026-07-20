package dev.screenfriend.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the container screen's top-left corner for slot → screen coordinates. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

	@Accessor("leftPos")
	int screenFriend$getLeftPos();

	@Accessor("topPos")
	int screenFriend$getTopPos();
}
