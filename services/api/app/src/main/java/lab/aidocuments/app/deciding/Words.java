package lab.aidocuments.app.deciding;

import java.util.Locale;
import lab.aidocuments.core.casetypes.Rules;
import lab.aidocuments.core.deciding.Outcome;
import lab.aidocuments.core.deciding.Result;

/** Core's enums as the database and the case-type files spell them: lower case, with hyphens. */
final class Words {

    private Words() {}

    static String of(Outcome outcome) {
        return spelled(outcome.name());
    }

    static String of(Result result) {
        return spelled(result.name());
    }

    static String of(Rules.Escalation escalation) {
        return spelled(escalation.name());
    }

    static String of(Rules.IfFails ifFails) {
        return spelled(ifFails.name());
    }

    private static String spelled(String name) {
        return name.toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
