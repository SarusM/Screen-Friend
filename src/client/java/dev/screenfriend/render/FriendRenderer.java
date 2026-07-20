package dev.screenfriend.render;

import dev.screenfriend.core.Friend;
import dev.screenfriend.core.FriendManager;
import dev.screenfriend.core.Clock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws every friend of the scene (and whatever they carry) at their
 * interpolated screen positions. Uses the same deferred entity-in-GUI path as
 * the vanilla inventory player preview: extract an {@link EntityRenderState}
 * from the dummy entity, then {@link GuiGraphics#submitEntityRenderState}.
 */
public final class FriendRenderer {

	private FriendRenderer() {
	}

	public static void render(GuiGraphics graphics, float partialTick) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		ScreenParticles.render(graphics, partialTick);
		for (Friend friend : FriendManager.all()) {
			renderFriend(graphics, minecraft, friend, partialTick);
		}
	}

	private static void renderFriend(GuiGraphics graphics, Minecraft minecraft,
			Friend friend, float partialTick) {
		LivingEntity entity = friend.puppet().get();
		if (entity == null) {
			return;
		}

		float x = friend.renderX(partialTick);
		float y = friend.renderY(partialTick);
		float size = friend.spec.scale;

		EntityRenderer<? super LivingEntity, ?> renderer =
				minecraft.getEntityRenderDispatcher().getRenderer(entity);
		EntityRenderState state = renderer.createRenderState(entity, partialTick);
		// createRenderState bakes in the world light at the puppet's block
		// position, so at night the friend goes dark. Force full-bright, exactly
		// as the vanilla inventory preview does (InventoryScreen), so the friend
		// reads clearly on the HUD at any time of day.
		state.lightCoords = LightTexture.FULL_BRIGHT;
		// Tag it as a puppet (so GuiEntityRendererMixin keeps its walk cycle
		// alive under EMF, which otherwise freezes the legs of any GUI-drawn
		// mob) and drop the ground shadow the extractor bakes in now that the
		// puppet stands next to the player.
		dev.screenfriend.compat.ScreenFriendRenderState.markPuppet(state);
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0f + friend.renderYaw(partialTick);
			if (friend.puppet().isHanging()) {
				// The bat's resting keyframes pitch the body 180° (upside
				// down), which also swaps front and back — counter-rotate so
				// the roosting bat shows its face, not its back.
				living.bodyRot += 180.0f;
			}
			living.yRot = 0.0f; // head aligned with body
			living.xRot = 0.0f;
			// Normalize so scale means "pixels per block" regardless of age/size modifiers.
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0f;
		}
		// Seating a biped: the model has no sitting animation, so the legs are
		// folded by HumanoidModelMixin and the model lowered onto the ground
		// line — both off this one blend, so they move as a single motion.
		// Bipeds only: a tamable folds itself in place, and dropping one would
		// move it down the screen for nothing.
		if (state instanceof HumanoidRenderState) {
			float sitBlend = friend.sitBlend(partialTick);
			if (sitBlend > 0.0f) {
				if (!friend.puppet().usesPackModel()) {
					((dev.screenfriend.compat.ScreenFriendRenderState) state)
							.screenFriend$setSitBlend(sitBlend);
				}
				y += friend.sitOffset(partialTick);
			}
		}

		// Region the entity is centered in. Deliberately roomy: models
		// overhang every box we can query — spider legs and phantom wings go
		// wide, the dolphin's tail and nose overshoot its stubby collision
		// box, squid tentacles trail BELOW the feet line — and a tight
		// region scissors them off. Feet stay on (x, y): the box center
		// sits half the model height above the feet line.
		int x0 = Math.round(x - size * 2.5f);
		int y0 = Math.round(y - size * 2.5f);
		int x1 = Math.round(x + size * 2.5f);
		int y1 = Math.round(y + size * 1.5f);

		// Same orientation the inventory preview uses: flip 180° around Z,
		// slight downward camera tilt so the model reads as standing on the HUD.
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		Quaternionf cameraTilt = new Quaternionf().rotateX((float) Math.toRadians(-10.0f));
		rotation.mul(cameraTilt);

		// Normalize by the VISUAL extents, not the collision box: renderers of
		// mobs that draw far outside it (dragon) override their culling box,
		// and the width weighting covers mobs whose model simply overhangs
		// (phantom wings, spider legs) without an override.
		net.minecraft.world.phys.AABB cullBox =
				((dev.screenfriend.mixin.EntityRendererAccessor) renderer)
						.screenFriend$getBoundingBoxForCulling(entity);
		float visualHeight = Math.max(state.boundingBoxHeight, (float) cullBox.getYsize());
		float visualWidth = Math.max(state.boundingBoxWidth,
				(float) Math.max(cullBox.getXsize(), cullBox.getZsize()));
		float pixelsPerBlock = size / Math.max(0.1f,
				Math.max(visualHeight, visualWidth * 0.75f));
		// The destination box is integer-quantized, which used to snap the
		// friend to whole GUI pixels each frame and made 20 TPS movement
		// visibly jerky. Anchor the model sub-pixel by pushing the fractional
		// remainder into the translation, which lives in pre-rotation block
		// units (+x = screen right, +y = screen down).
		float subpixelX = (x - (x0 + x1) / 2.0f) / pixelsPerBlock;
		float subpixelY = (y - size * 0.5f - (y0 + y1) / 2.0f) / pixelsPerBlock;
		Vector3f translation = new Vector3f(subpixelX,
				state.boundingBoxHeight / 2.0f + subpixelY, 0.0f);

		graphics.submitEntityRenderState(state, pixelsPerBlock, translation, rotation, cameraTilt, x0, y0, x1, y1);

		renderCarriedItem(graphics, friend, x, y, size);
	}

	private static void renderCarriedItem(GuiGraphics graphics, Friend friend, float x, float y, float size) {
		if (friend.carried.isEmpty()) {
			return;
		}
		// Held out beside the model, bobbing gently in real time.
		float bob = (float) Math.sin(Clock.millis() / 180.0) * 2.0f;
		int itemX = Math.round(x + size * 0.45f - 8);
		int itemY = Math.round(y - size * 0.75f + bob - 8);
		graphics.renderItem(friend.carried, itemX, itemY);
		graphics.renderItemDecorations(Minecraft.getInstance().font, friend.carried, itemX, itemY);
	}

	/** Hit test for the carried item (rescue clicks). */
	public static boolean isCarriedItemHit(Friend friend, double mouseX, double mouseY) {
		if (friend.carried.isEmpty()) {
			return false;
		}
		float size = friend.spec.scale;
		float itemX = friend.pos.x + size * 0.45f - 8;
		float itemY = friend.pos.y - size * 0.75f - 8;
		return mouseX >= itemX - 2 && mouseX <= itemX + 18 && mouseY >= itemY - 4 && mouseY <= itemY + 18;
	}
}
