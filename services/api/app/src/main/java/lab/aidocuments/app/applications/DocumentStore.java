package lab.aidocuments.app.applications;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lab.aidocuments.app.aws.AwsProperties;
import lab.aidocuments.core.applications.FileType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Puts documents in the private, encrypted bucket (ADR 0006, 0027). The bucket encrypts every
 * object with its KMS key by default; keys say where a file belongs, never what it is called or
 * holds.
 */
@Component
class DocumentStore {

    private final S3Client s3;
    private final String bucket;

    DocumentStore(S3Client s3, AwsProperties aws) {
        this.s3 = s3;
        this.bucket = aws.bucket();
    }

    /**
     * Stores {@code file} as the document {@code documentId} of the application {@code
     * applicationId}. S3 checks the upload against its SHA-256, so a file damaged on the way is
     * refused, not stored.
     */
    DocumentRow put(UUID applicationId, String documentId, MultipartFile file, FileType type) throws IOException {
        byte[] sha256 = sha256(file);
        String key = "applications/" + applicationId + "/" + documentId + "/" + UUID.randomUUID();
        try (InputStream in = file.getInputStream()) {
            s3.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType(type.mediaType())
                            .contentLength(file.getSize())
                            .checksumSHA256(Base64.getEncoder().encodeToString(sha256))
                            .build(),
                    RequestBody.fromInputStream(in, file.getSize()));
        }
        return new DocumentRow(
                null,
                documentId,
                key,
                type.mediaType(),
                file.getSize(),
                HexFormat.of().formatHex(sha256));
    }

    private static byte[] sha256(MultipartFile file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
        try (InputStream in = new DigestInputStream(file.getInputStream(), digest)) {
            in.transferTo(OutputStream.nullOutputStream()); // read only for the digest
        }
        return digest.digest();
    }
}
