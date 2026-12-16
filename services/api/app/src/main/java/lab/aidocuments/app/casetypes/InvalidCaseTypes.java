package lab.aidocuments.app.casetypes;

import java.util.List;
import java.util.stream.Collectors;

/** Case types that can't be loaded: the API doesn't start (ADR 0024). */
public final class InvalidCaseTypes extends RuntimeException {

    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // a List.copyOf list, which is serializable
    private final List<FileProblem> problems;

    public InvalidCaseTypes(List<FileProblem> problems) {
        super(problems.size() + " problem(s) in the case types:\n"
                + problems.stream().map(FileProblem::toString).collect(Collectors.joining("\n")));
        this.problems = List.copyOf(problems);
    }

    public List<FileProblem> problems() {
        return problems;
    }
}
