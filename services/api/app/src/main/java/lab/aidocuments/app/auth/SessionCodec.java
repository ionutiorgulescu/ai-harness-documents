package lab.aidocuments.app.auth;

import java.net.URL;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.jackson.SecurityJacksonModules;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

/**
 * How a session attribute is stored in Postgres (ADR 0021): JSON, then encrypted with AES-256-GCM.
 *
 * <ul>
 *   <li><b>JSON, not Java serialization</b> (Spring Session's default). Reading a changed row can
 *       only build the classes Spring Security's Jackson modules allow, never run code.
 *   <li><b>Encrypted with a key that isn't in the database.</b> A copy of the table shows no tokens
 *       or personal data. GCM also detects any change, so a changed row is refused, not read.
 * </ul>
 *
 * <p>Stored as: one version byte, a 12-byte random nonce, then the ciphertext with its 16-byte tag.
 * A row that can't be read (another key, a change) counts as absent: that session is signed out.
 * Like a NestJS session store with an {@code encrypt}/{@code decrypt} pair around
 * {@code JSON.stringify}.
 */
final class SessionCodec {

    private static final Logger log = LoggerFactory.getLogger(SessionCodec.class);

    private static final byte VERSION = 1;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKey key;
    private final JsonMapper json;
    private final SecureRandom random = new SecureRandom();

    SessionCodec(String base64Key) {
        byte[] bytes = Base64.getDecoder().decode(base64Key);
        if (bytes.length != KEY_BYTES) {
            throw new IllegalArgumentException("The session key must be 32 bytes, base64-encoded");
        }
        this.key = new SecretKeySpec(bytes, "AES");
        ClassLoader loader = SessionCodec.class.getClassLoader();
        // Spring Security's modules know its own classes (the signed-in user, the tokens) and
        // rebuild only those. Its decoder turns the ID token's issuer into a java.net.URL, which
        // its list leaves out; a URL only holds an address. Our own attributes are plain text.
        this.json = JsonMapper.builder()
                .addModules(SecurityJacksonModules.getModules(
                        loader, BasicPolymorphicTypeValidator.builder().allowIfSubType(URL.class)))
                .build();
    }

    byte[] encode(Object attribute) {
        byte[] plain = json.writeValueAsBytes(attribute);
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(plain);
            return ByteBuffer.allocate(1 + NONCE_BYTES + sealed.length)
                    .put(VERSION)
                    .put(nonce)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Couldn't encrypt a session attribute", e);
        }
    }

    @Nullable Object decode(byte[] stored) {
        if (stored.length <= 1 + NONCE_BYTES || stored[0] != VERSION) {
            log.warn("A session attribute isn't in a format this version reads; treated as absent");
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(stored);
        buffer.get(); // the version
        byte[] nonce = new byte[NONCE_BYTES];
        buffer.get(nonce);
        byte[] sealed = new byte[buffer.remaining()];
        buffer.get(sealed);
        try {
            return json.readValue(cipher(Cipher.DECRYPT_MODE, nonce).doFinal(sealed), Object.class);
        } catch (GeneralSecurityException e) {
            log.warn("A session attribute failed to decrypt (another key, or changed); treated as absent");
            return null;
        } catch (JacksonException e) {
            log.warn("A session attribute decrypted but isn't a type sessions may hold; treated as absent");
            return null;
        }
    }

    private Cipher cipher(int mode, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        return cipher;
    }
}
