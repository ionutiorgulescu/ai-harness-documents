/**
 * Reading applications (ADR 0034, 0036): a worker takes each application off the queue, sends its
 * documents to the model gateway, and saves what was read, encrypted (ADR 0038).
 */
@NullMarked
package lab.aidocuments.app.readings;

import org.jspecify.annotations.NullMarked;
