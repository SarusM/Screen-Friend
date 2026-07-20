package dev.screenfriend.core;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.EitherHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;

/**
 * The vanilla "which one of me am I" variant of a mob — the temperate/cold/warm
 * chicken, the jellie cat, the rusty pig — listed and applied generically.
 *
 * <p>These are the data-driven variant registries, so a resource pack (or a data
 * pack) that adds entries shows up here for free: the panel lists whatever the
 * registry currently holds rather than a hand-written set of names. Mobs whose
 * variant is a plain enum (fox, rabbit, axolotl, …) aren't covered — they have
 * no registry to enumerate — and simply report no variants.
 *
 * <p>Variants are applied the only way the entity exposes publicly: through the
 * data-component path, since the entities' own setters are private.
 */
public final class MobVariants {

	private MobVariants() {
	}

	/**
	 * Every variant id available for this mob, sorted, or empty when the mob has
	 * no selectable variant (or there is no world to read the registry from).
	 */
	public static List<String> idsFor(LivingEntity entity) {
		if (entity == null || entity.level() == null) {
			return List.of();
		}
		Enum<?>[] constants = enumVariantsOf(entity);
		if (constants != null) {
			return java.util.Arrays.stream(constants).map(MobVariants::enumId).sorted().toList();
		}
		ResourceKey<? extends Registry<?>> registry = registryFor(entity);
		return registry == null ? List.of() : list(entity, registry);
	}

	/**
	 * Variants that are a plain enum rather than a registry (parrot colours, fox
	 * red/snow, rabbit, axolotl, mooshroom, llama). They can't be enumerated
	 * from a registry, so the constants are the list.
	 */
	private static Enum<?>[] enumVariantsOf(LivingEntity entity) {
		if (entity instanceof Parrot) return Parrot.Variant.values();
		if (entity instanceof Fox) return Fox.Variant.values();
		if (entity instanceof Rabbit) return Rabbit.Variant.values();
		if (entity instanceof Axolotl) return Axolotl.Variant.values();
		if (entity instanceof MushroomCow) return MushroomCow.Variant.values();
		if (entity instanceof Llama) return Llama.Variant.values();
		return null;
	}

	/** Enum constants are matched by their own name, listed and applied alike. */
	private static String enumId(Enum<?> value) {
		return value.name().toLowerCase(java.util.Locale.ROOT);
	}

	@SuppressWarnings("unchecked")
	private static <E extends Enum<E>> void applyEnum(LivingEntity entity,
			DataComponentType<?> component, Enum<?>[] values, String id) {
		String wanted = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		for (Enum<?> value : values) {
			if (enumId(value).equals(wanted)) {
				set(entity, (DataComponentType<Enum<?>>) component, value);
				return;
			}
		}
	}

	/** True when this mob has a variant worth offering in the panel. */
	public static boolean has(LivingEntity entity) {
		return !idsFor(entity).isEmpty();
	}

	/**
	 * Dress the mob in the given variant id. Unknown or malformed ids leave the
	 * mob on whatever it spawned with, so a stale id from a config written for a
	 * different mob is harmless.
	 */
	public static void apply(LivingEntity entity, String id) {
		if (entity == null || entity.level() == null || id == null || id.isBlank()) {
			return;
		}
		if (entity instanceof Parrot) {
			applyEnum(entity, DataComponents.PARROT_VARIANT, Parrot.Variant.values(), id);
		} else if (entity instanceof Fox) {
			applyEnum(entity, DataComponents.FOX_VARIANT, Fox.Variant.values(), id);
		} else if (entity instanceof Rabbit) {
			applyEnum(entity, DataComponents.RABBIT_VARIANT, Rabbit.Variant.values(), id);
		} else if (entity instanceof Axolotl) {
			applyEnum(entity, DataComponents.AXOLOTL_VARIANT, Axolotl.Variant.values(), id);
		} else if (entity instanceof MushroomCow) {
			applyEnum(entity, DataComponents.MOOSHROOM_VARIANT, MushroomCow.Variant.values(), id);
		} else if (entity instanceof Llama) {
			applyEnum(entity, DataComponents.LLAMA_VARIANT, Llama.Variant.values(), id);
		} else if (entity instanceof Cat) {
			applyHolder(entity, Registries.CAT_VARIANT, DataComponents.CAT_VARIANT, id);
		} else if (entity instanceof Chicken) {
			// The chicken's component carries an EitherHolder, not a bare Holder.
			holderOf(entity, Registries.CHICKEN_VARIANT, id).ifPresent(holder ->
					set(entity, DataComponents.CHICKEN_VARIANT, new EitherHolder<>(holder)));
		} else if (entity instanceof MushroomCow) {
			// Shares Cow's supertype but wears its own (enum) variant — leave it be.
		} else if (entity instanceof Cow) {
			applyHolder(entity, Registries.COW_VARIANT, DataComponents.COW_VARIANT, id);
		} else if (entity instanceof Pig) {
			applyHolder(entity, Registries.PIG_VARIANT, DataComponents.PIG_VARIANT, id);
		} else if (entity instanceof Frog) {
			applyHolder(entity, Registries.FROG_VARIANT, DataComponents.FROG_VARIANT, id);
		} else if (entity instanceof Wolf) {
			applyHolder(entity, Registries.WOLF_VARIANT, DataComponents.WOLF_VARIANT, id);
		} else if (entity instanceof Villager || entity instanceof ZombieVillager) {
			// Villagers wear their biome type (plains, desert, taiga …); the
			// zombie kind keeps the same outfit under the rot.
			applyHolder(entity, Registries.VILLAGER_TYPE, DataComponents.VILLAGER_VARIANT, id);
		}
	}

