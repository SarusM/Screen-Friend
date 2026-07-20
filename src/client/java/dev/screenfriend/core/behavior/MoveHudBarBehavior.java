package dev.screenfriend.core.behavior;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import dev.screenfriend.hud.HudOffsets;
import dev.screenfriend.hud.OffsetElement;
import dev.screenfriend.core.Clock;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.List;

/**
 * Walk to a status bar (hearts/food/armor), grab it, drag it to a random
 * spot, drop it there. The bar's offset follows the friend every tick during
 * the drag; {@link HudOffsets} slides it home after the configured cooldown.
 */
public final class MoveHudBarBehavior implements Behavior {

	private static final float WALK_SPEED = 1.6f;
	private static final float DRAG_SPEED = 1.2f;

	private enum Stage { GO_TO_BAR, DRAG, DONE }

	private final OffsetElement element;
	private final Vector2f destination = new Vector2f();
	private Stage stage = Stage.GO_TO_BAR;
	private int safetyTicks = 20 * 30;

	private MoveHudBarBehavior(Friend friend, OffsetElement element) {
		this.element = element;
		destination.set(
				60 + friend.random.nextFloat() * (ScreenGeom.width() - 120),
				40 + friend.random.nextFloat() * (ScreenGeom.height() - 100));
	}

	/** Pick a movable bar that is not already being held; null if none. */
	public static MoveHudBarBehavior tryCreate(Friend friend) {
		List<OffsetElement> candidates = new ArrayList<>(3);
		for (OffsetElement element : new OffsetElement[]{
				OffsetElement.HEARTS, OffsetElement.FOOD, OffsetElement.ARMOR}) {
			if (HudOffsets.holder(element) == HudOffsets.Holder.NONE) {
				candidates.add(element);
			}
		}
		if (candidates.isEmpty()) {
			return null;
		}
		OffsetElement pick = candidates.get(friend.random.nextInt(candidates.size()));
		return new MoveHudBarBehavior(friend, pick);
	}

	@Override
	public void tick(Friend friend) {
		safetyTicks--;
		switch (stage) {
			case GO_TO_BAR -> {
				Vector2f grabPoint = ScreenGeom.barCenter(element)
						.add(HudOffsets.rendered(element));
				if (friend.walkTowards(grabPoint, WALK_SPEED, 6.0f)) {
					stage = Stage.DRAG;
				}
			}
			case DRAG -> {
				boolean arrived = friend.walkTowards(destination, DRAG_SPEED, 4.0f);
				// The bar hangs from the friend: offset = friend - vanilla anchor.
				Vector2f offset = new Vector2f(friend.pos).sub(ScreenGeom.barCenter(element));
				HudOffsets.drag(element, HudOffsets.Holder.FRIEND, offset.x, offset.y);
				if (arrived) {
					release();
					stage = Stage.DONE;
				}
			}
			case DONE -> {
			}
		}
		if (safetyTicks <= 0 && stage != Stage.DONE) {
			release();
			stage = Stage.DONE;
		}
	}

	private void release() {
		HudOffsets.release(element, Clock.millis(), ConfigIO.get().hudReturnSeconds);
	}

	@Override
	public boolean isDone() {
		return stage == Stage.DONE;
	}

	@Override
	public void cancel(Friend friend) {
		if (stage == Stage.DRAG) {
			release();
		}
	}

	@Override
	public boolean isPrank() {
		return true;
	}
}
