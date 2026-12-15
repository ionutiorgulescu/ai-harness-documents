package lab.aidocuments.core.casetypes;

/**
 * Something wrong with a case type. {@code path} points into its data the way JSON Schema does
 * ({@code /form/0/pattern}), so the reader of the file can turn it into a line number.
 */
public record Problem(String path, String message) {}
