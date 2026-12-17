package lab.aidocuments.app.emails;

import jakarta.mail.MessagingException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** {@link Emails} through Brevo's SMTP relay (ADR 0030), with the login and key Keycloak uses. */
@Component
class BrevoEmails implements Emails {

    private final JavaMailSender mail;
    private final EmailsProperties settings;

    BrevoEmails(JavaMailSender mail, EmailsProperties settings) {
        this.mail = mail;
        this.settings = settings;
    }

    @Override
    public void send(Email email) {
        var message = mail.createMimeMessage();
        try {
            var helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(settings.from(), settings.fromName());
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.text());
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailSendException("Can't build the email", e);
        }
        mail.send(message);
    }
}
