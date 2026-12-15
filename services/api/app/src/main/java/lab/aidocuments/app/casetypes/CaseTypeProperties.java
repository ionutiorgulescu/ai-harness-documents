package lab.aidocuments.app.casetypes;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the case types are ({@code documents.case-types} in application.yaml).
 *
 * @param location the folder holding {@code <id>/<version>.yaml}; packed into the jar by default
 * @param schema the case-type schema, {@code contracts/case-type.schema.json}
 */
@ConfigurationProperties("documents.case-types")
@Validated
public record CaseTypeProperties(
        @NotBlank String location, @NotBlank String schema) {}
