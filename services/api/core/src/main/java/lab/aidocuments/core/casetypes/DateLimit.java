package lab.aidocuments.core.casetypes;

import java.time.LocalDate;

/** The earliest or latest date a date field accepts: a fixed day, or the day it is filled in. */
public sealed interface DateLimit {

    /** The day the application is filled in. */
    record Today() implements DateLimit {}

    record On(LocalDate date) implements DateLimit {}

    /** {@code today} or {@code YYYY-MM-DD}, as the schema allows. */
    static DateLimit parse(String text) {
        return text.equals("today") ? new Today() : new On(LocalDate.parse(text));
    }
}
