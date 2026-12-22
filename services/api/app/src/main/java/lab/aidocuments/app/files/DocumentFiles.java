package lab.aidocuments.app.files;

import lab.aidocuments.app.aws.AwsProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;

/** Opens a stored file from the documents bucket, as a stream: never held whole in memory. */
@Component
public class DocumentFiles {

    private final S3Client s3;
    private final String bucket;

    DocumentFiles(S3Client s3, AwsProperties aws) {
        this.s3 = s3;
        this.bucket = aws.bucket();
    }

    /** The file, named after its document, such as {@code id-card.jpg}. */
    public OpenFile open(StoredFile file) {
        return new OpenFile(
                file.documentId() + extension(file.contentType()),
                file.contentType(),
                file.sizeBytes(),
                s3.getObject(request -> request.bucket(bucket).key(file.s3Key())));
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> "";
        };
    }
}
