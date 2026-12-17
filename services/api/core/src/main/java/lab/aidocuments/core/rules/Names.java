package lab.aidocuments.core.rules;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * People's names compared the way ADR 0032 says: case, spacing, hyphens and diacritics never
 * matter ({@code ȘTEFAN-ANDREI} is {@code Stefan Andrei}); the same words in another order are
 * unsure.
 */
final class Names {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[\\s-]+");

    private Names() {}

    static Verdict same(String first, String second) {
        List<String> a = words(first);
        List<String> b = words(second);
        if (a.isEmpty() || b.isEmpty()) {
            return Verdict.FAIL;
        }
        if (a.equals(b)) {
            return Verdict.PASS;
        }
        return sorted(a).equals(sorted(b)) ? Verdict.UNSURE : Verdict.FAIL;
    }

    static List<String> words(String name) {
        String plain = MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD))
                .replaceAll("")
                .toLowerCase(Locale.ROOT)
                .strip();
        return plain.isEmpty() ? List.of() : Arrays.asList(BETWEEN_WORDS.split(plain));
    }

    private static List<String> sorted(List<String> words) {
        return words.stream().sorted().toList();
    }
}
