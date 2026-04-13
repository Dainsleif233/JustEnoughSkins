package top.syshub.justEnoughSkins;

import net.openhft.hashing.LongHashFunction;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

import static top.syshub.justEnoughSkins.JustEnoughSkins.config;
import static top.syshub.justEnoughSkins.JustEnoughSkins.logger;

public class Utils {
    private static final String MOJANG_PUBLICKEYS_API = "https://api.minecraftservices.com/publickeys";

    public static final String USER_AGENT = "JustEnoughSkins";

    public static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public static Set<PublicKey> getPublicKeys() throws IOException, InterruptedException, JSONException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(MOJANG_PUBLICKEYS_API)).GET().header("User-Agent", USER_AGENT).build();
        HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());

        JSONObject publicKeysJson;
        try (Reader reader = readResponse(response, false)) {
            publicKeysJson = new JSONObject(new JSONTokener(reader));
        }

        Set<PublicKey> publicKeys = new HashSet<>();
        publicKeysJson.getJSONArray("profilePropertyKeys")
                .forEach(o -> {
                    String publicKeyBase64 = ((JSONObject) o).getString("publicKey");
                    try {
                        PublicKey publicKey = parseX509RsaPublicKey(publicKeyBase64);
                        publicKeys.add(publicKey);
                    } catch (Exception e) {
                        logger.error("Failed to parse public key", e);
                    }
                });
        return publicKeys;
    }

    public static Reader readResponse(HttpResponse<byte[]> response, boolean ignoreHttpStatus) throws IOException {
        if (!ignoreHttpStatus) {
            int statusCode = response.statusCode();
            if (statusCode / 100 != 2) {
                throw new IOException("HTTP " + statusCode);
            }
        }

        Charset charset = StandardCharsets.UTF_8;
        Optional<String> contentType = response.headers().firstValue("Content-Type");
        if (contentType.isPresent()) {
            String ct = contentType.get().toLowerCase(Locale.ROOT);
            int idx = ct.indexOf("charset=");
            if (idx != -1) {
                String cs = ct.substring(idx + 8).trim();
                int semi = cs.indexOf(';');
                if (semi != -1) cs = cs.substring(0, semi);
                cs = cs.replace("\"", "").trim();
                try {
                    charset = Charset.forName(cs);
                } catch (Exception ignored) {}
            }
        }

        return new InputStreamReader(new java.io.ByteArrayInputStream(response.body()), charset);
    }

    public static PublicKey parseX509RsaPublicKey(String base64Key) throws Exception {
        byte[] der = Base64.getDecoder().decode(base64Key);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(der);
        return KeyFactory.getInstance("RSA").generatePublic(spec);
    }

    public static String xxh3(String input) {
        long hash = LongHashFunction.xx3()
                .hashBytes(input.getBytes(StandardCharsets.UTF_8));
        return String.format("%016x", hash);
    }

    public static void debug(String format, Object... arguments) {
        if (config.isDebug())
            logger.warn(format, arguments);
    }
}
