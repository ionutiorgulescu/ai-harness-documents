package lab.aidocuments.app.casetypes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import lab.aidocuments.core.casetypes.PublishedVersions;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Loads every case-type file under a location: each one read and checked, each one where its id
 * and version say ({@code <id>/<version>.yaml}), each case type's versions numbered from 1 without
 * gaps (ADR 0025). Any problem in any file stops the load, with every problem listed.
 */
public final class CaseTypeLoader {

    /** The case types, and each file's SHA-256 for {@link CaseTypeVersionLedger} to compare. */
    public record Loaded(CaseTypes caseTypes, List<PublishedVersions.Loaded> versions) {
        public Loaded {
            versions = List.copyOf(versions);
        }
    }

    private static final Pattern PLACE = Pattern.compile("([^/]+)/([1-9][0-9]*)\\.yaml");

    private final ResourcePatternResolver resources = new PathMatchingResourcePatternResolver();

    public Loaded load(CaseTypeProperties properties) {
        CaseTypeReader reader = new CaseTypeReader(
                new String(bytes(resources.getResource(properties.schema())), StandardCharsets.UTF_8));
        String root = properties.location().endsWith("/") ? properties.location() : properties.location() + "/";

        List<CaseType> loaded = new ArrayList<>();
        List<PublishedVersions.Loaded> hashes = new ArrayList<>();
        List<FileProblem> problems = new ArrayList<>();
        Map<String, List<Integer>> versions = new TreeMap<>();
        for (Resource file : files(root)) {
            String relative = relative(root, file);
            String name = "case-types/" + relative;
            byte[] bytes = bytes(file);
            switch (reader.read(name, new String(bytes, StandardCharsets.UTF_8))) {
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
                    hashes.add(new PublishedVersions.Loaded(caseType.id(), caseType.version(), sha256(bytes)));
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
        return new Loaded(CaseTypes.of(loaded), hashes);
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

    private static byte[] bytes(Resource resource) {
        try {
            return resource.getContentAsByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("can't read " + resource.getDescription(), e);
        }
    }

    /** Of the file's bytes, as stored: a comment or whitespace change counts as an edit (ADR 0025). */
    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java runtime has SHA-256", e);
        }
    }
}
