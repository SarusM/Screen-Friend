package dev.screenfriend.config;

import me.shedaniel.clothconfig2.gui.entries.TooltipListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

/**
 * A Cloth Config row that is just a button — Cloth has no stock action entry,
 * so this fills the gap for the one-shot event triggers. Never edited, never
 * saved; the click runs immediately. ONLY classload behind a
 * {@code FabricLoader.isModLoaded("cloth-config")} check, like
 * {@link ClothConfigScreenFactory}.
 */
final class TriggerButtonEntry extends TooltipListEntry<Object> {

	/** Width of Cloth's control column, matching its stock entries. */
	private static final int CONTROL_WIDTH = 150;

	private final Button button;
	private final List<AbstractWidget> widgets;

	TriggerButtonEntry(Component fieldName, Component buttonLabel, Runnable action, Component tooltip) {
		super(fieldName, () -> Optional.ofNullable(tooltip).map(t -> new Component[]{t}));
		this.button = Button.builder(buttonLabel, b -> action.run())
				.bounds(0, 0, CONTROL_WIDTH, 20).build();
		this.widgets = List.of(button);
	}

	@Override
	public Object getValue() {
		return null;
	}

	@Override
	public Optional<Object> getDefaultValue() {
		return Optional.empty();
	}

	@Override
	public boolean isEdited() {
		return false; // never dirties the Save button
	}

	@Override
	public void render(GuiGraphics graphics, int index, int y, int x, int entryWidth, int entryHeight,
			int mouseX, int mouseY, boolean isHovered, float delta) {
		super.render(graphics, index, y, x, entryWidth, entryHeight, mouseX, mouseY, isHovered, delta);
		// Cloth's preferred color has no alpha channel; drawString needs one.
		graphics.drawString(Minecraft.getInstance().font, getDisplayedFieldName(),
				x, y + 6, 0xFF000000 | getPreferredTextColor());
		button.setX(x + entryWidth - CONTROL_WIDTH);
		button.setY(y);
		button.render(graphics, mouseX, mouseY, delta);
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return widgets;
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return widgets;
	}
}
