package dev.screenfriend.mixin;

import dev.screenfriend.compat.ScreenFriendRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Carries the {@link ScreenFriendRenderState} "this belongs to a puppet" flag on
 * the base render state, so it survives the trip through the deferred GUI entity
 * pipeline (created now, rendered later with no entity in hand).
 */
@Mixin(EntityRenderState.class)
public class EntityRenderStateMixin implements ScreenFriendRenderState {

	@Unique
	private boolean screenFriend$isPuppet;

	@Unique
	private float screenFriend$sitBlend;

	@Override
	public void screenFriend$setScreenFriendPuppet(boolean value) {
		this.screenFriend$isPuppet = value;
	}

	@Override
	public boolean screenFriend$isScreenFriendPuppet() {
		return this.screenFriend$isPuppet;
	}

	@Override
	public void screenFriend$setSitBlend(float value) {
		this.screenFriend$sitBlend = value;
	}

	@Override
	public float screenFriend$sitBlend() {
		return this.screenFriend$sitBlend;
	}
}
