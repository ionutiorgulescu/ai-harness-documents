package lab.aidocuments.app.casetypes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Loads every case-type file under a location: each one read and checked, each one where its id
 * and version say ({@code <id>/<version>.yaml}), each case type's versions numbered from 1 without
 * gaps (ADR 0025). Any problem in any file stops the load, with every problem listed.
 */
public final class CaseTypeLoader {

    private static final Pattern PLACE = Pattern.compile("([^/]+)/([1-9][0-9]*)\\.yaml");

    private final ResourcePatternResolver resources = new PathMatchingResourcePatternResolver();

    public CaseTypes load(CaseTypeProperties properties) {
        CaseTypeReader reader = new CaseTypeReader(text(resources.getResource(properties.schema())));
        String root = properties.location().endsWith("/") ? properties.location() : properties.location() + "/";

        List<CaseType> loaded = new ArrayList<>();
        List<FileProblem> problems = new ArrayList<>();
        Map<String, List<Integer>> versions = new TreeMap<>();
        for (Resource file : files(root)) {
            String relative = relative(root, file);
            String name = "case-types/" + relative;
            switch (reader.read(name, text(file))) {
                case CaseTypeReader.Result.Invalid invalid -> problems.addAll(invalid.problems());
                case CaseTypeReader.Result.Read read -> {
                    CaseType caseType = read.caseType();
                    Matcher place = PLACE.matcher(relative);
                    String expected = caseType.id() + "/" + caseType.version() + ".yaml";
                    if (!place.matches() || !relative.equals(expected)) {
                        problems.add(new FileProblem(
                                name,
                                1,
                                "/",
                                "should be at case-types/" + expected + ", where its id and version say"));
                        continue;
                    }
                    loaded.add(caseType);
                    versions.computeIfAbsent(caseType.id(), id -> new ArrayList<>())
                            .add(caseType.version());
                }
            }
        }
        versions.forEach((id, numbers) -> {
            numbers.sort(Comparator.naturalOrder());
            for (int i = 0; i < numbers.size(); i++) {
                if (numbers.get(i) != i + 1) {
                    problems.add(new FileProblem(
                            "case-types/" + id,
                            1,
                            "/",
                            "versions must run from 1 without gaps, " + "but are " + numbers));
                    break;
                }
            }
        });
        if (!problems.isEmpty()) {
            throw new InvalidCaseTypes(problems);
        }
        return CaseTypes.of(loaded);
    }

    private List<Resource> files(String root) {
        try {
            List<Resource> files = new ArrayList<>(List.of(resources.getResources(root + "**/*.yaml")));
            files.sort(Comparator.comparing(file -> relative(root, file)));
            return files;
        } catch (IOException e) {
            throw new UncheckedIOException("can't list the case types in " + root, e);
        }
    }

    private String relative(String root, Resource file) {
        try {
            String base = resources.getResource(root).getURL().toString();
            String url = file.getURL().toString();
            return url.startsWith(base) ? url.substring(base.length()) : String.valueOf(file.getFilename());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("can't read " + resource.getDescription(), e);
        }
    }
}
