package dev.screenfriend.mixin;

import dev.screenfriend.compat.ScreenFriendRenderState;
import dev.screenfriend.render.SeatedPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Folds a seated biped friend's legs, after the model has finished posing
 * itself and immediately before it is drawn.
 *
 * <p>This has to be the last word, which is why it is here rather than in
 * {@code HumanoidModel}: a model's {@code setupAnim} calls {@code super} first
 * and then edits, so anything injected into the humanoid base runs before the
 * subclass. {@code EndermanModel} in particular <b>clamps</b> leg pitch to
 * ±0.4 rad right after that super call, for its stiff-limbed walk — so a fold
 * applied any earlier was quietly cut to a quarter of its angle, and the
 * enderman dropped onto its seat with its legs still straight. Which is the
 * displacement-with-no-animation this whole thing exists to avoid.
 *
 * <p>Only fires for a friend that is actually sitting: the blend is carried on
 * the render state and is zero for every entity in the world.
 */
@Mixin(ModelFeatureRenderer.class)
public class ModelFeatureRendererMixin {

	@Inject(method = "renderModel",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
					shift = At.Shift.AFTER))
	private void screenFriend$foldSeatedLegs(SubmitNodeStorage.ModelSubmit<?> modelSubmit,
			net.minecraft.client.renderer.rendertype.RenderType renderType,
			com.mojang.blaze3d.vertex.VertexConsumer vertexConsumer,
			net.minecraft.client.renderer.OutlineBufferSource outlineBufferSource,
			net.minecraft.client.renderer.MultiBufferSource.BufferSource bufferSource,
			CallbackInfo info) {
		if (!(modelSubmit.state() instanceof EntityRenderState state)) {
			return;
		}
		float blend = ((ScreenFriendRenderState) state).screenFriend$sitBlend();
		if (blend <= 0.0f) {
			return;
		}
		if (!(modelSubmit.model() instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		SeatedPose.fold(humanoid, blend);
	}
}
