package dsdosguard;

/**
 * Checks for interruption before every hashCode() in java.util, in the style of the
 * SecureObjectInputStream of Dietrich et al. (ECOOP 2017, section 5). Only threads whose
 * name starts with "dsdos-sandbox" are affected, so the rest of the application is not.
 */
public aspect InterruptCheck {
    before(): execution(int java.util.*.hashCode()) {
        Thread t = Thread.currentThread();
        if (t.isInterrupted() && t.getName().startsWith("dsdos-sandbox")) {
            throw new java.util.concurrent.CancellationException("interrupted while hashing");
        }
    }
}
