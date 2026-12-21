package lab.aidocuments.app.admin;

import java.util.Arrays;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** An application's status, as the contract and the {@code applications.status} column spell it. */
enum Status {
    RECEIVED("received"),
    READING("reading"),
    READ("read"),
    CHECKING("checking"),
    ACCEPTED("accepted"),
    REJECTED("rejected"),
    WITH_ADMIN("with-admin");

    private final String word;

    Status(String word) {
        this.word = word;
    }

    String word() {
        return word;
    }

    /**
     * Binds {@code ?status=with-admin} to {@link #WITH_ADMIN}, like a NestJS {@code ParseEnumPipe}:
     * anything else fails before the controller runs, and Spring answers {@code 400}.
     */
    @Component
    static final class FromText implements Converter<String, Status> {
        @Override
        public Status convert(String text) {
            return Arrays.stream(values())
                    .filter(status -> status.word.equals(text))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No status \"" + text + "\"."));
        }
    }
}
