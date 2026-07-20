package dev.screenfriend.core;

import dev.screenfriend.compat.EtfCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * The variants a resource pack actually offers for a mob, as a real ordered
 * list rather than a blind counter.
 *
 * <p>Packs following the OptiFine convention pick a model or texture with rules
 * over the entity, and there is no API that hands over "the variants". They are
 * discovered here from the two things that <i>can</i> be read:
 *
 * <ul>
 * <li><b>Named variants</b> — the pack's own {@code .properties} files are
 * ordinary resources, and {@code name.N=Whisperer} spells the name out. AL's
 * Enderman declares ten of its thirteen models this way. Selecting one just
 * names the puppet, which is exactly what the rule matches on.</li>
 * <li><b>Skins</b> — asking {@link EtfCompat} what texture a given identity
 * resolves to, for a run of identities, and keeping the distinct answers. That
 * yields the true count <i>and</i> a seed that reproduces each one, so cycling
 * steps through real skins in a stable order instead of re-rolling a hash.</li>
 * </ul>
 *
 * <p>Discovery is comparatively expensive (a resource read plus a probe run), so
 * callers should cache per mob — see the customization panel.
 */
public final class PackVariants {

	/** Identities probed when hunting for distinct skins. */
	private static final int PROBE_LIMIT = 256;
	/** Safety net so a pathological pack can't fill the cycler. */
	private static final int MAX_VARIANTS = 64;

	/** Properties files a pack may declare a mob's variants in. */
	private static final String[] RULE_FILES = {
			"optifine/cem/%s.properties",          // EMF model variants
			"optifine/random/entity/%s.properties", // ETF texture variants
			"etf/random/entity/%s.properties",
	};

	/**
	 * A rules file paired with the property keys that name its variants, and
	 * what to call them. A pack may vary the model, the texture, or both, and
	 * the two are counted separately because they are separate choices.
	 *
	 * @param file  resource path template, taking the mob's name
	 * @param label prefix for the button, e.g. "Model 2"
	 * @param keys  property prefixes the chooser reads
	 */
	private record RuleSet(String file, String label, String[] keys) {
	}

	private static final RuleSet[] RULE_SETS = {
			new RuleSet("optifine/cem/%s.properties", "Model", new String[]{"models"}),
			new RuleSet("optifine/random/entity/%s.properties", "Skin",
					new String[]{"skins", "textures"}),
			new RuleSet("etf/random/entity/%s.properties", "Skin",
					new String[]{"skins", "textures"}),
	};

	/** OptiFine name matchers we can't turn back into a literal name. */
	private static final String[] NAME_PATTERNS = {"regex:", "iregex:", "pattern:", "ipattern:"};

	/**
	 * One selectable variant.
	 *
	 * @param label what the button shows
	 * @param name  custom name to give the puppet, or blank when this is a skin
	 * @param seed  identity seed that reproduces this skin, or 0 when named
	 */
	public record Variant(String label, String name, int seed) {
	}

	private PackVariants() {
	}

	/** Everything the loaded packs offer for this mob, named entries first. */
	public static List<Variant> discover(LivingEntity entity) {
		if (entity == null || Minecraft.getInstance().level == null) {
			return List.of();
		}
		List<Variant> named = namedVariants(entity);
		List<Variant> skins = skinVariants(entity, named.size());
		// Discovery leans on another mod's API and on however a pack chose to
		// lay its rules out, so say what was found: when the control doesn't
		// appear, this line is what tells us which half came up empty. Debug
		// level — enable it in the log config to diagnose; a player's log
		// stays free of the mod's chatter.
		dev.screenfriend.ScreenFriendClient.LOGGER.debug(
				"pack variants for {}: {} named, {} from rules {} (ETF {}, base texture {})",
				EntityType.getKey(entity.getType()), named.size(), skins.size(),
				skins.stream().map(Variant::label).toList(),
				EtfCompat.isAvailable() ? "present" : "absent", vanillaTextureOf(entity));
		List<Variant> variants = new ArrayList<>(named);
		variants.addAll(skins);
		return variants.size() > MAX_VARIANTS ? variants.subList(0, MAX_VARIANTS) : variants;
	}

