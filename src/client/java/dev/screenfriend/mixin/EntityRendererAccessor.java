package dev.screenfriend.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes the renderer's culling box — vanilla's own notion of an entity's
 * VISUAL extents (overridden by renderers of mobs that draw far outside
 * their collision box, e.g. the ender dragon). The friend renderer uses it
 * to size its picture-in-picture region so models are never scissored.
 */
@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {

	@Invoker("getBoundingBoxForCulling")
	AABB screenFriend$getBoundingBoxForCulling(Entity entity);
}
