package lab.aidocuments.app;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.localstack.LocalStackContainer;
import org.testcontainers.utility.MountableFile;

/**
 * A real LocalStack for the tests (ADR 0029), started once and shared: the image Compose pins and
 * the same init script (infra/localstack/ready.d), so the bucket, its key and the queues are the
 * ones used locally. Needs {@code LOCALSTACK_AUTH_TOKEN}, which the build passes from the
 * environment or from .env.
 */
public final class TestLocalStack {

    static final String REGION = "eu-central-1";

    // Started once, shared by every test; Testcontainers stops it when the run ends.
    @SuppressWarnings("resource")
    private static final LocalStackContainer LOCALSTACK = started();

    private TestLocalStack() {}

    private static LocalStackContainer started() {
        String token = System.getenv("LOCALSTACK_AUTH_TOKEN");
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("LocalStack needs an auth token to start (ADR 0029): set"
                    + " LOCALSTACK_AUTH_TOKEN in the repository's .env, or in the environment.");
        }
        @SuppressWarnings("resource")
        LocalStackContainer localstack = new LocalStackContainer(ComposeImages.of("localstack"))
                .withEnv("LOCALSTACK_AUTH_TOKEN", token)
                .withEnv("SERVICES", "s3,sqs,kms")
                .withEnv("AWS_DEFAULT_REGION", REGION)
                // The init script's last line: the key, bucket and queues exist.
                .waitingFor(Wait.forLogMessage(".*LocalStack resources ready.*\\n", 1));
        Path dir = Path.of(System.getProperty("documents.localstack-init", "../../../infra/localstack/ready.d"));
        try (var scripts = Files.list(dir)) {
            scripts.filter(script -> script.toString().endsWith(".sh"))
                    .forEach(script -> localstack.withCopyFileToContainer(
                            MountableFile.forHostPath(script), // keeps the file's own permissions, as Compose does
                            "/etc/localstack/init/ready.d/" + script.getFileName()));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Can't read the LocalStack init scripts in " + dir, e);
        }
        localstack.start();
        return localstack;
    }

    /** For {@code @DynamicPropertySource}: the app's S3 and SQS clients point here. */
    static void register(DynamicPropertyRegistry registry) {
        registry.add("documents.aws.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("documents.aws.region", () -> REGION);
    }
}
