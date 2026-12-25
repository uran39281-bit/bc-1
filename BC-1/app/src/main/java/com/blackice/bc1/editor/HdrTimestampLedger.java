package com.blackice.bc1.editor;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Match each encoded sample to one submitted presentation timestamp, including reordered output. */
public final class HdrTimestampLedger {
    private final Map<Long, Integer> pending = new HashMap<>();
    private int submittedCount, encodedCount;

    public void submitted(long ptsUs) {
        pending.merge(ptsUs, 1, Integer::sum);
        submittedCount++;
    }

    public void encoded(long ptsUs) throws IOException {
        Integer count = pending.get(ptsUs);
        if (count == null) throw new IOException("HDR encoder returned unexpected timestamp " + ptsUs + " us");
        encodedCount++;
        if (count == 1) pending.remove(ptsUs);
        else pending.put(ptsUs, count - 1);
    }

    public void complete() throws IOException {
        HdrFrameIntegrity.complete(submittedCount, encodedCount);
        if (!pending.isEmpty()) throw new IOException("HDR encoder omitted submitted timestamps");
    }
}
