/**
 * Uploaded files on their way back out (ADR 0044, 0046): opened from S3 and streamed inline,
 * never cached. Who may open which file is decided by the caller.
 */
@NullMarked
package lab.aidocuments.app.files;

import org.jspecify.annotations.NullMarked;