	// ---- named variants, read straight out of the pack ---------------------

	private static List<Variant> namedVariants(LivingEntity entity) {
		String path = EntityType.getKey(entity.getType()).getPath();
		Map<String, Variant> byName = new LinkedHashMap<>(); // dedupe, keep order
		for (String template : RULE_FILES) {
			for (String name : namesIn(String.format(Locale.ROOT, template, path))) {
				byName.putIfAbsent(name, new Variant(name, name, 0));
			}
		}
		return List.copyOf(byName.values());
	}

	/** Every literal {@code name.N=…} entry declared in one properties file. */
	private static List<String> namesIn(String resourcePath) {
		Identifier id = Identifier.tryParse("minecraft:" + resourcePath);
		if (id == null) {
			return List.of();
		}
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(id);
		if (resource.isEmpty()) {
			return List.of();
		}
		Properties properties = new Properties();
		try (InputStream stream = resource.get().open()) {
			properties.load(stream);
		} catch (Exception unreadable) {
			// A malformed or missing rules file just means no named variants.
			return List.of();
		}
		List<String> names = new ArrayList<>();
		for (String key : properties.stringPropertyNames()) {
			if (!key.startsWith("name.")) {
				continue;
			}
			// One rule may list several names: "name.3=Alpha Beta".
			for (String token : properties.getProperty(key, "").trim().split("\\s+")) {
				if (!token.isEmpty() && !isPattern(token)) {
					names.add(token);
				}
			}
		}
		return names;
	}

