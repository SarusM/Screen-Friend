package dev.screenfriend.config;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain data object serialized to/from {@code config/screen_friend.json}.
 * Keep every field a simple type so Gson round-trips it without adapters.
 */
public class FriendConfig {

	public enum Aggressiveness {
		/** Never interferes, just walks around. */
		PEACEFUL(0.0),
		/** Default. */
		ANNOYING(1.0),
		/** Frequent pranks. */
		MENACE(2.75);

		/** Multiplier applied to prank frequency (0 = never). */
		public final double frequencyMultiplier;

		Aggressiveness(double frequencyMultiplier) {
			this.frequencyMultiplier = frequencyMultiplier;
		}
	}

	/** Master toggle; the keybind flips this at runtime (not persisted unless changed in config UI). */
	public boolean enabled = true;

	/**
	 * Most mobs allowed in one scene. The customization panel pages its scene-
	 * slot tabs when they no longer fit in one row, so the ceiling is high;
	 * note each mob is a real ticked puppet, so very large scenes cost frames.
	 */
	public static final int MAX_MOBS = 1000;

	/**
	 * The scene: every mob currently living on the screen, each with its own
	 * model, texture variant and size. Never empty after {@link #sanitize()}.
	 */
	public List<MobSpec> mobs = new ArrayList<>();

	/** Saved scenes by name, loadable from the customization panel. */
	public Map<String, List<MobSpec>> presets = new LinkedHashMap<>();

	// Legacy single-mob fields, kept so configs from before scenes existed
	// migrate cleanly (sanitize() folds them into mobs[0]). Not shown in UI.
	public String mobModel = "minecraft:allay";
	public String catVariant = "minecraft:tabby";
	public float scale = 28.0f;

	public Aggressiveness aggressiveness = Aggressiveness.ANNOYING;

	/** Min/max seconds between pranks (before the aggressiveness multiplier). */
	public int mischiefMinSeconds = 20;
	public int mischiefMaxSeconds = 90;

	/** Percent chance, per behavior pick, that a mob that can sit sits down. */
	public int sitChancePercent = 22;
	/** Percent chance, per behavior pick, that a bat roosts at the top edge. */
	public int roostChancePercent = 15;

	// Per-ability permissions
	public boolean canMoveHudBars = true;
	public boolean canStealItems = true;
	public boolean canDragHotbar = true;

	/** Seconds a displaced HUD bar stays put before sliding home. */
	public int hudReturnSeconds = 15;
	/** Seconds the hotbar stays displaced before drifting back to center. */
	public int hotbarReturnSeconds = 10;

	/** Raw slot indices (in the player inventory) the friend must never steal from. */
	public List<Integer> protectedSlots = new ArrayList<>();

	/** Item ids the friend must never steal (e.g. "minecraft:elytra"). */
	public List<String> itemBlacklist = new ArrayList<>();

	/** Never steal items that have a custom name (anvil-renamed). */
	public boolean protectNamedItems = true;

	/** Little screen-space dust/snow/slime specks on hops and walk trails. */
	public boolean showParticles = true;

	/** Clamp everything user-editable into sane ranges after loading from disk. */
	public void sanitize() {
		if (mobModel == null || mobModel.isBlank()) mobModel = "minecraft:allay";
		if (catVariant == null || catVariant.isBlank()) catVariant = "minecraft:tabby";
		if (aggressiveness == null) aggressiveness = Aggressiveness.ANNOYING;
		scale = Math.clamp(scale, 8.0f, 120.0f);
		if (mobs == null) mobs = new ArrayList<>();
		mobs.removeIf(spec -> spec == null);
		if (mobs.isEmpty()) {
			// Migrate a pre-scene config (or fill a fresh one) from the legacy fields.
			mobs.add(new MobSpec(mobModel, catVariant, scale));
		}
		while (mobs.size() > MAX_MOBS) {
			mobs.remove(mobs.size() - 1);
		}
		mobs.forEach(MobSpec::sanitize);
		if (presets == null) presets = new LinkedHashMap<>();
		Iterator<Map.Entry<String, List<MobSpec>>> it = presets.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, List<MobSpec>> entry = it.next();
			if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
				it.remove();
				continue;
			}
			entry.getValue().removeIf(spec -> spec == null);
			if (entry.getValue().isEmpty() || entry.getValue().size() > MAX_MOBS) {
				it.remove();
				continue;
			}
			entry.getValue().forEach(MobSpec::sanitize);
		}
		mischiefMinSeconds = Math.clamp(mischiefMinSeconds, 1, 3600);
		mischiefMaxSeconds = Math.clamp(mischiefMaxSeconds, mischiefMinSeconds, 3600);
		sitChancePercent = Math.clamp(sitChancePercent, 0, 100);
		roostChancePercent = Math.clamp(roostChancePercent, 0, 100);
		hudReturnSeconds = Math.clamp(hudReturnSeconds, 1, 3600);
		hotbarReturnSeconds = Math.clamp(hotbarReturnSeconds, 1, 3600);
		if (protectedSlots == null) protectedSlots = new ArrayList<>();
		if (itemBlacklist == null) itemBlacklist = new ArrayList<>();
	}
}
