/**
 * Deciding applications (ADR 0039, 0040, 0041): once an application is read, the worker runs its
 * case type's rules on the form and the readings, asks the gateway each document's questions, and
 * saves the decision, its audit log, the status and the email in one transaction.
 */
@NullMarked
package lab.aidocuments.app.deciding;

import org.jspecify.annotations.NullMarked;
