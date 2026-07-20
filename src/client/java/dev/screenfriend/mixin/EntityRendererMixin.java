package dev.screenfriend.mixin;

import dev.screenfriend.compat.PuppetRenderGuard;
import dev.screenfriend.compat.ScreenFriendRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tags a render state as a puppet's while {@link PuppetRenderGuard} is active.
 *
 * <p>This exists for the one path where the mod can't tag the state itself: the
 * customization-panel preview hands the puppet to vanilla {@code InventoryScreen},
 * which builds and submits the state internally. The guard scopes the tagging to
 * exactly our own preview render, so nothing else (a real inventory doll, a mob
 * in the world) is ever touched.
 */
@Mixin(EntityRenderer.class)
public class EntityRendererMixin {

	@Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
			at = @At("RETURN"))
	private void screenFriend$tagPuppetState(Entity entity, float partialTick,
			CallbackInfoReturnable<EntityRenderState> cir) {
		if (PuppetRenderGuard.active()) {
			ScreenFriendRenderState.markPuppet(cir.getReturnValue());
		}
	}
}
