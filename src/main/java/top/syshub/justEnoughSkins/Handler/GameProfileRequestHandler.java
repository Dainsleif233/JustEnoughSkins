package top.syshub.justEnoughSkins.Handler;

import com.velocitypowered.api.util.GameProfile;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import top.syshub.justEnoughSkins.Utils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.*;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static top.syshub.justEnoughSkins.JustEnoughSkins.config;
import static top.syshub.justEnoughSkins.JustEnoughSkins.logger;
import static top.syshub.justEnoughSkins.JustEnoughSkins.publicKeys;

public class GameProfileRequestHandler {
    private static final ExecutorService CACHE_WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "JustEnoughSkins Cache Writer");
        thread.setDaemon(true);
        return thread;
    });

    private final GameProfile originProfile;
    private final Path dataDirectory;
    private String originUrl;
    private String cacheKey;

    public volatile Status status;
    public volatile GameProfile.Property resultProfile;

    public GameProfileRequestHandler(GameProfile originProfile, Path dataDirectory) {
        this.originProfile = originProfile;
        this.dataDirectory = dataDirectory;
        this.status = Status.PENDING;
    }

    public void sign() {
        GameProfile.Property textures =  this.originProfile.getProperties().stream().filter(property -> property.getName().equals("textures")).findFirst().orElse(null);
        if (textures == null || textures.getValue() == null) {
            this.status = Status.FAIL;
            Utils.debug("sign: textures or value is null.");
            return;
        }
        if (validate(textures)) {
            this.resultProfile = textures;
            this.status = Status.SUCCESS;
            return;
        }
        if (this.originUrl == null) {
            this.status = Status.FAIL;
            Utils.debug("sign: originUrl is null.");
            return;
        }
        if (!isAllowedUrl(this.originUrl)) {
            this.status = Status.FAIL;
            logger.warn("Url is not allowed: {}", this.originUrl);
            return;
        }
        GameProfile.Property cache = getCache();
        if (cache != null) {
            this.resultProfile = cache;
            this.status = Status.SUCCESS;
            return;
        }
        GameProfile.Property signedProperty = signByMojang(this.originUrl);
        if (signedProperty != null) {
            this.resultProfile = signedProperty;
            this.status = Status.SUCCESS;
            return;
        }
        Utils.debug("sign: try to sign with base64.");
        signedProperty = signByMojang(getSkinBase64(this.originUrl));
        if (signedProperty != null) {
            this.resultProfile = signedProperty;
            this.status = Status.SUCCESS;
            return;
        }
        this.status = Status.FAIL;
        Utils.debug("sign: failed.");
    }

    private static boolean isAllowedUrl(String url) {
        List<String> schemes = config.getAllowedSchemes();
        List<String> domains = config.getAllowedDomains();
        
        final URI uri;
        try {
            uri = URI.create(url);
        } catch (final IllegalArgumentException ignored) {
            return false;
        }

        return schemes.contains(uri.getScheme()) && domains.contains(uri.getHost());
    }

    private static String getSkinBase64(String urlStr) {
        HttpURLConnection connection;
        try {
            URL url = URI.create(urlStr).toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
        } catch (final IOException e) {
            logger.error("Build URL failed: {}", urlStr, e);
            return null;
        }
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("User-Agent", Utils.USER_AGENT);

        try (
                InputStream inputStream = connection.getInputStream();
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream()
        ) {
            String mimeType = connection.getContentType();
            if (mimeType == null || !mimeType.startsWith("image/")) {
                logger.error("Content-Type is not image: {}", mimeType);
                return null;
            }

            byte[] buffer = new byte[4096];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }

            byte[] imageBytes = outputStream.toByteArray();
            String base64 = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(imageBytes);
            Utils.debug("getSkinBase64: {}", base64);
            return base64;
        } catch (final IOException e) {
            logger.error("Read skin failed: {}", urlStr, e);
            return null;
        } finally {
            connection.disconnect();
        }
    }

    private GameProfile.Property signByMojang(String url) {
        if (url == null) return null;
        try {
            JSONObject requestBody = new JSONObject();
            requestBody.put("name", this.cacheKey);
            requestBody.put("url", url);
            if (config.hasCape()) requestBody.put("cape", config.getCape());

            HttpRequest request = HttpRequest.newBuilder(URI.create(config.getMineSkinApi() + "/v2/generate"))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey())
                    .header("User-Agent", Utils.USER_AGENT)
                    .build();

            HttpResponse<byte[]> response = Utils.CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                try (Reader reader = Utils.readResponse(response, true)) {
                    JSONObject errorJson = new JSONObject(new JSONTokener(reader));
                    errorJson.getJSONArray("errors").forEach(o -> {
                        JSONObject error = (JSONObject) o;
                        logger.error("Api error: {}", error.getString("message"));
                    });
                    errorJson.getJSONArray("warnings").forEach(o -> {
                        JSONObject warning = (JSONObject) o;
                        logger.warn("Api warning: {}", warning.getString("message"));
                    });
                }
                throw new IOException("HTTP " + response.statusCode());
            }

            JSONObject respJson;
            try (Reader reader = Utils.readResponse(response, false)) {
                respJson = new JSONObject(new JSONTokener(reader));
                Utils.debug("signByMojang: response: {}", respJson);
            }
            JSONObject dataJson = respJson.getJSONObject("skin").getJSONObject("texture").getJSONObject("data");
            saveCache(dataJson);
            return new GameProfile.Property(
                    "textures",
                    dataJson.getString("value"),
                    dataJson.getString("signature")
            );
        } catch (final IOException | InterruptedException | JSONException e) {
            logger.error("Failed to sign by Mojang API", e);
        }
        return null;
    }

    private void saveCache(JSONObject dataJson) {
        Path cachePath = this.dataDirectory.resolve("cache").resolve(this.cacheKey);
        String cacheContent = dataJson.toString(2);
        CACHE_WRITER.execute(() -> {
            try {
                Files.createDirectories(cachePath.getParent());
                Files.writeString(cachePath, cacheContent);
            } catch (final IOException e) {
                logger.error("Failed to save cache", e);
            }
        });
    }

    public static void shutdownCacheWriter() {
        CACHE_WRITER.shutdown();
        try {
            if (!CACHE_WRITER.awaitTermination(2, TimeUnit.SECONDS))
                CACHE_WRITER.shutdownNow();
        } catch (InterruptedException e) {
            CACHE_WRITER.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private GameProfile.Property getCache() {
        this.cacheKey = Utils.xxh3(this.originUrl);
        Utils.debug("getCache: cacheKey: {}.", this.cacheKey);
        Path cachePath = this.dataDirectory.resolve("cache").resolve(this.cacheKey);
        if (Files.exists(cachePath)) {
            try {
                JSONObject cacheJson = new JSONObject(Files.readString(cachePath));
                return new GameProfile.Property("textures", cacheJson.getString("value"), cacheJson.getString("signature"));
            } catch (final IOException | JSONException ignored) {
                return null;
            }
        }
        return null;
    }

    private boolean validate(GameProfile.Property textures) {
        try {
            JSONObject value = new JSONObject(new String(Base64.getDecoder().decode(textures.getValue()), StandardCharsets.UTF_8));
            String signature = textures.getSignature();

            this.originUrl = value.getJSONObject("textures").getJSONObject("SKIN").getString("url");
            Utils.debug("validate: originUrl: {}.", this.originUrl);

            return validateUrl(this.originUrl) && validateSign(textures.getValue(), signature);
        } catch (final IllegalArgumentException | JSONException ignored) {
            return false;
        }
    }

    private static boolean validateUrl(String url) {
        final URI uri;

        try {
            uri = new URI(url).normalize();
        } catch (final URISyntaxException ignored) {
            return false;
        }

        final String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme)) return false;

        final String domain = uri.getHost();
        if (domain == null) return false;
        final String decodedDomain = IDN.toUnicode(domain);
        final String lowerCaseDomain = decodedDomain.toLowerCase(Locale.ROOT);
        if (!lowerCaseDomain.equals(decodedDomain)) return false;

        return isDomainOnList(decodedDomain, ALLOWED_DOMAINS) && !isDomainOnList(decodedDomain, BLOCKED_DOMAINS);
    }

    private static boolean validateSign(String texturesValue, String texturesSignature) {
        if (texturesSignature == null) return false;
        for (PublicKey publicKey : publicKeys) {
            try {
                Signature signature = Signature.getInstance("SHA1withRSA");
                signature.initVerify(publicKey);

                signature.update(texturesValue.getBytes(StandardCharsets.UTF_8));
                byte[] sigBytes = Base64.getDecoder().decode(texturesSignature);

                if (signature.verify(sigBytes)) return true;
            } catch (final NoSuchAlgorithmException | InvalidKeyException | SignatureException | IllegalArgumentException ignored) {}
        }
        return false;
    }

    private static boolean isDomainOnList(final String domain, final List<String> list) {
        for (final String entry : list) if (domain.endsWith(entry)) return true;
        return false;
    }

    private static final Set<String> ALLOWED_SCHEMES = Set.of(
            "http",
            "https"
    );

    private static final List<String> ALLOWED_DOMAINS = List.of(
            ".minecraft.net",
            ".mojang.com"
    );

    private static final List<String> BLOCKED_DOMAINS = List.of(
            "bugs.mojang.com",
            "education.minecraft.net",
            "feedback.minecraft.net"
    );

    public enum Status {
        SUCCESS,
        FAIL,
        PENDING
    }
}
