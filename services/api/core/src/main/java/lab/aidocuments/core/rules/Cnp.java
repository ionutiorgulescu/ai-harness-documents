package lab.aidocuments.core.rules;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;

/**
 * The Romanian personal numeric code: 13 digits, S YY MM DD CC NNN C. S gives the sex and century,
 * YYMMDD the date of birth, C a check digit over the other twelve. The county code isn't checked:
 * its list has changed over time.
 */
final class Cnp {

    private static final int[] WEIGHTS = {2, 7, 9, 1, 4, 6, 3, 5, 8, 2, 7, 9};

    private Cnp() {}

    static boolean valid(String cnp) {
        if (cnp.length() != 13 || !cnp.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += digit(cnp, i) * WEIGHTS[i];
        }
        int check = sum % 11 == 10 ? 1 : sum % 11;
        return check == digit(cnp, 12) && bornOnARealDay(cnp);
    }

    private static boolean bornOnARealDay(String cnp) {
        int year = Integer.parseInt(cnp.substring(1, 3));
        int month = Integer.parseInt(cnp.substring(3, 5));
        int day = Integer.parseInt(cnp.substring(5, 7));
        for (int century : centuries(digit(cnp, 0))) {
            try {
                LocalDate.of(century + year, month, day);
                return true;
            } catch (DateTimeException e) {
                // not a date in this century; try the next one
            }
        }
        return false;
    }

    // 1-2: 1900s, 3-4: 1800s, 5-6: 2000s; 7-9 (residents and foreigners) don't say which century.
    private static List<Integer> centuries(int sex) {
        return switch (sex) {
            case 1, 2 -> List.of(1900);
            case 3, 4 -> List.of(1800);
            case 5, 6 -> List.of(2000);
            case 7, 8, 9 -> List.of(1900, 2000);
            default -> List.of();
        };
    }

    private static int digit(String text, int index) {
        return text.charAt(index) - '0';
    }
}
