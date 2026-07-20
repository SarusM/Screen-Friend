package dev.screenfriend.screen;

import dev.screenfriend.config.ClothConfigScreenFactory;
import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.config.FriendConfig;
import dev.screenfriend.config.MobSpec;
import dev.screenfriend.core.FriendManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The friend customization panel: the scene (up to {@link FriendConfig#MAX_MOBS}
 * mobs, each with its own model, texture and size), a searchable list of every
 * living mob (vanilla and modded), a live animated preview, preset save/load,
 * and the most-wanted knobs (aggressiveness, ability toggles). Opened with the
 * panel keybind (default H) or from ModMenu. Cancel discards scene edits
 * (presets save immediately), Done applies and saves.
 *
 * <p>Works without a world too (e.g. opened from the title screen via
 * ModMenu) — the preview just needs a {@code ClientLevel}, so it shows a
 * hint instead until you join a world.
 */
public class FriendCustomizeScreen extends Screen {

	/** Living entity types, discovered once per session (creating each type once). */
	private static List<EntityType<?>> livingTypes;

	private final Screen parent;
	private final FriendConfig config = ConfigIO.get();

	// Working copy of the scene — only written back on "Done".
	private final List<MobSpec> sceneMobs = new ArrayList<>();
	private int editIndex;
	// Which page of scene-slot tabs is showing, when they don't all fit in one row.
	private int scenePage;
	// Global settings working copy.
	private FriendConfig.Aggressiveness aggressiveness;
	private boolean canMoveHudBars;
	private boolean canStealItems;
	private boolean canDragHotbar;

	// Preset UI state, preserved across rebuildWidgets().
	private String presetNameText = "";
	private String selectedPresetName;
	private PresetList presetList;
	private int presetListTop;
	private int presetListBottom;

	private EntityType<?> selectedType;
	private EditBox search;
	private String searchText = "";
	private MobList mobList;
	private Button variantButton;
	private List<String> variantIds;
	/** Mob model the cached {@link #variantIds} belong to. */
	private String variantIdsFor;
	private Button packButton;
	private Button professionButton;
	private List<String> professionIds;
	/** Mob model the cached {@link #professionIds} belong to. */
	private String professionIdsFor;
	private EditBox nameBox;
	private List<dev.screenfriend.core.PackVariants.Variant> packVariants;
	/** Mob model the cached {@link #packVariants} belong to. */
	private String packVariantsFor;
	private dev.screenfriend.core.MobPuppet previewPuppet;
	private String previewKey;
	private int previewHopTimer;

	public FriendCustomizeScreen(Screen parent) {
		super(Component.translatable("screen.screen_friend.customize"));
		this.parent = parent;
		for (MobSpec spec : config.mobs) {
			sceneMobs.add(spec.copy());
		}
		if (sceneMobs.isEmpty()) {
			sceneMobs.add(new MobSpec());
		}
		this.aggressiveness = config.aggressiveness;
		this.canMoveHudBars = config.canMoveHudBars;
		this.canStealItems = config.canStealItems;
		this.canDragHotbar = config.canDragHotbar;
		this.selectedType = typeOf(editedMob());
	}

	private MobSpec editedMob() {
		editIndex = Math.clamp(editIndex, 0, sceneMobs.size() - 1);
		return sceneMobs.get(editIndex);
	}

	/**
	 * How many numbered scene-slot tabs fit on one page of the scene bar. When
	 * the whole scene fits in the row this is just the scene size's worth of
	 * cells; once it overflows, two cells are given back to the ◂/▸ page arrows
	 * so the count is stable across pages. Mirrors the scene-bar layout in
	 * {@link #init()} and is safe to call any time (it reads only {@link #width}
	 * and the scene size), so button handlers can page-jump before rebuilding.
	 */
	private int sceneTabsPerPage() {
		int rightX = width / 2 + 10;
		int barCells = Math.max(1, (width - rightX - 16) / 22); // 20px tab + 2px gap
		int reserved = (sceneMobs.size() < FriendConfig.MAX_MOBS ? 1 : 0) // "+" cell
				+ (sceneMobs.size() > 1 ? 1 : 0);                          // "−" cell
		int plainCapacity = Math.max(1, barCells - reserved);
		if (sceneMobs.size() <= plainCapacity) {
			return plainCapacity;
		}
		return Math.max(1, barCells - reserved - 2); // reserve the two arrow cells
	}

	private static EntityType<?> typeOf(MobSpec spec) {
		return EntityType.byString(spec.mobModel).orElse(EntityType.ALLAY);
	}

	@Override
	protected void init() {
		int leftX = 16;
		int leftWidth = Math.min(150, width / 2 - 26);
		int rightX = width / 2 + 10;
		int rightWidth = width - rightX - 16;
		selectedType = typeOf(editedMob());

		search = new EditBox(font, leftX, 32, leftWidth, 18,
				Component.translatable("screen.screen_friend.search"));
		search.setHint(Component.translatable("screen.screen_friend.search"));
		search.setValue(searchText);
		search.setResponder(text -> {
			searchText = text;
			refillList();
		});
		addRenderableWidget(search);

		// Left column: mob list on top, the preset section pinned to the
		// bottom (name + Save, a scrollable preset list, Load / Delete). Sizes
		// are derived so the mob list yields whatever the preset block needs.
		int bottomButtonsY = height - 26;
		int presetActionY = bottomButtonsY - 22;      // Load / ✕ row
		presetListBottom = presetActionY - 4;
		int presetNameY = presetListBottom - 74;      // name row + ~52px list + gaps
		presetListTop = presetNameY + 22;

		// Mob list takes whatever the preset section leaves — never clamped
		// taller than the free space, so it can't overlap the preset box.
		int mobListHeight = Math.max(22, presetNameY - 4 - 56);
		mobList = new MobList(minecraft, leftWidth, mobListHeight, 56, 22);
		mobList.setX(leftX);
		addRenderableWidget(mobList);
		refillList();

		// Preset name + Save: store the current scene under a name.
		EditBox presetName = new EditBox(font, leftX, presetNameY, leftWidth - 52, 18,
				Component.translatable("screen.screen_friend.preset_name"));
		presetName.setHint(Component.translatable("screen.screen_friend.preset_name"));
		presetName.setValue(presetNameText);
		presetName.setResponder(text -> presetNameText = text);
		addRenderableWidget(presetName);
		addRenderableWidget(Button.builder(
						Component.translatable("screen.screen_friend.preset_save"),
						button -> savePreset())
				.bounds(leftX + leftWidth - 48, presetNameY, 48, 18).build());

		// Scrollable, selectable list of saved presets.
		presetList = new PresetList(minecraft, leftWidth, presetListBottom - presetListTop, presetListTop, 16);
		presetList.setX(leftX);
		addRenderableWidget(presetList);
		presetList.fill();

		// Load / Delete act on the selected preset row.
		addRenderableWidget(Button.builder(
						Component.translatable("screen.screen_friend.preset_load"),
						button -> loadPreset())
				.bounds(leftX, presetActionY, leftWidth - 24, 18).build());
		addRenderableWidget(Button.builder(Component.literal("✕"), button -> deletePreset())
				.bounds(leftX + leftWidth - 20, presetActionY, 20, 18).build());

		// Scene bar: one numbered slot per mob, plus add/remove. When the mobs
		// outnumber the row's width the tabs paginate — a ◂/▸ pair walks through
		// the pages, keeping the add/remove buttons pinned after them.
		int tabsPerPage = sceneTabsPerPage();
		int pageCount = (sceneMobs.size() + tabsPerPage - 1) / tabsPerPage;
		boolean paginate = pageCount > 1;
		scenePage = Math.clamp(scenePage, 0, pageCount - 1);
		int slotX = rightX;
		if (paginate) {
			// The prev-page cell is reserved even on page 0 so the tab columns
			// don't shift as you page; the button only appears when it can act.
			if (scenePage > 0) {
				addRenderableWidget(Button.builder(Component.literal("<"), button -> {
					scenePage--;
					rebuildWidgets();
				}).bounds(slotX, 32, 20, 20).build());
			}
			slotX += 22;
		}
		int firstSlot = scenePage * tabsPerPage;
		int lastSlot = Math.min(sceneMobs.size(), firstSlot + tabsPerPage);
		for (int i = firstSlot; i < lastSlot; i++) {
			final int slot = i;
			Button slotButton = Button.builder(Component.literal(Integer.toString(i + 1)),
							button -> {
								editIndex = slot;
								rebuildWidgets();
							})
					.bounds(slotX, 32, 20, 20).build();
			slotButton.active = i != editIndex;
			addRenderableWidget(slotButton);
			slotX += 22;
		}
		if (paginate) {
			if (scenePage < pageCount - 1) {
				addRenderableWidget(Button.builder(Component.literal(">"), button -> {
					scenePage++;
					rebuildWidgets();
				}).bounds(slotX, 32, 20, 20).build());
			}
			slotX += 22;
		}
		if (sceneMobs.size() < FriendConfig.MAX_MOBS) {
			addRenderableWidget(Button.builder(Component.literal("+"), button -> {
				sceneMobs.add(editedMob().copy());
				editIndex = sceneMobs.size() - 1;
				scenePage = editIndex / sceneTabsPerPage(); // reveal the new slot
				rebuildWidgets();
			}).bounds(slotX, 32, 20, 20).build());
			slotX += 22;
		}
		if (sceneMobs.size() > 1) {
			addRenderableWidget(Button.builder(Component.literal("−"), button -> {
				sceneMobs.remove(editIndex);
				editIndex = Math.max(0, editIndex - 1);
				scenePage = editIndex / sceneTabsPerPage(); // follow the selection
				rebuildWidgets();
			}).bounds(slotX, 32, 20, 20).build());
		}

		// Resource-pack variant inputs. Packs choose a model/texture with
		// OptiFine rules over the entity — name.N matches a custom name,
		// weights.N rolls against its identity — so instead of trying to list
		// variants (no API exposes them for an arbitrary pack) we expose those
		// two inputs and let the pack's own rules decide.
		nameBox = new EditBox(font, rightX, height - 194, rightWidth - 62, 20,
				Component.translatable("screen.screen_friend.variant_name"));
		nameBox.setHint(Component.translatable("screen.screen_friend.variant_name"));
		nameBox.setMaxLength(64);
		nameBox.setValue(editedMob().customName);
		nameBox.setResponder(text -> {
			editedMob().customName = text;
			updatePackButton(); // a hand-typed name may match a discovered one
		});
		addRenderableWidget(nameBox);
		packButton = Button.builder(packLabel(), button -> cyclePackVariant())
				.bounds(rightX + rightWidth - 58, height - 194, 58, 20).build();
		addRenderableWidget(packButton);
		updatePackButton();

		// Vanilla variant cycler, shown only for mobs that have one. A villager
		// carries a second, independent axis — its trade — so the two share the
		// row when both apply.
		// Both are built unconditionally and laid out in updateVariantButton():
		// picking a mob from the list doesn't rebuild the screen, so a button
		// only created for the right mob would never appear.
		variantButton = Button.builder(variantLabel(), button -> cycleVariant())
				.bounds(rightX, height - 170, rightWidth, 20).build();
		addRenderableWidget(variantButton);
		professionButton = Button.builder(professionLabel(), button -> cycleProfession())
				.bounds(rightX, height - 170, rightWidth, 20).build();
		addRenderableWidget(professionButton);
		updateVariantButton();

		int y = height - 142;
		addRenderableWidget(new ScaleSlider(rightX, y, rightWidth, 20));
		y += 24;
		addRenderableWidget(Button.builder(aggressivenessLabel(), button -> {
			FriendConfig.Aggressiveness[] values = FriendConfig.Aggressiveness.values();
			aggressiveness = values[(aggressiveness.ordinal() + 1) % values.length];
			button.setMessage(aggressivenessLabel());
		}).bounds(rightX, y, rightWidth, 20).build());
		y += 24;
		addRenderableWidget(Checkbox.builder(
						Component.translatable("config.screen_friend.canMoveHudBars"), font)
				.pos(rightX, y).selected(canMoveHudBars).maxWidth(rightWidth)
				.onValueChange((checkbox, value) -> canMoveHudBars = value).build());
		y += 20;
		addRenderableWidget(Checkbox.builder(
						Component.translatable("config.screen_friend.canStealItems"), font)
				.pos(rightX, y).selected(canStealItems).maxWidth(rightWidth)
				.onValueChange((checkbox, value) -> canStealItems = value).build());
		y += 20;
		addRenderableWidget(Checkbox.builder(
						Component.translatable("config.screen_friend.canDragHotbar"), font)
				.pos(rightX, y).selected(canDragHotbar).maxWidth(rightWidth)
				.onValueChange((checkbox, value) -> canDragHotbar = value).build());

		int bottomY = height - 26;
		int buttonWidth = FabricLoader.getInstance().isModLoaded("cloth-config") ? (width - 48) / 3 : (width - 40) / 2;
		int x = 16;
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> saveAndClose())
				.bounds(x, bottomY, buttonWidth, 20).build());
		x += buttonWidth + 8;
		addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
				.bounds(x, bottomY, buttonWidth, 20).build());
		if (FabricLoader.getInstance().isModLoaded("cloth-config")) {
			x += buttonWidth + 8;
			addRenderableWidget(Button.builder(
							Component.translatable("screen.screen_friend.more_settings"),
							button -> minecraft.setScreen(ClothConfigScreenFactory.create(this)))
					.bounds(x, bottomY, buttonWidth, 20).build());
		}
	}

	// ---- presets ----------------------------------------------------------

	private void savePreset() {
		String name = presetNameText.trim();
		if (name.isEmpty()) {
			return;
		}
		List<MobSpec> scene = new ArrayList<>();
		for (MobSpec spec : sceneMobs) {
			scene.add(spec.copy());
		}
		config.presets.put(name, scene);
		ConfigIO.save(config);
		selectedPresetName = name; // highlight the just-saved preset
		if (presetList != null) {
			presetList.fill();
		}
	}

	private void loadPreset() {
		if (selectedPresetName == null) {
			return;
		}
		List<MobSpec> preset = config.presets.get(selectedPresetName);
		if (preset == null) {
			return;
		}
		sceneMobs.clear();
		for (MobSpec spec : preset) {
			sceneMobs.add(spec.copy());
		}
		editIndex = 0;
		scenePage = 0;
		rebuildWidgets();
	}

	private void deletePreset() {
		if (selectedPresetName == null) {
			return;
		}
		config.presets.remove(selectedPresetName);
		ConfigIO.save(config);
		selectedPresetName = null;
		if (presetList != null) {
			presetList.fill();
		}
	}

	// ---- mob list ---------------------------------------------------------

	private static List<EntityType<?>> livingTypes(Minecraft minecraft) {
		if (livingTypes == null && minecraft.level != null) {
			List<EntityType<?>> result = new ArrayList<>();
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				try {
					Entity created = type.create(minecraft.level, EntitySpawnReason.LOAD);
					if (created instanceof LivingEntity) {
						result.add(type);
					}
				} catch (RuntimeException ignored) {
					// Modded types may refuse dummy creation; they just don't get listed.
				}
			}
			livingTypes = result;
		}
		if (livingTypes == null) {
			// No world (title screen): list everything; invalid picks fall back to allay at runtime.
			livingTypes = new ArrayList<>();
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				livingTypes.add(type);
			}
		}
		return livingTypes;
	}

	private void refillList() {
		String filter = search.getValue().toLowerCase(Locale.ROOT).trim();
		mobList.fill(filter);
	}

	private void onMobSelected(EntityType<?> type) {
		selectedType = type;
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
		if (!id.equals(editedMob().mobModel)) {
			// Variant ids belong to one mob's registry, and a pack's variant
			// names/skins to one mob's rules — carrying either across would just
			// be ignored, so drop back to the spawn default.
			editedMob().variant = "";
			editedMob().customName = "";
			editedMob().variantSeed = 0;
			editedMob().profession = "";
			if (nameBox != null) {
				nameBox.setValue("");
			}
		}
		editedMob().mobModel = id;
		updateVariantButton();
		updatePackButton();
	}

	// ---- mob variants -----------------------------------------------------

	/**
	 * Show and lay out the two vanilla-appearance cyclers for the edited mob.
	 * They share one row: a villager has both a biome type and a trade, most
	 * mobs have neither or only a variant. Done by moving the widgets rather
	 * than rebuilding, because choosing a mob from the list doesn't re-run
	 * {@link #init()}.
	 */
	private void updateVariantButton() {
		if (variantButton == null || professionButton == null) {
			return;
		}
		int rightX = width / 2 + 10;
		int rightWidth = width - rightX - 16;
		boolean hasVariant = !variantIds().isEmpty();
		boolean hasProfession = !professionIds().isEmpty();
		variantButton.visible = hasVariant;
		professionButton.visible = hasProfession;
		variantButton.setMessage(variantLabel());
		professionButton.setMessage(professionLabel());
		if (hasVariant && hasProfession) {
			int half = (rightWidth - 4) / 2;
			variantButton.setX(rightX);
			variantButton.setWidth(half);
			professionButton.setX(rightX + half + 4);
			professionButton.setWidth(rightWidth - half - 4);
		} else {
			// Whichever one is showing gets the whole row.
			variantButton.setX(rightX);
			variantButton.setWidth(rightWidth);
			professionButton.setX(rightX);
			professionButton.setWidth(rightWidth);
		}
	}

	/**
	 * Variant ids the edited mob can wear, cached until the model changes.
	 * Read off a live puppet, so any mob with a data-driven variant registry
	 * (chicken, cat, cow, pig, frog, wolf) offers whatever the registry holds —
	 * including entries a data pack added. Empty without a world.
	 */
	private List<String> variantIds() {
		String model = editedMob().mobModel;
		if (variantIds == null || !model.equals(variantIdsFor)) {
			LivingEntity preview = previewEntity();
			variantIds = preview == null
					? List.of() : dev.screenfriend.core.MobVariants.idsFor(preview);
			variantIdsFor = model;
		}
		return variantIds;
	}

	private void cycleVariant() {
		List<String> ids = variantIds();
		if (ids.isEmpty()) {
			return;
		}
		// indexOf handles a blank (spawn-default) or stale id: -1 + 1 wraps to
		// the first entry, so the first click always lands on something real.
		editedMob().variant = ids.get((ids.indexOf(editedMob().variant) + 1) % ids.size());
		variantButton.setMessage(variantLabel());
		if (previewPuppet != null) {
			previewPuppet.applyVariant(editedMob().variant);
		}
	}

	// ---- villager professions ------------------------------------------------

	/** Professions the edited mob can take, cached until the model changes. */
	private List<String> professionIds() {
		String model = editedMob().mobModel;
		if (professionIds == null || !model.equals(professionIdsFor)) {
			LivingEntity preview = previewEntity();
			professionIds = preview == null
					? List.of() : dev.screenfriend.core.MobVariants.professionIdsFor(preview);
			professionIdsFor = model;
		}
		return professionIds;
	}

	private void cycleProfession() {
		List<String> ids = professionIds();
		if (ids.isEmpty()) {
			return;
		}
		// indexOf handles a blank or stale id: -1 + 1 wraps to the first entry.
		editedMob().profession = ids.get((ids.indexOf(editedMob().profession) + 1) % ids.size());
		professionButton.setMessage(professionLabel());
		if (previewPuppet != null) {
			previewPuppet.applyProfession(editedMob().profession);
		}
	}

	private Component professionLabel() {
		String profession = editedMob().profession;
		return Component.literal(profession == null || profession.isBlank()
				? "—" : prettyId(profession));
	}

	// ---- resource-pack variants ---------------------------------------------

	/**
	 * The variants the loaded packs offer for the edited mob, cached until the
	 * model changes. Discovery reads the pack's rule files and probes ETF, so it
	 * is far too costly to redo per frame.
	 */
	private List<dev.screenfriend.core.PackVariants.Variant> packVariants() {
		String model = editedMob().mobModel;
		if (packVariants == null || !model.equals(packVariantsFor)) {
			LivingEntity preview = previewEntity();
			packVariants = preview == null
					? List.of() : dev.screenfriend.core.PackVariants.discover(preview);
			packVariantsFor = model;
		}
		return packVariants;
	}

	/** Index of the spec's current pick in the discovered list, or -1. */
	private int packVariantIndex() {
		List<dev.screenfriend.core.PackVariants.Variant> found = packVariants();
		for (int i = 0; i < found.size(); i++) {
			dev.screenfriend.core.PackVariants.Variant variant = found.get(i);
			boolean named = !variant.name().isEmpty();
			if (named ? variant.name().equals(editedMob().customName)
					: variant.seed() == editedMob().variantSeed
							&& editedMob().customName.isEmpty()) {
				return i;
			}
		}
		return -1;
	}

	/** Step to the next discovered variant, wrapping back to "no pick". */
	private void cyclePackVariant() {
		List<dev.screenfriend.core.PackVariants.Variant> found = packVariants();
		if (found.isEmpty()) {
			return;
		}
		int next = packVariantIndex() + 1;
		if (next >= found.size()) {
			// Past the end, back to whatever the mob looks like untouched.
			editedMob().customName = "";
			editedMob().variantSeed = 0;
		} else {
			dev.screenfriend.core.PackVariants.Variant variant = found.get(next);
			// The two are alternatives: a named rule and an identity roll would
			// otherwise fight over which variant the pack picks.
			editedMob().customName = variant.name();
			editedMob().variantSeed = variant.seed();
		}
		updatePackButton();
		if (nameBox != null) {
			nameBox.setValue(editedMob().customName);
		}
	}

	private void updatePackButton() {
		if (packButton != null) {
			packButton.visible = !packVariants().isEmpty();
			packButton.setMessage(packLabel());
		}
	}

	/** Shows the pick's own name ("Whisperer", "Skin 2"), or "—" for none. */
	private Component packLabel() {
		int index = packVariantIndex();
		return Component.literal(index < 0 ? "—" : packVariants().get(index).label());
	}

	private Component variantLabel() {
		String variant = editedMob().variant;
		if (variant == null || variant.isBlank()) {
			return Component.translatable("screen.screen_friend.variant")
					.append(": ")
					.append(Component.translatable("screen.screen_friend.variant_default"));
		}
		return Component.translatable("screen.screen_friend.variant")
				.append(": " + prettyId(variant));
	}

	/** "minecraft:snowy_taiga" → "Snowy Taiga", for button labels. */
	private static String prettyId(String id) {
		String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		StringBuilder pretty = new StringBuilder();
		for (String word : path.split("_")) {
			if (word.isEmpty()) {
				continue;
			}
			if (!pretty.isEmpty()) {
				pretty.append(' ');
			}
			pretty.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return pretty.toString();
	}

	// ---- preview -----------------------------------------------------------

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);

		int x0 = width / 2 + 10;
		int y0 = 56; // below the scene bar
		int x1 = width - 16;
		// Stop above the name/seed row, which is always there. This fill lands on
		// top of the widgets (super.render already ran), so letting the box reach
		// any of them washes them dark — which is exactly what happened when this
		// bottom edge was allowed to drop for mobs with no vanilla variant.
		// Floored too, so a short window can never invert the box: the deferred
		// GUI pipeline turns a negative-height region into a zero-sized texture
		// and the driver rejects it outright (INVALID_VALUE), crashing the game.
		int y1 = Math.max(y0 + 24, height - 198);
		graphics.fill(x0, y0, x1, y1, 0xC0101018);

		LivingEntity preview = previewEntity();
		if (preview != null) {
			int previewScale = Math.max(1,
					(int) ((y1 - y0) * 0.7f / Math.max(preview.getBbHeight(), 0.1f)));
			// Vanilla builds the render state internally here, so flag the window
			// and let EntityRendererMixin tag it — the same puppet mark the HUD
			// friends carry, so the preview walks under EMF too.
			dev.screenfriend.compat.PuppetRenderGuard.begin();
			try {
				InventoryScreen.renderEntityInInventoryFollowsMouse(
						graphics, x0, y0, x1, y1, previewScale, 0.0f, mouseX, mouseY, preview);
			} finally {
				dev.screenfriend.compat.PuppetRenderGuard.end();
			}
		} else {
			graphics.drawCenteredString(font,
					Component.translatable("screen.screen_friend.no_preview").getString(),
					(x0 + x1) / 2, (y0 + y1) / 2 - 4, 0xFF9E9E9E);
		}
		String id = editedMob().mobModel;
		graphics.drawCenteredString(font, id, (x0 + x1) / 2, y1 - 12, 0xFFC0C0C0);

		// Empty-state hint inside the (otherwise blank) preset list.
		if (config.presets.isEmpty()) {
			int lx = 16;
			int lw = Math.min(150, width / 2 - 26);
			graphics.drawCenteredString(font,
					Component.translatable("screen.screen_friend.preset_none").getString(),
					lx + lw / 2, (presetListTop + presetListBottom) / 2 - 4, 0xFF9E9E9E);
		}
	}

	private LivingEntity previewEntity() {
		if (minecraft.level == null) {
			return null;
		}
		String wantedKey = editedMob().puppetKey();
		if (previewPuppet == null || !wantedKey.equals(previewKey)) {
			// Same puppet pipeline as the on-screen friends: real ticking (so
			// keyframed animations like the dragon's flap play) and the
			// zombification/shiver opt-outs (so Nether mobs don't shake).
			previewPuppet = dev.screenfriend.core.MobPuppet.create(selectedType, minecraft.level);
			previewKey = wantedKey;
			if (previewPuppet != null) {
				previewPuppet.applyVariant(editedMob().variant);
				previewPuppet.applyProfession(editedMob().profession);
				// The preview must show the pack variant the name/seed select,
				// and puppetKey covers both, so editing either rebuilds here.
				previewPuppet.applyPackVariant(editedMob().customName, editedMob().variantSeed);
			}
		}
		return previewPuppet == null ? null : previewPuppet.entity();
	}

	@Override
	public void tick() {
		super.tick();
		if (previewPuppet != null) {
			previewPuppet.tick(0.15f); // amble in place at 0.15 blocks/tick
			previewPuppet.setFacing(180.0f);
			// Jumping mobs show off their hop animation periodically.
			if (++previewHopTimer >= 40) {
				previewHopTimer = 0;
				previewPuppet.startJumpAnimation();
			}
		}
	}

	// ---- save/close --------------------------------------------------------

	private void saveAndClose() {
		config.mobs.clear();
		for (MobSpec spec : sceneMobs) {
			config.mobs.add(spec.copy());
		}
		// Keep the legacy single-mob fields mirroring the first mob so old
		// versions (and the Cloth screen) stay coherent.
		config.mobModel = config.mobs.get(0).mobModel;
		config.catVariant = config.mobs.get(0).variant;
		config.scale = config.mobs.get(0).scale;
		config.aggressiveness = aggressiveness;
		config.canMoveHudBars = canMoveHudBars;
		config.canStealItems = canStealItems;
		config.canDragHotbar = canDragHotbar;
		config.sanitize();
		ConfigIO.save(config);
		FriendManager.syncWithConfig();
		minecraft.setScreen(parent);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	private Component aggressivenessLabel() {
		return Component.translatable("config.screen_friend.aggressiveness")
				.append(": ")
				.append(Component.translatable("aggressiveness.screen_friend." + aggressiveness.name()));
	}

	// ---- widgets ------------------------------------------------------------

	/**
	 * A selection list narrow enough to sit in a column, with a scrollbar you
	 * can actually grab.
	 *
	 * <p>Vanilla parks the scrollbar at {@code getRowRight() + 8}, which for a
	 * full-width list lands in the margin beside the rows but still inside the
	 * widget. These lists are only as wide as their rows, so that offset puts
	 * the bar <i>past</i> the widget's own right edge — and a screen routes a
	 * click to the first child the pointer is over
	 * ({@code ContainerEventHandler.getChildAt}), so a bar outside the box
	 * renders but can never receive one. Dragging it was therefore impossible,
	 * mouse-wheel scrolling being the only way through.
	 *
	 * <p>Pulling the bar back inside the right edge fixes the routing; the rows
	 * shrink by the same gutter so the two don't overlap.
	 */
	private abstract static class SidebarList<E extends ObjectSelectionList.Entry<E>>
			extends ObjectSelectionList<E> {

		/** Scrollbar column plus a pixel of air on either side of it. */
		private static final int GUTTER = AbstractScrollArea.SCROLLBAR_WIDTH + 2;

		SidebarList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
			super(minecraft, width, height, y, itemHeight);
		}

		@Override
		protected int scrollBarX() {
			return getRight() - AbstractScrollArea.SCROLLBAR_WIDTH;
		}

		@Override
		protected void clearEntries() {
			super.clearEntries();
			// A row is positioned against the scroll offset in force when it is
			// added, and nothing re-clamps that offset when the content shrinks.
			// So a list refilled while scrolled down — every keystroke in the
			// search box — lays its new, shorter set of rows out above the
			// viewport: you get empty space until you scroll back up to find
			// them. A refill starts at the top.
			setScrollAmount(0.0);
		}

		@Override
		public int getRowWidth() {
			// Rows are centred in the widget, so the gutter has to come off both
			// sides for the right-hand edge to clear the bar. Floored, because
			// the panel narrows with the window and a negative width would
			// invert the row rectangle.
			return Math.max(20, getWidth() - 2 * GUTTER);
		}
	}

	private class MobList extends SidebarList<MobList.MobEntry> {

		MobList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
			super(minecraft, width, height, y, itemHeight);
		}

		void fill(String filter) {
			clearEntries();
			MobEntry toSelect = null;
			for (EntityType<?> type : livingTypes(minecraft)) {
				String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
				String name = type.getDescription().getString();
				if (!filter.isEmpty()
						&& !id.toLowerCase(Locale.ROOT).contains(filter)
						&& !name.toLowerCase(Locale.ROOT).contains(filter)) {
					continue;
				}
				MobEntry entry = new MobEntry(type, name, id);
				addEntry(entry);
				if (type == selectedType) {
					toSelect = entry;
				}
			}
			super.setSelected(toSelect);
		}

		@Override
		public void setSelected(MobEntry entry) {
			super.setSelected(entry);
			if (entry != null) {
				onMobSelected(entry.type);
			}
		}

		private class MobEntry extends ObjectSelectionList.Entry<MobEntry> {
			final EntityType<?> type;
			final String name;
			final String id;

			MobEntry(EntityType<?> type, String name, String id) {
				this.type = type;
				this.name = name;
				this.id = id;
			}

			@Override
			public void renderContent(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
				graphics.drawString(font, name, getX() + 3, getY() + 2, 0xFFFFFFFF);
				graphics.drawString(font, id, getX() + 3, getY() + 12, 0xFF9E9E9E);
			}

			@Override
			public Component getNarration() {
				return Component.literal(name);
			}
		}
	}

	/** Scrollable list of saved presets; selecting a row targets Load/Delete. */
	private class PresetList extends SidebarList<PresetList.PresetEntry> {

		PresetList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
			super(minecraft, width, height, y, itemHeight);
		}

		void fill() {
			clearEntries();
			PresetEntry toSelect = null;
			for (String name : config.presets.keySet()) {
				PresetEntry entry = new PresetEntry(name);
				addEntry(entry);
				if (name.equals(selectedPresetName)) {
					toSelect = entry;
				}
			}
			super.setSelected(toSelect);
		}

		@Override
		public void setSelected(PresetEntry entry) {
			super.setSelected(entry);
			selectedPresetName = entry == null ? null : entry.name;
		}

		private class PresetEntry extends ObjectSelectionList.Entry<PresetEntry> {
			final String name;

			PresetEntry(String name) {
				this.name = name;
			}

			@Override
			public void renderContent(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
				graphics.drawString(font, name, getX() + 3, getY() + 4, 0xFFFFFFFF);
				List<MobSpec> scene = config.presets.get(name);
				if (scene != null) {
					// Right-aligned mob-count badge (e.g. "×3").
					String badge = "×" + scene.size();
					graphics.drawString(font, badge,
							getX() + getRowWidth() - font.width(badge) - 6, getY() + 4, 0xFF9E9E9E);
				}
			}

			@Override
			public Component getNarration() {
				return Component.literal(name);
			}
		}
	}

	private class ScaleSlider extends AbstractSliderButton {
		private static final float MIN = 8.0f;
		private static final float MAX = 120.0f;

		ScaleSlider(int x, int y, int width, int height) {
			super(x, y, width, height, Component.empty(),
					(editedMob().scale - MIN) / (MAX - MIN));
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("config.screen_friend.scale")
					.append(": " + Math.round(MIN + (float) value * (MAX - MIN))));
		}

		@Override
		protected void applyValue() {
			editedMob().scale = MIN + (float) value * (MAX - MIN);
		}
	}
}