	private static boolean isPattern(String token) {
		String lower = token.toLowerCase(Locale.ROOT);
		for (String prefix : NAME_PATTERNS) {
			if (lower.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	// ---- skins, probed through ETF ------------------------------------------

	/**
	 * Distinct textures the pack resolves to across a run of identities, each
	 * paired with a seed that reproduces it. The entity's own identity is put
	 * back before returning, so probing leaves no trace.
	 */
	private static List<Variant> skinVariants(LivingEntity entity, int alreadyFound) {
		Identifier vanilla = vanillaTextureOf(entity);
		if (vanilla == null || !EtfCompat.isAvailable()) {
			return List.of();
		}
		String path = EntityType.getKey(entity.getType()).getPath();
		List<Variant> found = new ArrayList<>();
		for (RuleSet rules : RULE_SETS) {
			found.addAll(variantsFrom(entity, vanilla,
					String.format(Locale.ROOT, rules.file(), path), rules.label(), rules.keys()));
			if (found.size() + alreadyFound >= MAX_VARIANTS) {
				break;
			}
		}
		return found;
	}

	/**
	 * Ask the pack's own chooser which variants it offers, then find an identity
	 * that lands on each. The chooser is authoritative — it is what EMF and ETF
	 * themselves consult — so this reports real variants in a stable order,
	 * rather than a count guessed from re-rolling.
	 */
	private static List<Variant> variantsFrom(LivingEntity entity, Identifier vanilla,
			String resourcePath, String label, String[] keys) {
		Identifier properties = Identifier.tryParse("minecraft:" + resourcePath);
		if (properties == null) {
			return List.of();
		}
		Object provider = EtfCompat.variantProvider(vanilla, properties, keys);
		Set<Integer> suffixes = EtfCompat.allSuffixes(provider);
		// One variant is just the mob as it always looked; nothing to choose.
		if (suffixes.size() < 2) {
			return List.of();
		}
		UUID original = entity.getUUID();
		Map<Integer, Integer> seedBySuffix = new LinkedHashMap<>();
		try {
			for (int seed = 1; seed <= PROBE_LIMIT && seedBySuffix.size() < suffixes.size(); seed++) {
				entity.setUUID(MobPuppet.uuidForSeed(seed));
				int suffix = EtfCompat.suffixForEntity(provider, entity);
				if (suffix >= 0 && suffixes.contains(suffix)) {
					seedBySuffix.putIfAbsent(suffix, seed);
				}
			}
		} catch (RuntimeException probeFailed) {
			return List.of();
		} finally {
			entity.setUUID(original);
		}
		// Rules keyed on things we can't set (biome, height) are unreachable by
		// identity alone, so only offer the ones a seed actually reaches.
		List<Integer> reachable = new ArrayList<>(seedBySuffix.keySet());
		Collections.sort(reachable);
		if (reachable.size() < 2) {
			return List.of();
		}
		List<Variant> variants = new ArrayList<>();
		int index = 1;
		for (int suffix : reachable) {
			variants.add(new Variant(label + " " + index++, "", seedBySuffix.get(suffix)));
		}
		return variants;
	}

	// ---- the seat, as the pack understands it -------------------------------

	/** CEM roots a pack may put a mob's model under (EMF reads both). */
	private static final String[] CEM_ROOTS = {"optifine/cem/", "emf/cem/"};

	/** A part-model reference inside a {@code .jem}, resolved beside the jem. */
	private static final java.util.regex.Pattern JPM_REFERENCE =
			java.util.regex.Pattern.compile("\"([^\"/\\\\]+\\.jpm)\"");

	/**
	 * Whether the loaded packs' model for this mob responds to riding at all.
	 *
	 * <p>A pack-supplied model runs the pack's own animation, so a seated friend
	 * only <i>looks</i> seated if that animation reads {@code is_riding}
	 * somewhere — the vanilla leg fold no longer reaches the screen, and the
	 * passenger state {@code MobPuppet.mount()} raises is a question the pack
	 * must answer. FreshAnimations answers it for most mobs but not all: its
	 * enderman animations never mention riding (nor do AL's Enderman Revamped's),
	 * so an enderman "sat" under those packs just stands while the drop slides it
	 * down the screen. Decided per mob by reading the same resources EMF does:
	 * the mob's {@code .jem} (the highest pack's copy wins, like any resource)
	 * and every {@code .jpm} part file it references beside itself — for
	 * FreshAnimations the animations live in those.
	 *
	 * <p>Conservative on exotic layouts: a pack that only supplies models
	 * through {@code models.N=} variant rules (no base jem) reads as "cannot
	 * seat", which withholds a sit rather than showing a broken one.
	 */
	public static boolean packAnimatesRiding(LivingEntity entity) {
		String name = EntityType.getKey(entity.getType()).getPath();
		var resources = Minecraft.getInstance().getResourceManager();
		for (String root : CEM_ROOTS) {
			String jem = readResource(resources, root + name + ".jem");
			if (jem == null) {
				continue;
			}
			if (jem.contains("is_riding")) {
				return true;
			}
			java.util.regex.Matcher parts = JPM_REFERENCE.matcher(jem);
			while (parts.find()) {
				String part = readResource(resources, root + parts.group(1));
				if (part != null && part.contains("is_riding")) {
					return true;
				}
			}
		}
		return false;
	}

	private static String readResource(
			net.minecraft.server.packs.resources.ResourceManager resources, String path) {
		Identifier id = Identifier.tryParse("minecraft:" + path);
		if (id == null) {
			return null;
		}
		Optional<Resource> resource = resources.getResource(id);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream stream = resource.get().open()) {
			return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		} catch (Exception unreadable) {
			return null;
		}
	}

	/**
	 * The mob's unmodified texture. ETF swaps textures below this point, so what
	 * the renderer reports here is the vanilla path the pack's rules key off.
	 */
	private static Identifier vanillaTextureOf(LivingEntity entity) {
		try {
			EntityRenderer<? super LivingEntity, ?> renderer =
					Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
			if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> living)) {
				return null;
			}
			EntityRenderState state = renderer.createRenderState(entity, 1.0f);
			if (!(state instanceof LivingEntityRenderState livingState)) {
				return null;
			}
			@SuppressWarnings("unchecked")
			LivingEntityRenderer<?, LivingEntityRenderState, ?> typed =
					(LivingEntityRenderer<?, LivingEntityRenderState, ?>) living;
			return typed.getTextureLocation(livingState);
		} catch (RuntimeException unsupported) {
			return null;
		}
	}
}
