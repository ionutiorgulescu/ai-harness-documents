package lab.aidocuments.app.files;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

/** A file on its way out: read it once, then close it. */
public record OpenFile(
        String name, String contentType, long sizeBytes, ResponseInputStream<GetObjectResponse> content) {}
