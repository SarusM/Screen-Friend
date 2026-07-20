package dev.screenfriend.mixin;

import dev.screenfriend.compat.PuppetTickGuard;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps a puppet quiet.
 *
 * <p>Friends are decorations on the HUD, but their puppets are real entities
 * ticked at the player's position, and a mob's tick is where it makes noise —
 * a phantom's swoop, an enderman's stare. {@code setSilent(true)} only covers
 * {@code Entity.playSound}; plenty of mobs go straight to the level, which then
 * hands the sound to the manager. Every one of those paths ends up in
 * {@link SoundManager#play}, so refusing there while {@link PuppetTickGuard} is
 * up silences them all at one point — and only for the puppet's own tick, so
 * the world keeps its sounds.
 *
 * <p>Reported as {@code NOT_STARTED}, which is what the engine itself returns
 * for a sound it declines to play.
 */
@Mixin(SoundManager.class)
public class SoundManagerMixin {

	@Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
			at = @At("HEAD"), cancellable = true)
	private void screenFriend$silencePuppet(SoundInstance soundInstance,
			CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if (PuppetTickGuard.active()) {
			cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
		}
	}
}
