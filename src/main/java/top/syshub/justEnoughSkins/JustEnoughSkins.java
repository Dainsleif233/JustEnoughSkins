package top.syshub.justEnoughSkins;

import com.google.inject.Inject;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyReloadEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.util.GameProfile;
import org.slf4j.Logger;
import top.syshub.justEnoughSkins.Handler.GameProfileRequestHandler;

import java.nio.file.Path;
import java.security.PublicKey;
import java.util.Set;
import java.util.stream.Collectors;

public class JustEnoughSkins {

    @Inject
    public static ProxyServer server;

    @Inject
    public static Logger logger;

    public static Config config;

    public static Set<PublicKey> publicKeys;

    @Inject
    @DataDirectory
    private Path dataDirectory;

    private boolean initialized = false;

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        try {
            config = new Config(dataDirectory);
            config.init();
            config.check();

            publicKeys = Utils.getPublicKeys();
            logger.info("Loaded {} public key(s)", publicKeys.size());

            initialized = true;
            logger.info("JustEnoughSkins loaded!");
        } catch (Exception e) {
            logger.error("Failed to init!", e);
        }
    }

    @Subscribe
    public void onGameProfileRequest(GameProfileRequestEvent event) {
        if (!initialized) return;
        GameProfile originProfile = event.getGameProfile();
        logger.debug("GameProfileRequest received: {}:{}", event.getUsername(), originProfile.getId().toString());
        GameProfileRequestHandler handler = new GameProfileRequestHandler(originProfile, dataDirectory);
        handler.sign();
        if (handler.status == GameProfileRequestHandler.Status.SUCCESS) {
            event.setGameProfile(new GameProfile(
                    originProfile.getId(),
                    originProfile.getName(),
                    originProfile.getProperties().stream()
                            .filter(p -> !p.getName().equals("textures"))
                            .collect(Collectors.toList())
            ).addProperty(handler.resultProfile));
        }
    }

    @Subscribe
    public void onProxyReload(ProxyReloadEvent event) {
        if (!initialized) return;
        config.reload();
        logger.info("GameProfileRequest reloaded!");
    }
}
