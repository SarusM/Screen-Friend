package dev.screenfriend.hud;

import dev.screenfriend.config.ConfigIO;
import org.joml.Vector2f;

import java.util.EnumMap;
import java.util.Map;

/**
 * Owns the displacement of every vanilla HUD element the friend can move.
 *
 * <p>Offsets ease in real time (not per tick) so bars glide smoothly at any
 * framerate. The friend re-targets an offset every tick while dragging; once
 * released, the offset holds for the configured cooldown and then slides home.
 * All values are in GUI-scaled units. Offset (0,0) means 100% vanilla
 * rendering (the mixins take a fast no-op path).
 */
public final class HudOffsets {

	public enum Holder {
		NONE, FRIEND, PLAYER
	}

	public static final class Offset {
		final Vector2f current = new Vector2f();
		final Vector2f target = new Vector2f();
		long holdUntilMillis;
		Holder holder = Holder.NONE;

		public boolean isZero() {
			return current.lengthSquared() < 0.01f && target.lengthSquared() < 0.01f;
		}
	}

	private static final Map<OffsetElement, Offset> OFFSETS = new EnumMap<>(OffsetElement.class);
	private static long lastUpdateMillis;

	static {
		for (OffsetElement element : OffsetElement.values()) {
			OFFSETS.put(element, new Offset());
		}
	}

	private HudOffsets() {
	}

	/** Ease all offsets toward their targets. Call once per frame before any offset is read. */
	public static void update(long nowMillis) {
		float dt = Math.min((nowMillis - lastUpdateMillis) / 1000.0f, 0.1f);
		lastUpdateMillis = nowMillis;
		// Exponential ease: fast when far, settles gently. ~90% of the way in ~0.4s.
		float alpha = 1.0f - (float) Math.exp(-dt * 6.0);

		for (Map.Entry<OffsetElement, Offset> entry : OFFSETS.entrySet()) {
			Offset offset = entry.getValue();

			if (!entry.getKey().enabledIn(ConfigIO.get())) {
				offset.target.set(0, 0); // ability switched off: everything glides home
				offset.holder = Holder.NONE;
			} else if (offset.holder == Holder.NONE && nowMillis >= offset.holdUntilMillis) {
				offset.target.set(0, 0);
			}

			offset.current.lerp(offset.target, alpha);
			if (offset.current.distanceSquared(offset.target) < 0.01f) {
				offset.current.set(offset.target);
			}
		}
	}

	public static Offset get(OffsetElement element) {
		return OFFSETS.get(element);
	}

	/** The value the render mixins apply. */
	public static Vector2f rendered(OffsetElement element) {
		return OFFSETS.get(element).current;
	}

	public static Vector2f target(OffsetElement element) {
		return OFFSETS.get(element).target;
	}

	/** Friend (or player) takes hold: the offset follows {@code x,y} until released. */
	public static void drag(OffsetElement element, Holder holder, float x, float y) {
		Offset offset = OFFSETS.get(element);
		offset.holder = holder;
		if (element == OffsetElement.HOTBAR) {
			y = 0; // hotbar never leaves the bottom edge
		}
		offset.target.set(x, y);
	}

	/** Release the hold and start the return-home cooldown. */
	public static void release(OffsetElement element, long nowMillis, int holdSeconds) {
		Offset offset = OFFSETS.get(element);
		offset.holder = Holder.NONE;
		offset.holdUntilMillis = nowMillis + holdSeconds * 1000L;
	}

	public static Holder holder(OffsetElement element) {
		return OFFSETS.get(element).holder;
	}

	/** Instantly zero everything (disconnect, dismiss). */
	public static void reset() {
		for (Offset offset : OFFSETS.values()) {
			offset.current.set(0, 0);
			offset.target.set(0, 0);
			offset.holder = Holder.NONE;
			offset.holdUntilMillis = 0;
		}
	}
}
