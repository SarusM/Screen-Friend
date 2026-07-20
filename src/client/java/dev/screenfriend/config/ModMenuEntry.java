package dev.screenfriend.config;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.screenfriend.screen.FriendCustomizeScreen;

/**
 * ModMenu entrypoint (only ever loaded by ModMenu itself). Opens the
 * customization panel — which needs no Cloth Config; the panel offers a
 * "More settings" button into the Cloth screen when that mod is present.
 */
public class ModMenuEntry implements ModMenuApi {

	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return FriendCustomizeScreen::new;
	}
}
