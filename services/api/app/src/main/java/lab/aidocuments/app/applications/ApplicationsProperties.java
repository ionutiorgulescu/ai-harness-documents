package lab.aidocuments.app.applications;

import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Sending applications ({@code documents.applications} in application.yaml).
 *
 * @param timeZone the applicants' time zone: "today" in a date field's limits is their day
 */
@ConfigurationProperties("documents.applications")
@Validated
public record ApplicationsProperties(@NotNull ZoneId timeZone) {}
