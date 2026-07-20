package dev.screenfriend.core.behavior;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import dev.screenfriend.mixin.AbstractContainerScreenAccessor;
import dev.screenfriend.screen.ItemTheftController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2f;

/**
 * Steal a random player-inventory stack while a container screen is open:
 * walk to the slot, visually pull the item out, carry it to the nearest
 * screen edge and REALLY throw it (vanilla Ctrl+Q click). A click on the
 * friend or the carried item before the edge returns the item (nothing real
 * ever moved) and the friend flees.
 */
public final class StealItemBehavior implements Behavior {

	private static final float WALK_SPEED = 1.8f;
	private static final float CARRY_SPEED = 1.4f;

	private enum Stage { GO_TO_SLOT, GRAB, CARRY, DONE }

	private final AbstractContainerScreen<?> screen;
	private final Slot slot;
	private Stage stage = Stage.GO_TO_SLOT;
	private int grabTicks = 6;
	private Vector2f edge;
	private int safetyTicks = 20 * 40;

	private StealItemBehavior(AbstractContainerScreen<?> screen, Slot slot) {
		this.screen = screen;
		this.slot = slot;
	}

	public static StealItemBehavior tryCreate(Minecraft minecraft, Friend thief) {
		if (!(minecraft.screen instanceof AbstractContainerScreen<?> containerScreen)) {
			return null;
		}
		Slot slot = ItemTheftController.pickSlot(containerScreen, thief.random);
		return slot == null ? null : new StealItemBehavior(containerScreen, slot);
	}

	@Override
	public void tick(Friend friend) {
		safetyTicks--;
		if (safetyTicks <= 0) {
			abort(friend);
			return;
		}

		// The screen closed or the stack changed under us → the plan is off.
		if (stage != Stage.GO_TO_SLOT && stage != Stage.DONE && !ItemTheftController.stillValid()) {
			abort(friend);
			return;
		}
		if (stage == Stage.GO_TO_SLOT && Minecraft.getInstance().screen != screen) {
			stage = Stage.DONE;
			return;
		}

		switch (stage) {
			case GO_TO_SLOT -> {
				if (friend.walkTowards(slotCenter(), WALK_SPEED, 5.0f)) {
					if (!slot.hasItem()) { // grabbed away in the meantime
						stage = Stage.DONE;
						return;
					}
					ItemTheftController.grab(screen, slot);
					friend.carried = ItemTheftController.snapshot().copy();
					stage = Stage.GRAB;
				}
			}
			case GRAB -> {
				friend.stop();
				if (--grabTicks <= 0) {
					edge = ScreenGeom.nearestEdgePoint(friend.pos);
					stage = Stage.CARRY;
				}
			}
			case CARRY -> {
				if (friend.walkTowards(edge, CARRY_SPEED, 3.0f)) {
					ItemTheftController.throwOut();
					friend.carried = ItemStack.EMPTY;
					stage = Stage.DONE;
				}
			}
			case DONE -> {
			}
		}
	}

	private Vector2f slotCenter() {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) screen;
		return new Vector2f(
				accessor.screenFriend$getLeftPos() + slot.x + 8,
				accessor.screenFriend$getTopPos() + slot.y + 8);
	}

	private void abort(Friend friend) {
		ItemTheftController.abort();
		friend.carried = ItemStack.EMPTY;
		stage = Stage.DONE;
	}

	@Override
	public boolean isDone() {
		return stage == Stage.DONE;
	}

	@Override
	public void cancel(Friend friend) {
		if (stage == Stage.GRAB || stage == Stage.CARRY) {
			ItemTheftController.abort();
			friend.carried = ItemStack.EMPTY;
		}
		stage = Stage.DONE;
	}

	@Override
	public boolean allowsOffscreen() {
		return stage == Stage.CARRY;
	}

	@Override
	public boolean isPrank() {
		return true;
	}
}
