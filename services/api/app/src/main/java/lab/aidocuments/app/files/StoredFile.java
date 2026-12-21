package lab.aidocuments.app.files;

/** Where one of an application's files is kept, and what it is. */
public record StoredFile(String documentId, String s3Key, String contentType, long sizeBytes) {}
