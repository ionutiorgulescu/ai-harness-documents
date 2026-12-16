/**
 * Case types: one process each, as a versioned file (ADR 0004, 0024, 0025).
 *
 * <p>Plain records and the checks a schema can't express. Reading the files (YAML, the JSON
 * Schema) is the app module's job; by the time a {@link CaseType} exists, it has passed the schema.
 */
@NullMarked
package lab.aidocuments.core.casetypes;

import org.jspecify.annotations.NullMarked;
