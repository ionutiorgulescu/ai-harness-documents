package lab.aidocuments.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The images the tests start, read from {@code infra/docker-compose.yml}: the tests run exactly
 * what local development runs, and an update there (by hand or by Dependabot) reaches both.
 */
final class ComposeImages {

    private static final JsonNode SERVICES = load().path("services");

    private ComposeImages() {}

    /** The image of a Compose service, pinned by tag and digest, e.g. {@code postgres}. */
    static DockerImageName of(String service) {
        String image = SERVICES.path(service).path("image").asString("");
        if (!image.contains("@sha256:")) {
            throw new IllegalStateException("infra/docker-compose.yml: service " + service
                    + " needs an image pinned by digest, got '" + image + "'");
        }
        // Testcontainers reads "name:tag@digest" as a repository called "name:tag". Docker ignores the
        // tag when a digest is given, so "name@digest" pulls exactly the same image.
        String name = image.substring(0, image.indexOf('@'));
        String digest = image.substring(image.indexOf('@') + 1);
        int tag = name.lastIndexOf(':');
        String repository = tag > name.lastIndexOf('/') ? name.substring(0, tag) : name;
        return DockerImageName.parse(repository + "@" + digest);
    }

    private static JsonNode load() {
        try (InputStream in = Objects.requireNonNull(
                ComposeImages.class.getResourceAsStream("/infra/docker-compose.yml"),
                "infra/docker-compose.yml is not on the test classpath")) {
            return YAMLMapper.builder().build().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
