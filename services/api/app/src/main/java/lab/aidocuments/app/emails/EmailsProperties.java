package lab.aidocuments.app.emails;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The sender of every email ({@code documents.emails} in application.yaml).
 *
 * @param from an address verified in Brevo
 * @param fromName the name shown beside it
 */
@ConfigurationProperties("documents.emails")
@Validated
public record EmailsProperties(
        @NotBlank @Email String from, @NotBlank String fromName) {}
