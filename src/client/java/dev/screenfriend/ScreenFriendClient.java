package dev.screenfriend;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.core.FriendManager;
import dev.screenfriend.hud.HudSetup;
import dev.screenfriend.screen.FriendCustomizeScreen;
import dev.screenfriend.screen.ScreenHooks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ScreenFriendClient implements ClientModInitializer {
	public static final String MOD_ID = "screen_friend";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		ConfigIO.get();
		HudSetup.register();
		ScreenHooks.init();

		KeyMapping toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.screen_friend.toggle", GLFW.GLFW_KEY_G, KeyMapping.Category.MISC));
		KeyMapping customizeKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.screen_friend.customize", GLFW.GLFW_KEY_H, KeyMapping.Category.MISC));

		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			dev.screenfriend.render.ScreenParticles.tick();
			while (toggleKey.consumeClick()) {
				FriendManager.toggle();
			}
			while (customizeKey.consumeClick()) {
				if (minecraft.screen == null) {
					minecraft.setScreen(new FriendCustomizeScreen(null));
				}
			}
			FriendManager.tickAll(minecraft);
		});

		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			if (ConfigIO.get().enabled) {
				FriendManager.summon();
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) ->
				FriendManager.reset());

		// Debug level: at default log settings the mod writes nothing to the
		// player's log — only real failures surface, as warnings.
		LOGGER.debug("Screen Friend is watching your HUD.");
	}
}
