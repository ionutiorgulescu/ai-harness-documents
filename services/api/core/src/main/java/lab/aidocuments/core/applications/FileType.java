package lab.aidocuments.core.applications;

import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

/**
 * The file types a case type may accept, each recognised by its first bytes, never by its name or
 * the type the browser claims (ADR 0027).
 */
public enum FileType {
    // Signatures as Latin-1 text: one character per byte, so an enum can hold them immutably.
    PDF("application/pdf", "PDF", "%PDF-"),
    JPEG("image/jpeg", "JPEG", "\u00FF\u00D8\u00FF"),
    PNG("image/png", "PNG", "\u0089PNG\r\n\u001A\n");

    /** How many of a file's first bytes {@link #detect} needs. */
    public static final int HEAD_LENGTH = 8;

    private final String mediaType;
    private final String label;
    private final String signature;

    FileType(String mediaType, String label, String signature) {
        this.mediaType = mediaType;
        this.label = label;
        this.signature = signature;
    }

    public String mediaType() {
        return mediaType;
    }

    /** As applicants know it: "PDF". */
    public String label() {
        return label;
    }

    /** The type whose signature {@code head} starts with, or {@code null} for none of ours. */
    public static @Nullable FileType detect(byte[] head) {
        String start = new String(head, 0, Math.min(head.length, HEAD_LENGTH), StandardCharsets.ISO_8859_1);
        for (FileType type : values()) {
            if (start.startsWith(type.signature)) {
                return type;
            }
        }
        return null;
    }

    /** The type with this media type (as in a case type's {@code accept}), or {@code null}. */
    public static @Nullable FileType ofMediaType(String mediaType) {
        for (FileType type : values()) {
            if (type.mediaType.equals(mediaType)) {
                return type;
            }
        }
        return null;
    }
}
