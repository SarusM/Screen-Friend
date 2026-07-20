package dev.screenfriend.mixin;

import dev.screenfriend.compat.PuppetTickGuard;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a puppet's ambient particles out of the world.
 *
 * <p>A friend lives on the HUD, but its puppet is a real entity ticked at the
 * player's position (see {@code MobPuppet}), and mobs spill effects into the
 * level from their tick — blaze smoke, glow-squid sparkles, enderman portal
 * motes. Those would burst inside the player. Every
 * {@code addParticle}/{@code addAlwaysVisibleParticle} overload funnels into the
 * private {@code doAddParticle}, so cancelling there while
 * {@link PuppetTickGuard} is up drops them all at one point, and only for the
 * puppet's own tick — the world's real mobs are untouched.
 */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {

	@Inject(method = "doAddParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V",
			at = @At("HEAD"), cancellable = true)
	private void screenFriend$dropPuppetParticles(ParticleOptions particleOptions, boolean limiter,
			boolean alwaysVisible, double x, double y, double z, double dx, double dy, double dz,
			CallbackInfo ci) {
		if (PuppetTickGuard.active()) {
			ci.cancel();
		}
	}
}
