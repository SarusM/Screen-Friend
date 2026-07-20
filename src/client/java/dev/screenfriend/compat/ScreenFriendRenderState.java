package dev.screenfriend.compat;

import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * Duck interface mixed into every
 * {@link net.minecraft.client.renderer.entity.state.EntityRenderState}, flagging
 * the states that belong to a Screen Friend puppet.
 *
 * <p>The deferred GUI entity pipeline hands the render state to
 * {@code GuiEntityRenderer.renderToTexture} long after we created it, with no
 * back-reference to the entity — so we carry the "this is one of ours" bit on
 * the state itself. {@code GuiEntityRendererMixin} reads it to keep the puppet's
 * walk cycle alive under model-replacement mods (EMF); see {@link EmfCompat}.
 */
public interface ScreenFriendRenderState {

	void screenFriend$setScreenFriendPuppet(boolean value);

	boolean screenFriend$isScreenFriendPuppet();

	/** How far into the seated pose this friend is: 0 standing, 1 seated. */
	void screenFriend$setSitBlend(float value);

	float screenFriend$sitBlend();

	/**
	 * Flag a freshly-extracted render state as a puppet's, and strip the two
	 * things a world entity carries that a HUD friend must not.
	 *
	 * <p>The <b>ground shadow</b>: the puppet stands next to the player (so
	 * [EMF] doesn't LOD its animation), so the render extractor finds ground
	 * beneath it and bakes a drop shadow in — but a friend drawn on the HUD
	 * isn't standing on anything, so that shadow reads as a stray blob.
	 *
	 * <p>The <b>name tag</b>: puppets are named to trigger resource packs'
	 * {@code name.N=…} variant rules, and that name would otherwise float above
	 * the friend as a label.
	 *
	 * <p>Both the HUD draw and the customization preview route their states
	 * through here. Call after extraction, once the state is populated.
	 */
	static void markPuppet(EntityRenderState state) {
		((ScreenFriendRenderState) state).screenFriend$setScreenFriendPuppet(true);
		state.shadowPieces.clear();
		state.shadowRadius = 0.0f;
		state.nameTag = null;
	}
}
