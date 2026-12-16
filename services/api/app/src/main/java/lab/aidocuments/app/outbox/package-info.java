/**
 * The outbox (ADR 0028): rows written in the same transaction as what they are about, then sent by
 * a relay, again and again until each one goes through.
 */
@NullMarked
package lab.aidocuments.app.outbox;

import org.jspecify.annotations.NullMarked;
