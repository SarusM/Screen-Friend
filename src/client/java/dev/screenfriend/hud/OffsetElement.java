package dev.screenfriend.hud;

import dev.screenfriend.config.FriendConfig;

/** Vanilla HUD pieces the friend is allowed to displace. */
public enum OffsetElement {
	HEARTS,
	FOOD,
	ARMOR,
	/** X-only by construction: the hotbar slides along the bottom edge. */
	HOTBAR;

	public boolean enabledIn(FriendConfig config) {
		return this == HOTBAR ? config.canDragHotbar : config.canMoveHudBars;
	}
}
