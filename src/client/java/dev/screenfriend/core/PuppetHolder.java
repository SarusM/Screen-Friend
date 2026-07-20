package dev.screenfriend.core;

import dev.screenfriend.ScreenFriendClient;
import dev.screenfriend.config.MobSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;

import java.util.Optional;

/**
 * Owns one friend's {@link MobPuppet}, resolved from that friend's
 * {@link MobSpec} (falling back to the allay for invalid or non-living ids).
 * Each friend in the scene has its own holder; see {@link MobPuppet} for the
 * shared animation pipeline (the customization panel preview uses it too).
 */
public final class PuppetHolder {

	/** How the friend moves across the screen, derived from the mob type. */
	public enum Gait {
		WALK, HOP
	}

	private final Friend friend;
	private MobPuppet puppet;
	private String puppetForKey;
	private boolean warnedInvalid;

	PuppetHolder(Friend friend) {
		this.friend = friend;
	}

	public LivingEntity get() {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			invalidate();
			return null;
		}

		MobSpec spec = friend.spec;
		// The variant is part of the key so a variant change alone
		// rebuilds the puppet.
		String wantedKey = spec.puppetKey();
		if (puppet == null || !wantedKey.equals(puppetForKey) || puppet.entity().level() != level) {
			puppet = create(spec.mobModel, level);
			if (puppet != null) {
				puppet.applyVariant(spec.variant);
				puppet.applyProfession(spec.profession);
				puppet.applyPackVariant(spec.customName, spec.variantSeed);
			}
			puppetForKey = wantedKey;
		}
		return puppet == null ? null : puppet.entity();
	}

	public void invalidate() {
		puppet = null;
		puppetForKey = null;
		warnedInvalid = false;
	}

	public Gait gait() {
		LivingEntity entity = puppet == null ? null : puppet.entity();
		return entity instanceof Rabbit || entity instanceof Slime || entity instanceof Frog
				? Gait.HOP : Gait.WALK;
	}

	/** Particle tint for trails/landing dust, by mob type. */
	public int particleColor() {
		LivingEntity entity = puppet == null ? null : puppet.entity();
		if (entity instanceof SnowGolem) return 0xFFF4FBFF;
		if (entity instanceof MagmaCube) return 0xFFFF8C3A;
		if (entity instanceof Slime) return 0xFF6FC94F;
		if (entity instanceof Rabbit || entity instanceof Frog) return 0xFFCBB287;
		return 0xFF9A9A9A;
	}

	public boolean leavesWalkTrail() {
		return puppet != null && puppet.entity() instanceof SnowGolem;
	}

	private MobPuppet create(String id, ClientLevel level) {
		Optional<EntityType<?>> type = EntityType.byString(id);
		if (type.isPresent()) {
			MobPuppet created = MobPuppet.create(type.get(), level);
			if (created != null) {
				return created;
			}
		}
		if (!warnedInvalid) {
			ScreenFriendClient.LOGGER.warn(
					"mobModel '{}' is not a living entity type, falling back to minecraft:allay", id);
			warnedInvalid = true;
		}
		return MobPuppet.create(EntityType.ALLAY, level);
	}

	/** Run the shared puppet pipeline, then apply the friend's screen motion. */
	public void tickAnimation() {
		if (puppet == null) {
			return;
		}
		// Screen velocity → world-equivalent blocks/tick, normalized to the
		// mob's on-screen pixels-per-block, so a sniffer takes long slow
		// strides and a chicken scurries. The walk-cycle FEEL (swing
		// multiplier, clamp, per-mob overrides) stays vanilla's: the puppet
		// tick walks this distance through the entity's own animation path.
		LivingEntity entity = puppet.entity();
		float pixelsPerBlock = friend.spec.scale
				/ Math.max(0.1f, Math.max(entity.getBbHeight(), entity.getBbWidth() * 0.6f));
		float worldSpeed = friend.velocity.length() / pixelsPerBlock;
		// Small mobs render at MANY pixels-per-block, which maps the same
		// screen speed to a near-zero world pace — geometrically slide-free
		// but lifeless (a 0.7-block chicken barely lifts its feet). Grant at
		// least one block of stride per 16 screen pixels so little mobs
		// scurry the way they do in vanilla.
		worldSpeed = Math.max(worldSpeed, friend.velocity.length() / 16.0f);
		puppet.tick(worldSpeed);
		puppet.setFacing(180.0f + friend.yaw);
	}

	public void onHopLaunch() {
		if (puppet != null) {
			puppet.startJumpAnimation();
		}
	}

	public void onHopLand() {
		if (puppet != null) {
			puppet.landAnimation();
		}
	}

	// ---- sitting / roosting ---------------------------------------------

	/** Ensures the puppet exists first: behaviors query this before any render. */
	public boolean canSit() {
		return get() != null && puppet.canSit();
	}

	public boolean canHang() {
		return get() != null && puppet.canHang();
	}

	public void setSitting(boolean sitting) {
		if (puppet != null) {
			puppet.setSitting(sitting);
		}
	}

	public boolean isSitting() {
		return puppet != null && puppet.isSitting();
	}

	/** True when a resource pack, not vanilla, supplies this mob's model. */
	public boolean usesPackModel() {
		return puppet != null && puppet.usesPackModel();
	}

	public void setHanging(boolean hanging) {
		if (puppet != null) {
			puppet.setHanging(hanging);
		}
	}

	public boolean isHanging() {
		return puppet != null && puppet.isHanging();
	}
}
