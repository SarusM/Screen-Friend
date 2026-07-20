package dev.screenfriend.compat;

import dev.screenfriend.ScreenFriendClient;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;

/**
 * Optional-dependency bridge to <a
 * href="https://modrinth.com/mod/entity-texture-features">[ETF] Entity Texture
 * Features</a>, used to find out which texture a pack would actually give an
 * entity.
 *
 * <p>ETF swaps textures down at the {@code RenderType}/{@code RenderLayer}
 * level, not in {@code getTextureLocation}, so a puppet's chosen skin can't be
 * observed by reading the renderer. Its public API can be asked directly
 * though, which is how {@code PackVariants} discovers the real, ordered set of
 * skins a pack offers instead of guessing at a count.
 *
 * <p>Every method is a safe no-op when ETF is absent or its API has moved.
 */
public final class EtfCompat {

	private static final String API_CLASS = "traben.entity_texture_features.ETFApi";

	/** {@code Identifier getCurrentETFVariantTextureOfEntity(Entity, Identifier)}. */
	private static final Method VARIANT_TEXTURE_OF;
	/** {@code ETFVariantSuffixProvider getVariantSupplierOrNull(Identifier, Identifier, String...)}. */
	private static final Method VARIANT_SUPPLIER_OF;
	/** {@code Set<Integer> ETFVariantSuffixProvider.getAllSuffixes()}. */
	private static final Method ALL_SUFFIXES;
	/** {@code int ETFVariantSuffixProvider.getSuffixForEntity(Entity)}. */
	private static final Method SUFFIX_FOR_ENTITY;

	static {
		Method textureOf = null;
		Method supplierOf = null;
		Method allSuffixes = null;
		Method suffixForEntity = null;
		try {
			Class<?> api = Class.forName(API_CLASS);
			textureOf = api.getMethod(
					"getCurrentETFVariantTextureOfEntity", Entity.class, Identifier.class);
			supplierOf = api.getMethod("getVariantSupplierOrNull",
					Identifier.class, Identifier.class, String[].class);
			Class<?> provider = Class.forName(API_CLASS + "$ETFVariantSuffixProvider");
			allSuffixes = provider.getMethod("getAllSuffixes");
			suffixForEntity = provider.getMethod("getSuffixForEntity", Entity.class);
		} catch (ClassNotFoundException notInstalled) {
			// ETF simply isn't present — the common case, nothing to log.
		} catch (ReflectiveOperationException | RuntimeException moved) {
			ScreenFriendClient.LOGGER.warn(
					"[ETF] is installed but its API is not shaped as expected; "
							+ "pack variants won't be listed", moved);
		}
		VARIANT_TEXTURE_OF = textureOf;
		VARIANT_SUPPLIER_OF = supplierOf;
		ALL_SUFFIXES = allSuffixes;
		SUFFIX_FOR_ENTITY = suffixForEntity;
		if (VARIANT_TEXTURE_OF != null) {
			ScreenFriendClient.LOGGER.debug(
					"[ETF] detected — resource-pack variants will be listed.");
		}
	}

	/**
	 * The variant chooser a pack declares in {@code properties}, or null if it
	 * declares none. This is the same chooser EMF drives its CEM model variants
	 * from, so it answers for models and textures alike — which matters, since a
	 * pack that swaps the model leaves the texture untouched.
	 *
	 * @param keys property prefixes to read, e.g. {@code "models"} or {@code "skins"}
	 */
	public static Object variantProvider(Identifier vanillaTexture, Identifier properties,
			String... keys) {
		if (VARIANT_SUPPLIER_OF == null || vanillaTexture == null || properties == null) {
			return null;
		}
		try {
			// Argument order is (properties, texture) — ETF derives a fallback
			// properties path from the second one by swapping .png for
			// .properties, so handing them over the other way round silently
			// yields no provider at all.
			return VARIANT_SUPPLIER_OF.invoke(null, properties, vanillaTexture, keys);
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return null;
		}
	}

	/** Every variant number the chooser can hand out, or empty. */
	@SuppressWarnings("unchecked")
	public static java.util.Set<Integer> allSuffixes(Object provider) {
		if (provider == null || ALL_SUFFIXES == null) {
			return java.util.Set.of();
		}
		try {
			Object result = ALL_SUFFIXES.invoke(provider);
			return result instanceof java.util.Set<?> set
					? (java.util.Set<Integer>) set : java.util.Set.of();
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return java.util.Set.of();
		}
	}

	/** Which variant this entity's identity resolves to, or -1 if unknown. */
	public static int suffixForEntity(Object provider, Entity entity) {
		if (provider == null || SUFFIX_FOR_ENTITY == null || entity == null) {
			return -1;
		}
		try {
			Object result = SUFFIX_FOR_ENTITY.invoke(provider, entity);
			return result instanceof Integer suffix ? suffix : -1;
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return -1;
		}
	}

	private EtfCompat() {
	}

	public static boolean isAvailable() {
		return VARIANT_TEXTURE_OF != null;
	}

	/**
	 * The texture ETF would currently give this entity, or {@code vanilla} when
	 * ETF isn't present or declines to swap. Pure query — nothing is rendered.
	 */
	public static Identifier variantTextureOf(Entity entity, Identifier vanilla) {
		if (VARIANT_TEXTURE_OF == null || entity == null || vanilla == null) {
			return vanilla;
		}
		try {
			Object result = VARIANT_TEXTURE_OF.invoke(null, entity, vanilla);
			return result instanceof Identifier identifier ? identifier : vanilla;
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return vanilla;
		}
	}
}
