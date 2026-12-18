package lab.aidocuments.app.readings;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Encrypts what was read from a document (ADR 0038), in the sessions' format (ADR 0021): one
 * version byte, a 12-byte random nonce, then the ciphertext with its 16-byte tag, AES-256-GCM.
 *
 * <p>The application and document ids are the cipher's associated data: they aren't encrypted, but
 * the tag covers them, so a reading moved onto another document fails to open. Like Node's {@code
 * crypto.createCipheriv('aes-256-gcm', ...)} with {@code setAAD}.
 */
@Component
public class ReadingCodec {

    private static final byte VERSION = 1;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    ReadingCodec(ReadingProperties settings) {
        this(settings.encryptionKey());
    }

    /** With a key given directly: for tools outside the running app (CompareReadings). */
    public ReadingCodec(String base64Key) {
        byte[] bytes = Base64.getDecoder().decode(base64Key);
        if (bytes.length != KEY_BYTES) {
            throw new IllegalArgumentException("The readings key must be 32 bytes, base64-encoded");
        }
        this.key = new SecretKeySpec(bytes, "AES");
    }

    /**
     * Encrypts {@code plain}, bound to the application and the document (or another part of the
     * application, such as an audit step: any name that isn't a document id).
     */
    public byte[] seal(byte[] plain, UUID applicationId, String documentId) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, nonce, applicationId, documentId)
                    .doFinal(plain);
            return ByteBuffer.allocate(1 + NONCE_BYTES + sealed.length)
                    .put(VERSION)
                    .put(nonce)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Couldn't encrypt a reading", e);
        }
    }

    /**
     * What {@link #seal} stored for this document. Throws when it can't be opened: another key, a
     * changed row, or a reading of another document. Never treated as absent (ADR 0038).
     */
    public byte[] open(byte[] stored, UUID applicationId, String documentId) {
        if (stored.length <= 1 + NONCE_BYTES || stored[0] != VERSION) {
            throw new IllegalStateException("A reading isn't in a format this version reads");
        }
        ByteBuffer buffer = ByteBuffer.wrap(stored);
        buffer.get(); // the version
        byte[] nonce = new byte[NONCE_BYTES];
        buffer.get(nonce);
        byte[] sealed = new byte[buffer.remaining()];
        buffer.get(sealed);
        try {
            return cipher(Cipher.DECRYPT_MODE, nonce, applicationId, documentId).doFinal(sealed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(
                    "A reading failed to decrypt: another key, a changed row, or another document's reading", e);
        }
    }

    private Cipher cipher(int mode, byte[] nonce, UUID applicationId, String documentId)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD((applicationId + "/" + documentId).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
