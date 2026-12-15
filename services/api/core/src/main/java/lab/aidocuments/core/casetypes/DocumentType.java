package lab.aidocuments.core.casetypes;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A document an application needs, and the fields to read from it. */
public record DocumentType(
        String id, String title, @Nullable String help, List<String> accept, int maxSizeMb, List<Field> read) {

    public DocumentType {
        accept = List.copyOf(accept);
        read = List.copyOf(read);
    }
}
