package lab.aidocuments.app;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The authenticator app of the tests: six-digit codes from a shared secret, every 30 seconds, as
 * in RFC 6238 with HMAC-SHA1 (what Keycloak and authenticator apps use by default).
 */
final class Totp {

    private static final int PERIOD_SECONDS = 30;

    private Totp() {}

    /**
     * The code for {@code at}. Keycloak's setup form carries the secret as plain text; the QR code
     * and the key shown to people are the same bytes, base32-encoded.
     */
    static String code(String secret, Instant at) {
        long step = at.getEpochSecond() / PERIOD_SECONDS;
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] hash =
                    mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7fffffff;
            return String.format("%06d", binary % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The code for the next 30-second window: a code already used can't be used again. */
    static String nextCode(String secret) {
        return code(secret, Instant.now().plusSeconds(PERIOD_SECONDS));
    }

    static String code(String secret) {
        return code(secret, Instant.now());
    }
}
