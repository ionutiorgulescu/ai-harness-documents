package lab.aidocuments.app.files;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * A file as the browser gets it, for the controllers: its own type and length, shown inline under
 * its name, and never cached (ADR 0044). Like returning a NestJS {@code StreamableFile} with its
 * headers set.
 */
public final class InlineFile {

    private InlineFile() {}

    public static ResponseEntity<InputStreamResource> response(OpenFile file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .cacheControl(CacheControl.noStore())
                .header(
                        "Content-Disposition",
                        ContentDisposition.inline()
                                .filename(file.name())
                                .build()
                                .toString())
                .body(new InputStreamResource(file.content()));
    }
}
