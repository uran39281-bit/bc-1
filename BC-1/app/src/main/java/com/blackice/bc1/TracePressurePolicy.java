package com.blackice.bc1;

import java.util.ArrayDeque;

/** Keeps command traces responsive by replacing only optional sample runs with ordered gap records. */
final class TracePressurePolicy {
    static final int COMMAND_BACKLOG = 512;

    interface Item {
        boolean optionalSample();
        long traceSequence();
    }

    interface GapFactory<T> {
        T create(long firstSequence, long lastSequence, int count);
    }

    private TracePressurePolicy() {}

    static <T extends Item> int compactForCommand(ArrayDeque<T> queue, GapFactory<T> gaps) {
        if (queue.size() <= COMMAND_BACKLOG) return 0;
        ArrayDeque<T> compacted = new ArrayDeque<>();
        T first = null, last = null;
        int count = 0, removed = 0;
        for (T item : queue) {
            if (item.optionalSample()) {
                if (first == null) first = item;
                last = item;
                count++;
                continue;
            }
            if (first != null) {
                compacted.addLast(gaps.create(first.traceSequence(), last.traceSequence(), count));
                removed += count;
                first = last = null;
                count = 0;
            }
            compacted.addLast(item);
        }
        if (first != null) {
            compacted.addLast(gaps.create(first.traceSequence(), last.traceSequence(), count));
            removed += count;
        }
        if (removed > 0) {
            queue.clear();
            queue.addAll(compacted);
        }
        return removed;
    }
}
