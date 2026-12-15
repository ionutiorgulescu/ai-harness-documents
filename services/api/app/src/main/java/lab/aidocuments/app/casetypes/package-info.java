/**
 * Loads the case types at start-up (ADR 0024, 0025): reads each file as YAML 1.2, checks it
 * against {@code contracts/case-type.schema.json} and core's checks, and refuses to start with
 * every problem listed. The case types themselves live in core.
 */
@NullMarked
package lab.aidocuments.app.casetypes;

import org.jspecify.annotations.NullMarked;
