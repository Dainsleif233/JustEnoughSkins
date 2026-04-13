package top.syshub.justEnoughSkins;

import com.google.inject.Inject;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyReloadEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.util.GameProfile;
import org.slf4j.Logger;
import top.syshub.justEnoughSkins.Handler.GameProfileRequestHandler;

import java.nio.file.Path;
import java.security.PublicKey;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class JustEnoughSkins {
    private static final ExecutorService PROFILE_SIGNER = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "JustEnoughSkins Profile Signer");
        thread.setDaemon(true);
        return thread;
    });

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

        if (config.shouldTimeout()) {
            PROFILE_SIGNER.execute(handler::sign);
            if (waitForProfileSign(handler))
                applySignedProfile(event, originProfile, handler);
        } else {
            handler.sign();
            applySignedProfile(event, originProfile, handler);
        }
    }

    private boolean waitForProfileSign(GameProfileRequestHandler handler) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(config.getWaitingTime());
        while (handler.status == GameProfileRequestHandler.Status.PENDING && System.nanoTime() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return handler.status != GameProfileRequestHandler.Status.PENDING;
    }

    private void applySignedProfile(GameProfileRequestEvent event, GameProfile originProfile, GameProfileRequestHandler handler) {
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

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        PROFILE_SIGNER.shutdownNow();
        GameProfileRequestHandler.shutdownCacheWriter();
    }
}
