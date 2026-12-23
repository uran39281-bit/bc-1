package com.blackice.bc1;

/** A failed transition must not hide the independent evidence for later types. */
final class TransitionQcSweep {
    interface Attempt { void run(int type) throws Exception; }

    static void run(int count, Attempt attempt) throws Exception {
        AssertionError aggregate = null;
        for (int type = 0; type < count; type++) {
            try {
                attempt.run(type);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                if (aggregate != null) interrupted.addSuppressed(aggregate);
                throw interrupted;
            } catch (Exception | AssertionError failure) {
                if (aggregate == null) aggregate = new AssertionError("Direct transition sweep failed");
                aggregate.addSuppressed(new AssertionError("Transition " + type + " failed", failure));
            }
        }
        if (aggregate != null) throw aggregate;
    }
}
