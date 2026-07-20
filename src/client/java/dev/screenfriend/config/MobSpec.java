package dev.screenfriend.config;

/**
 * One mob in the on-screen scene: which model it uses and how it looks.
 * Plain data so Gson round-trips it without adapters; scenes are
 * {@code List<MobSpec>} and presets are named scenes.
 */
public class MobSpec {

	public String mobModel = "minecraft:allay";

	/**
	 * Vanilla variant id for mobs that have one (temperate/cold/warm chicken,
	 * jellie cat, rusty pig …). Blank means "whatever the mob spawned with".
	 * See {@code MobVariants}; ids that don't belong to the current mob are
	 * simply ignored, so switching models never breaks the spec.
	 */
	public String variant = "";

	/**
	 * Pre-generalization field: the variant selector used to be cat-only.
	 * {@link #sanitize()} folds it into {@link #variant} and clears it, so old
	 * configs (and presets) keep their cat.
	 */
	public String catVariant;

	/**
	 * Custom name given to the puppet. Resource packs pick model/texture
	 * variants with OptiFine {@code name.N=…} rules — that is how AL's Enderman
	 * offers its Whisperer, Slenderman and friends — so naming the puppet is
	 * how those variants are chosen. Never drawn as a nameplate on the HUD.
	 */
	public String customName = "";

	/**
	 * Which roll of a pack's random variant to keep. Packs that pick by
	 * {@code weights.N}/random key off the entity's identity, so this is
	 * folded into the puppet's UUID: same seed, same variant, every session.
	 * 0 leaves the puppet's own identity alone.
	 */
	public int variantSeed;

	/**
	 * Villager profession id (farmer, librarian, …). A second axis alongside
	 * {@link #variant}, which for a villager is its biome type. Blank leaves the
	 * trade the mob spawned with; ignored by every other mob.
	 */
	public String profession = "";

	public float scale = 28.0f;

	public MobSpec() {
	}

	public MobSpec(String mobModel, String variant, float scale) {
		this.mobModel = mobModel;
		this.variant = variant;
		this.scale = scale;
	}

	public MobSpec copy() {
		MobSpec copy = new MobSpec(mobModel, variant, scale);
		copy.catVariant = catVariant;
		copy.customName = customName;
		copy.variantSeed = variantSeed;
		copy.profession = profession;
		return copy;
	}

	public void sanitize() {
		if (mobModel == null || mobModel.isBlank()) mobModel = "minecraft:allay";
		if (variant == null) variant = "";
		if (catVariant != null && !catVariant.isBlank()) {
			// Migrate a config written before variants covered every mob.
			if (variant.isBlank()) {
				variant = catVariant;
			}
			catVariant = null;
		}
		if (customName == null) customName = "";
		if (profession == null) profession = "";
		variantSeed = Math.clamp(variantSeed, 0, MAX_VARIANT_SEED);
		scale = Math.clamp(scale, 8.0f, 120.0f);
	}

	/**
	 * Highest identity seed accepted. Must not sit below the range
	 * {@code PackVariants} probes when hunting for skins, or a discovered pick
	 * would be clamped away on load.
	 */
	public static final int MAX_VARIANT_SEED = 256;

	/** Puppet cache key: any change here needs a fresh dummy entity. */
	public String puppetKey() {
		return mobModel + "|" + variant + "|" + customName + "|" + variantSeed + "|" + profession;
	}
}
