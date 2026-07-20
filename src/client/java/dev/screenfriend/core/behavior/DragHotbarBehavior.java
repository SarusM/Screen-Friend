package dev.screenfriend.core.behavior;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.core.Friend;
import dev.screenfriend.core.ScreenGeom;
import dev.screenfriend.hud.HudOffsets;
import dev.screenfriend.hud.OffsetElement;
import dev.screenfriend.core.Clock;
import org.joml.Vector2f;

/**
 * Grab the hotbar and haul it left or right along the bottom edge of the
 * screen (X offset only). It drifts back to center after the cooldown.
 */
public final class DragHotbarBehavior implements Behavior {

	private static final float WALK_SPEED = 1.6f;
	private static final float DRAG_SPEED = 1.1f;

	private enum Stage { GO_TO_HOTBAR, DRAG, DONE }

	private Stage stage = Stage.GO_TO_HOTBAR;
	private float targetOffsetX;
	private boolean pickedTarget;
	private int safetyTicks = 20 * 30;

	@Override
	public void tick(Friend friend) {
		safetyTicks--;
		float walkY = ScreenGeom.height() - 26; // just above the hotbar

		switch (stage) {
			case GO_TO_HOTBAR -> {
				Vector2f grab = ScreenGeom.barCenter(OffsetElement.HOTBAR);
				grab.x += HudOffsets.rendered(OffsetElement.HOTBAR).x;
				grab.y = walkY;
				if (friend.walkTowards(grab, WALK_SPEED, 6.0f)) {
					stage = Stage.DRAG;
				}
			}
			case DRAG -> {
				if (!pickedTarget) {
					targetOffsetX = (friend.random.nextBoolean() ? 1 : -1)
							* (ScreenGeom.width() / 4f
									+ friend.random.nextFloat() * ScreenGeom.width() / 4f);
					pickedTarget = true;
				}
				// The friend must be able to physically reach the destination:
				// it gets clamped to the screen, so an off-screen target would
				// pin it against the edge until the safety timer fires.
				float destX = Math.clamp(ScreenGeom.width() / 2f + targetOffsetX,
						24, ScreenGeom.width() - 24);
				boolean arrived = friend.walkTowards(new Vector2f(destX, walkY), DRAG_SPEED, 4.0f);
				float offsetX = friend.pos.x - ScreenGeom.width() / 2f;
				HudOffsets.drag(OffsetElement.HOTBAR, HudOffsets.Holder.FRIEND, offsetX, 0);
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
		HudOffsets.release(OffsetElement.HOTBAR, Clock.millis(), ConfigIO.get().hotbarReturnSeconds);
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
