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
    private static final ExecutorService PROFILE_SIGNER = Executors.newVirtualThreadPerTaskExecutor();

    public static Logger logger;

    public static Config config;

    public static Set<PublicKey> publicKeys;

    @Inject
    private Logger _logger;

    @Inject
    @DataDirectory
    private Path dataDirectory;

    private boolean initialized = false;

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        try {
            logger = _logger;

            config = new Config(dataDirectory);
            config.init();
            config.check();

            publicKeys = Utils.getPublicKeys();
            logger.info("Loaded {} public key(s).", publicKeys.size());

            initialized = true;
            logger.info("JustEnoughSkins loaded!");
        } catch (final Exception e) {
            logger.error("Failed to init!", e);
        }
    }

    @Subscribe
    public void onGameProfileRequest(GameProfileRequestEvent event) {
        if (!initialized) return;
        GameProfile originProfile = event.getGameProfile();
        Utils.debug("onGameProfileRequest: received. Name: {}, UUID:{}.", event.getUsername(), originProfile.getId().toString());
        GameProfileRequestHandler handler = new GameProfileRequestHandler(originProfile, dataDirectory);

        if (config.shouldTimeout()) {
            PROFILE_SIGNER.execute(handler::sign);
            if (waitForProfileSign(handler))
                applySignedProfile(event, originProfile, handler);
        } else {
            long startTime = System.currentTimeMillis();
            handler.sign();
            long endTime = System.currentTimeMillis();
            Utils.debug("onGameProfileRequest: signed. Status: {}, cost: {} ms.", handler.status, (endTime - startTime));
            applySignedProfile(event, originProfile, handler);
        }
    }

    private boolean waitForProfileSign(GameProfileRequestHandler handler) {
        long deadline = System.nanoTime() + (long) (config.getWaitingTime() * TimeUnit.SECONDS.toNanos(1));
        while (handler.status == GameProfileRequestHandler.Status.PENDING && System.nanoTime() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        if (handler.status == GameProfileRequestHandler.Status.PENDING)
            logger.warn("Profile sign timeout! Switch to background running.");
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
            Utils.debug("ApplySignedProfile: success.");
        }
        Utils.debug("ApplySignedProfile: ended.");
    }

    @Subscribe
    public void onProxyReload(ProxyReloadEvent event) {
        if (!initialized) return;
        config.reload();
        logger.info("GameProfileRequest reloaded!");
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (!initialized) return;
        PROFILE_SIGNER.shutdownNow();
        GameProfileRequestHandler.shutdownCacheWriter();
    }
}
