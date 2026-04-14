package top.syshub.justEnoughSkins;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.toml.TomlFormat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static top.syshub.justEnoughSkins.JustEnoughSkins.logger;

public final class Config {
    private final Path configPath;
    private CommentedFileConfig config;

    public Config(Path dataDirectory) {
        this.configPath = dataDirectory.resolve("config.toml");
    }

    public void init() throws IOException {
        Files.createDirectories(configPath.getParent());

        this.config = CommentedFileConfig.builder(configPath, TomlFormat.instance()).autosave().sync().build();
        this.config.load();

        if (!config.contains("Debug")) config.set("Debug", false);
        if (!config.contains("MineSkinApi")) config.set("MineSkinApi", "https://api.mineskin.org");
        if (!config.contains("ApiKey")) config.set("ApiKey", "");
        if (!config.contains("WaitingTime")) config.set("WaitingTime", 3.0);
        if (!config.contains("Cape")) config.set("Cape", "");
        if (!config.contains("AllowedSchemes")) config.set("AllowedSchemes", List.of("https"));
        if (!config.contains("AllowedDomains")) config.set("AllowedDomains", List.of());

        config.save();
    }

    public boolean isDebug() {
        return config.getOrElse("Debug", false);
    }

    public String getMineSkinApi() {
        return config.getOrElse("MineSkinApi", "https://api.mineskin.org");
    }

    public String getApiKey() {
        return config.getOrElse("ApiKey", "");
    }

    public boolean hasCape() {
        return !config.getOrElse("Cape", "").isEmpty();
    }

    public String getCape() {
        return config.getOrElse("Cape", "");
    }

    public boolean shouldTimeout() {
        return getWaitingTime() > 0;
    }

    public double getWaitingTime() {
        Number waitingTime = config.getOrElse("WaitingTime", 3.0);
        return waitingTime.doubleValue();
    }

    public List<String> getAllowedSchemes() {
        return config.getOrElse("AllowedSchemes", List.of("https"));
    }

    public List<String> getAllowedDomains() {
        return config.getOrElse("AllowedDomains", List.of());
    }

    public void reload() {
        config.load();
    }

    public void check() {
        if (config.getOrElse("ApiKey", "").isEmpty()) {
            logger.warn("ApiKey is empty, request rate will be limited! Please go to https://account.mineskin.org/ to get an ApiKey.");
        }
        if (!config.getOrElse("Cape", "").isEmpty()) {
            logger.info("Cape is set, please confirm you have set up an Apikey that supports Cape!");
        }
    }
}