	/**
	 * Villager professions, which are a second axis alongside the biome type:
	 * the type sets the outfit's colours, the profession its trade dress. Empty
	 * for everything that isn't a villager of one kind or another.
	 */
	public static List<String> professionIdsFor(LivingEntity entity) {
		if (entity == null || entity.level() == null
				|| !(entity instanceof Villager || entity instanceof ZombieVillager)) {
			return List.of();
		}
		return list(entity, Registries.VILLAGER_PROFESSION);
	}

	/** Put the villager (or its zombie) to a trade. Unknown ids are ignored. */
	public static void applyProfession(LivingEntity entity, String id) {
		if (entity == null || entity.level() == null || id == null || id.isBlank()) {
			return;
		}
		holderOf(entity, Registries.VILLAGER_PROFESSION, id).ifPresent(profession -> {
			if (entity instanceof Villager villager) {
				villager.setVillagerData(withTrade(villager.getVillagerData(), profession));
			} else if (entity instanceof ZombieVillager zombie) {
				zombie.setVillagerData(withTrade(zombie.getVillagerData(), profession));
			}
		});
	}

	/** A profession only dresses the villager from level 1, so floor it there. */
	private static net.minecraft.world.entity.npc.villager.VillagerData withTrade(
			net.minecraft.world.entity.npc.villager.VillagerData data,
			net.minecraft.core.Holder<net.minecraft.world.entity.npc.villager.VillagerProfession> profession) {
		net.minecraft.world.entity.npc.villager.VillagerData traded = data.withProfession(profession);
		return traded.level() < 1 ? traded.withLevel(1) : traded;
	}

	private static ResourceKey<? extends Registry<?>> registryFor(LivingEntity entity) {
		if (entity instanceof Cat) return Registries.CAT_VARIANT;
		if (entity instanceof Chicken) return Registries.CHICKEN_VARIANT;
		if (entity instanceof MushroomCow) return null; // enum variant, not a registry
		if (entity instanceof Cow) return Registries.COW_VARIANT;
		if (entity instanceof Pig) return Registries.PIG_VARIANT;
		if (entity instanceof Frog) return Registries.FROG_VARIANT;
		if (entity instanceof Wolf) return Registries.WOLF_VARIANT;
		if (entity instanceof Villager || entity instanceof ZombieVillager) {
			return Registries.VILLAGER_TYPE;
		}
		return null;
	}

	private static List<String> list(LivingEntity entity, ResourceKey<? extends Registry<?>> registry) {
		try {
			return entity.level().registryAccess().lookupOrThrow(registry).listElements()
					.map(element -> element.key().identifier().toString())
					.sorted()
					.toList();
		} catch (RuntimeException missingRegistry) {
			return List.of();
		}
	}

	private static <T> Optional<Holder.Reference<T>> holderOf(LivingEntity entity,
			ResourceKey<Registry<T>> registry, String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null) {
			return Optional.empty();
		}
		try {
			return entity.level().registryAccess().lookupOrThrow(registry)
					.get(ResourceKey.create(registry, identifier));
		} catch (RuntimeException missingRegistry) {
			return Optional.empty();
		}
	}

	private static <T> void applyHolder(LivingEntity entity, ResourceKey<Registry<T>> registry,
			DataComponentType<Holder<T>> component, String id) {
		holderOf(entity, registry, id).ifPresent(holder -> set(entity, component, holder));
	}

	/** The entities' own variant setters are private; components are the public door. */
	private static <V> void set(LivingEntity entity, DataComponentType<V> component, V value) {
		ItemStack carrier = new ItemStack(Items.STONE);
		carrier.set(component, value);
		entity.applyComponentsFromItemStack(carrier);
	}
}
