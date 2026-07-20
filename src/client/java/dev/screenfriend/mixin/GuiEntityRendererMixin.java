package dev.screenfriend.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.screenfriend.compat.EmfCompat;
import dev.screenfriend.compat.ScreenFriendRenderState;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.gui.render.state.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps Screen Friend's puppets walking when <a
 * href="https://modrinth.com/mod/entity-model-features">[EMF] Entity Model
 * Features</a> is installed (e.g. driving a Fresh Animations pack).
 *
 * <p>EMF forces the walk-cycle inputs {@code limb_swing} / {@code limb_speed} to
 * zero for GUI-drawn entities, re-asserting that at every stage of the deferred
 * render — right down to the flush inside {@code renderAllFeatures()}, where the
 * legs are actually drawn. Rather than chase each re-assert, we clear EMF's
 * "in a GUI" flag for the whole of this one puppet's picture-in-picture render
 * (HEAD → TAIL brackets the flush), so every re-assert instead reads the real
 * walk values from the render state. Scoped to our tagged states only, and
 * restored immediately, so other GUI entities are untouched. See {@link EmfCompat}.
 *
 * <p>Order-independent by design: it toggles a persistent flag that EMF reads
 * late (at flush), not a value EMF could overwrite — so no mixin-priority games.
 * A no-op when EMF is absent.
 */
@Mixin(GuiEntityRenderer.class)
public class GuiEntityRendererMixin {

	@Inject(method = "renderToTexture(Lnet/minecraft/client/gui/render/state/pip/GuiEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
			at = @At("HEAD"))
	private void screenFriend$beginPuppetWalk(GuiEntityRenderState guiEntityRenderState,
			PoseStack poseStack, CallbackInfo ci) {
		if (screenFriend$isPuppet(guiEntityRenderState.renderState())) {
			EmfCompat.beginPuppetRender();
		}
	}

	@Inject(method = "renderToTexture(Lnet/minecraft/client/gui/render/state/pip/GuiEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
			at = @At("TAIL"))
	private void screenFriend$endPuppetWalk(GuiEntityRenderState guiEntityRenderState,
			PoseStack poseStack, CallbackInfo ci) {
		if (screenFriend$isPuppet(guiEntityRenderState.renderState())) {
			EmfCompat.endPuppetRender();
		}
	}

	private static boolean screenFriend$isPuppet(EntityRenderState state) {
		return ((ScreenFriendRenderState) state).screenFriend$isScreenFriendPuppet();
	}
}
