package lab.aidocuments.core.rules;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * People's names compared the way ADRs 0032 and 0042 say: case, spacing, hyphens, diacritics and
 * the words' order never matter ({@code POPESCU ȘTEFAN-ANDREI} is {@code Stefan Andrei Popescu}).
 * An ID card prints the surname first, and a contract usually doesn't.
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
        return sorted(a).equals(sorted(b)) ? Verdict.PASS : Verdict.FAIL;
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
