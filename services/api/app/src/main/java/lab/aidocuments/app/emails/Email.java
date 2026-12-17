package lab.aidocuments.app.emails;

/**
 * One plain-text email to one person. As little personal data as possible (ADR 0010): no
 * document details, no identity numbers.
 */
public record Email(String to, String subject, String text) {}
