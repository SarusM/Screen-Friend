package dev.screenfriend.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loads/saves {@link FriendConfig} from {@code config/screen_friend.json}. */
public final class ConfigIO {
	private static final Logger LOGGER = LoggerFactory.getLogger("screen_friend");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static FriendConfig instance;

	private ConfigIO() {
	}

	public static FriendConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("screen_friend.json");
	}

	private static FriendConfig load() {
		Path path = path();
		if (Files.exists(path)) {
			try {
				FriendConfig config = GSON.fromJson(Files.readString(path), FriendConfig.class);
				if (config != null) {
					config.sanitize();
					return config;
				}
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, using defaults", path, e);
			}
		}
		FriendConfig config = new FriendConfig();
		config.sanitize(); // fills derived defaults (e.g. the initial scene)
		save(config);
		return config;
	}

	public static void save(FriendConfig config) {
		try {
			Files.createDirectories(path().getParent());
			Files.writeString(path(), GSON.toJson(config));
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", path(), e);
		}
	}
}
