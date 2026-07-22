package dev.screenfriend.core;

import dev.screenfriend.ScreenFriendClient;
import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.config.FriendConfig;
import dev.screenfriend.config.MobSpec;
import dev.screenfriend.core.behavior.Behavior;
import dev.screenfriend.core.behavior.IdleBehavior;
import dev.screenfriend.hud.HudOffsets;
import dev.screenfriend.screen.ItemTheftController;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Owns the scene: the list of friends currently living on the screen, built
 * from {@code config.mobs} (one friend per {@link MobSpec}). Pranks are
 * scene-wide — a single shared {@link MischiefScheduler} times them and at
 * most one friend pranks at a time, since the prank targets (HUD bars, the
 * hotbar, the open container) are global.
 */
public final class FriendManager {

	private static final List<Friend> friends = new ArrayList<>();
	private static final MischiefScheduler mischief = new MischiefScheduler();
	private static boolean active;

	private FriendManager() {
	}

	// ---- lifecycle ------------------------------------------------------

	public static boolean isActive() {
		return active && !friends.isEmpty();
	}

	/** All friends of the scene, in render order (empty while dismissed). */
	public static List<Friend> all() {
		return isActive() ? Collections.unmodifiableList(friends) : List.of();
	}

	/** The scene's first friend, or null — convenience for tests/tools. */
	public static Friend first() {
		return friends.isEmpty() ? null : friends.get(0);
	}

	public static void summon() {
		syncWithConfig();
		active = true;
	}

	public static void dismiss() {
		for (Friend friend : friends) {
			friend.setBehavior(new IdleBehavior(20));
		}
		active = false;
		HudOffsets.reset();
		ItemTheftController.abort();
	}

	/** Full reset on disconnect. */
	public static void reset() {
		dismiss();
		friends.clear();
		mischief.reset();
	}

	public static void toggle() {
		boolean nowActive = !isActive();
		if (nowActive) {
			summon();
		} else {
			dismiss();
		}
		// Persist the choice: the JOIN hook re-summons from config.enabled, so
		// a dismissal that stays runtime-only would come back on the next
		// world or server switch.
		FriendConfig config = ConfigIO.get();
		if (config.enabled != nowActive) {
			config.enabled = nowActive;
			ConfigIO.save(config);
		}
	}

	/**
	 * Rebuild the scene from {@code config.mobs}. Friends that survive keep
	 * their position and current behavior — their spec is swapped in place
	 * (the puppet notices a model/texture change by itself); extra friends
	 * are dropped, missing ones spawn spread across the screen.
	 */
	public static void syncWithConfig() {
		List<MobSpec> specs = ConfigIO.get().mobs;
		while (friends.size() > specs.size()) {
			Friend removed = friends.remove(friends.size() - 1);
			removed.setBehavior(new IdleBehavior(20)); // cancel() side effects
		}
		for (int i = 0; i < specs.size(); i++) {
			if (i < friends.size()) {
				friends.get(i).spec = specs.get(i);
			} else {
				float x = ScreenGeom.width() * (i + 1) / (specs.size() + 1f);
				float y = ScreenGeom.height() * (0.45f + 0.2f * (i % 2));
				friends.add(new Friend(specs.get(i), x, y));
			}
		}
	}

	// ---- simulation ------------------------------------------------------

	public static void tickAll(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null || !isActive()) {
			return;
		}
		consumeTriggeredEvent(minecraft);
		for (Friend friend : friends) {
			friend.tick(minecraft);
		}
	}

	static MischiefScheduler scheduler() {
		return mischief;
	}

	/** Push the next scheduled prank out (e.g. right after a rescue). */
	public static void backOffPranks(int seconds) {
		mischief.backOff(Clock.millis(), seconds);
	}

	/** True while any friend is running a prank (they're one-at-a-time). */
	public static boolean prankInProgress() {
		for (Friend friend : friends) {
			if (friend.behavior().isPrank()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Hand a pending hand-triggered event to the first friend that can do it
	 * (a ROOST goes to the scene's bat, not whoever ticks first). Events no
	 * friend could ever perform are dropped; situational ones stay pending
	 * until possible or expired.
	 */
	private static void consumeTriggeredEvent(Minecraft minecraft) {
		EventTrigger requested = EventTrigger.pending();
		if (requested == null) {
			return;
		}
		EventTrigger.tickExpiry();
		for (Friend friend : friends) {
			Behavior triggered = friend.buildTriggeredBehavior(requested, minecraft);
			if (triggered != null) {
				EventTrigger.clear();
				ScreenFriendClient.LOGGER.debug("Friend starts triggered event: {}", requested);
				friend.setBehavior(triggered);
				return;
			}
		}
		boolean impossible = switch (requested) {
			case SIT -> friends.stream().noneMatch(friend -> friend.puppet().canSit());
			case ROOST -> friends.stream().noneMatch(friend -> friend.puppet().canHang());
			default -> false; // situational (needs a screen, a free bar, …)
		};
		if (impossible) {
			EventTrigger.clear(); // no mob of this scene can ever do it
		}
	}

	/** Topmost friend under the mouse (later friends render on top). */
	public static Friend friendAt(double mouseX, double mouseY) {
		for (int i = friends.size() - 1; i >= 0; i--) {
			if (friends.get(i).isHit(mouseX, mouseY)) {
				return friends.get(i);
			}
		}
		return null;
	}
}
