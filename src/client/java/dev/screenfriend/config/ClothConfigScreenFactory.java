package dev.screenfriend.config;

import dev.screenfriend.core.EventTrigger;
import dev.screenfriend.core.FriendManager;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;

/**
 * Builds the Cloth Config screen. ONLY classload this behind a
 * {@code FabricLoader.isModLoaded("cloth-config")} check — the import above
 * does not resolve when Cloth Config is absent, and the mod must keep
 * working from the JSON file alone.
 */
public final class ClothConfigScreenFactory {

	private ClothConfigScreenFactory() {
	}

	public static Screen create(Screen parent) {
		FriendConfig config = ConfigIO.get();
		// Sanitized on load, so the scene always has a first mob. The classic
		// single-mob fields below edit it; the full scene (more mobs, presets)
		// lives in the customization panel (H).
		MobSpec firstMob = config.mobs.get(0);

		ConfigBuilder builder = ConfigBuilder.create()
				.setParentScreen(parent)
				.setTitle(Component.translatable("config.screen_friend.title"))
				.setSavingRunnable(() -> {
					config.sanitize();
					ConfigIO.save(config);
					FriendManager.syncWithConfig(); // mob specs may have changed
				});
		ConfigEntryBuilder entries = builder.entryBuilder();

		ConfigCategory general = builder.getOrCreateCategory(
				Component.translatable("config.screen_friend.general"));
		general.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.enabled"), config.enabled)
				.setDefaultValue(true)
				.setTooltip(Component.translatable("config.screen_friend.enabled.tooltip"))
				.setSaveConsumer(value -> config.enabled = value)
				.build());
		general.addEntry(entries
				.startStrField(Component.translatable("config.screen_friend.mobModel"), firstMob.mobModel)
				.setDefaultValue("minecraft:allay")
				.setTooltip(Component.translatable("config.screen_friend.mobModel.tooltip"))
				.setSaveConsumer(value -> firstMob.mobModel = value)
				.build());
		general.addEntry(entries
				.startStrField(Component.translatable("config.screen_friend.variant"), firstMob.variant)
				.setDefaultValue("")
				.setTooltip(Component.translatable("config.screen_friend.variant.tooltip"))
				.setSaveConsumer(value -> firstMob.variant = value)
				.build());
		general.addEntry(entries
				.startFloatField(Component.translatable("config.screen_friend.scale"), firstMob.scale)
				.setDefaultValue(28.0f)
				.setMin(8.0f).setMax(120.0f)
				.setTooltip(Component.translatable("config.screen_friend.scale.tooltip"))
				.setSaveConsumer(value -> firstMob.scale = value)
				.build());
		general.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.showParticles"), config.showParticles)
				.setDefaultValue(true)
				.setSaveConsumer(value -> config.showParticles = value)
				.build());
		general.addEntry(entries
				.startEnumSelector(Component.translatable("config.screen_friend.aggressiveness"),
						FriendConfig.Aggressiveness.class, config.aggressiveness)
				.setDefaultValue(FriendConfig.Aggressiveness.ANNOYING)
				.setEnumNameProvider(value -> Component.translatable(
						"aggressiveness.screen_friend." + ((FriendConfig.Aggressiveness) value).name()))
				.setTooltip(Component.translatable("config.screen_friend.aggressiveness.tooltip"))
				.setSaveConsumer(value -> config.aggressiveness = value)
				.build());

		ConfigCategory mischief = builder.getOrCreateCategory(
				Component.translatable("config.screen_friend.mischief"));
		mischief.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.canMoveHudBars"), config.canMoveHudBars)
				.setDefaultValue(true)
				.setSaveConsumer(value -> config.canMoveHudBars = value)
				.build());
		mischief.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.canStealItems"), config.canStealItems)
				.setDefaultValue(true)
				.setSaveConsumer(value -> config.canStealItems = value)
				.build());
		mischief.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.canDragHotbar"), config.canDragHotbar)
				.setDefaultValue(true)
				.setSaveConsumer(value -> config.canDragHotbar = value)
				.build());
		mischief.addEntry(entries
				.startIntField(Component.translatable("config.screen_friend.mischiefMinSeconds"), config.mischiefMinSeconds)
				.setDefaultValue(20).setMin(1).setMax(3600)
				.setSaveConsumer(value -> config.mischiefMinSeconds = value)
				.build());
		mischief.addEntry(entries
				.startIntField(Component.translatable("config.screen_friend.mischiefMaxSeconds"), config.mischiefMaxSeconds)
				.setDefaultValue(90).setMin(1).setMax(3600)
				.setSaveConsumer(value -> config.mischiefMaxSeconds = value)
				.build());
		mischief.addEntry(entries
				.startIntField(Component.translatable("config.screen_friend.hudReturnSeconds"), config.hudReturnSeconds)
				.setDefaultValue(15).setMin(1).setMax(3600)
				.setSaveConsumer(value -> config.hudReturnSeconds = value)
				.build());
		mischief.addEntry(entries
				.startIntField(Component.translatable("config.screen_friend.hotbarReturnSeconds"), config.hotbarReturnSeconds)
				.setDefaultValue(10).setMin(1).setMax(3600)
				.setSaveConsumer(value -> config.hotbarReturnSeconds = value)
				.build());

		ConfigCategory events = builder.getOrCreateCategory(
				Component.translatable("config.screen_friend.events"));
		events.addEntry(entries
				.startIntSlider(Component.translatable("config.screen_friend.sitChancePercent"),
						config.sitChancePercent, 0, 100)
				.setDefaultValue(22)
				.setTooltip(Component.translatable("config.screen_friend.sitChancePercent.tooltip"))
				.setSaveConsumer(value -> config.sitChancePercent = value)
				.build());
		events.addEntry(entries
				.startIntSlider(Component.translatable("config.screen_friend.roostChancePercent"),
						config.roostChancePercent, 0, 100)
				.setDefaultValue(15)
				.setTooltip(Component.translatable("config.screen_friend.roostChancePercent.tooltip"))
				.setSaveConsumer(value -> config.roostChancePercent = value)
				.build());
		// One-shot triggers: fire as soon as the event is possible (usually
		// the next tick — the friend keeps living behind this screen).
		events.addEntry(trigger("sit", EventTrigger.SIT));
		events.addEntry(trigger("roost", EventTrigger.ROOST));
		events.addEntry(trigger("moveHudBar", EventTrigger.MOVE_HUD_BAR));
		events.addEntry(trigger("stealItem", EventTrigger.STEAL_ITEM));
		events.addEntry(trigger("dragHotbar", EventTrigger.DRAG_HOTBAR));

		ConfigCategory protection = builder.getOrCreateCategory(
				Component.translatable("config.screen_friend.protection"));
		protection.addEntry(entries
				.startIntList(Component.translatable("config.screen_friend.protectedSlots"), config.protectedSlots)
				.setDefaultValue(new ArrayList<>())
				.setSaveConsumer(value -> config.protectedSlots = value)
				.build());
		protection.addEntry(entries
				.startStrList(Component.translatable("config.screen_friend.itemBlacklist"), config.itemBlacklist)
				.setDefaultValue(new ArrayList<>())
				.setSaveConsumer(value -> config.itemBlacklist = value)
				.build());
		protection.addEntry(entries
				.startBooleanToggle(Component.translatable("config.screen_friend.protectNamedItems"), config.protectNamedItems)
				.setDefaultValue(true)
				.setSaveConsumer(value -> config.protectNamedItems = value)
				.build());

		return builder.build();
	}

	private static TriggerButtonEntry trigger(String key, EventTrigger event) {
		return new TriggerButtonEntry(
				Component.translatable("config.screen_friend.trigger." + key),
				Component.translatable("config.screen_friend.trigger.button"),
				() -> EventTrigger.request(event),
				Component.translatable("config.screen_friend.trigger." + key + ".tooltip"));
	}
}
