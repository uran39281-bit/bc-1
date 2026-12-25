package com.blackice.bc1.engine.bc;

/** Match a short stretch of the timeline mix against decoded 48 kHz stereo PCM. */
final class SyncMatcher {
    static final int UNKNOWN = Integer.MIN_VALUE;
    static final int CONFLICT = Integer.MAX_VALUE;
    private static final int MAX_FRAMES = 65536;
    private static final double MIN_POWER = 1e-8; // -80 dBFS

    private SyncMatcher() {}

    /** Only deliberate padding outside the export range may stand in for PCM. */
    static int lagDecoded(float[] expected, float[] actual, int marginFrames,
                          int requiredFrames, int decodedFrames, long synthesizedFrames) {
        if (requiredFrames <= 0 || decodedFrames != requiredFrames || synthesizedFrames != 0) return UNKNOWN;
        return lag(expected, actual, marginFrames);
    }

    /**
     * Actual has marginFrames extra frames on each side. Positive lag means late audio.
     * Only a unique, strong match is evidence. In particular, an ambiguous tone or
     * silence must never be interpreted as zero delay.
     */
    static int lag(float[] expected, float[] actual, int marginFrames) {
        if (expected == null || actual == null || marginFrames < 0 || (expected.length & 1) != 0
                || expected.length < 128 || actual.length > MAX_FRAMES * 2
                || actual.length != expected.length + 4L * marginFrames) return UNKNOWN;
        // A fully missing active channel is measured contradictory evidence, not
        // an ambiguous correlation. Demand a 20 dB margin above the silence floor
        // in the reference and silence across the entire decoded search interval.
        // Intentional silence and low-level reference noise remain inconclusive.
        for (int channel = 0; channel < 2; channel++) {
            if (channelPower(expected, channel) > 100 * MIN_POWER
                    && channelPower(actual, channel) <= MIN_POWER) return CONFLICT;
        }
        int combined = lagInternal(expected, actual, marginFrames);
        // A dominant channel can also hide a polarity reversal in the other.
        // A whole-track shift cannot fix inverted PCM. Reject only a strong
        // negative correlation of an active channel at the measured alignment.
        // Also veto substantial unexpected sound in a silent reference channel.
        if (combined != UNKNOWN) {
            for (int channel = 0; channel < 2; channel++) {
                if (contradictoryAt(expected, actual, marginFrames + combined, channel)) return CONFLICT;
            }
        }
        // A louder channel can hide a different delay in the quieter channel.
        // A global edit cannot repair conflicting independently measurable lags.
        // An ambiguous or silent channel alone is not contradictory evidence.
        int previous = UNKNOWN;
        for (int channel = 0; channel < 2; channel++) {
            float[] ref = new float[expected.length], decoded = new float[actual.length];
            for (int i = channel; i < ref.length; i += 2) ref[i] = expected[i];
            for (int i = channel; i < decoded.length; i += 2) decoded[i] = actual[i];
            int single = lagInternal(ref, decoded, marginFrames);
            if (single == UNKNOWN) continue;
            // A contradictory channel can make the combined correlation ambiguous.
            // A strong individual alignment is sufficient to veto, never to promote.
            if (combined == UNKNOWN && contradictoryAt(expected, actual,
                    marginFrames + single, 1 - channel)) return CONFLICT;
            // One millisecond at 48 kHz, the same agreement limit used across anchors.
            if ((combined != UNKNOWN && Math.abs(single - combined) > 48)
                    || (previous != UNKNOWN && Math.abs(single - previous) > 48)) return CONFLICT;
            previous = single;
        }
        return combined;
    }

    private static boolean contradictoryAt(float[] expected, float[] actual, int start, int channel) {
        int frames = expected.length / 2;
        double sx = 0, sy = 0, xx = 0, yy = 0, xy = 0;
        for (int i = 0; i < frames; i++) {
            double x = expected[2 * i + channel], y = actual[2 * (start + i) + channel];
            sx += x; sy += y; xx += x * x; yy += y * y; xy += x * y;
        }
        double px = xx - sx * sx / frames, py = yy - sy * sy / frames;
        // A quiet channel is allowed codec leakage and DC. Only flag substantial
        // unexpected AC energy within the aligned window, not its search padding.
        if (px <= frames * MIN_POWER && py > frames * 100 * MIN_POWER
                && py > .01 * frames * channelPower(actual, 1 - channel, start, frames)) return true;
        return px > frames * 100 * MIN_POWER && py > frames * 100 * MIN_POWER
                && xy - sx * sy / frames <= -.90 * Math.sqrt(px * py);
    }

    private static double channelPower(float[] samples, int channel) {
        return channelPower(samples, channel, 0, samples.length / 2);
    }

    private static double channelPower(float[] samples, int channel, int start, int frames) {
        double sum = 0, squares = 0;
        for (int i = 2 * start + channel; i < 2 * (start + frames); i += 2) {
            double value = samples[i];
            sum += value;
            squares += value * value;
        }
        double mean = sum / frames;
        return squares / frames - mean * mean;
    }

    private static int lagInternal(float[] expected, float[] actual, int marginFrames) {
        int frames = expected.length / 2;
        int size = 1;
        while (size < actual.length / 2) size <<= 1;

        double left = 0, right = 0;
        for (int i = 0; i < expected.length; i += 2) {
            left += expected[i];
            right += expected[i + 1];
        }
        left /= frames;
        right /= frames;
        double[] xr = new double[size], xi = new double[size];
        double referencePower = 0;
        for (int i = 0; i < frames; i++) {
            xr[i] = expected[2 * i] - left;
            xi[i] = expected[2 * i + 1] - right;
            referencePower += xr[i] * xr[i] + xi[i] * xi[i];
        }
        if (!(referencePower > expected.length * MIN_POWER)) return UNKNOWN;

        // Pack left and right into one complex signal. The real part of conj(X)*Y
        // gives the sum of the channel correlations, even for antiphase stereo.
        // Only full-overlap positions are read, so circular wraparound is excluded.
        double[] yr = new double[size], yi = new double[size];
        for (int i = 0; i < actual.length / 2; i++) {
            yr[i] = actual[2 * i];
            yi[i] = actual[2 * i + 1];
        }
        fft(xr, xi, false);
        fft(yr, yi, false);
        for (int i = 0; i < size; i++) {
            double real = xr[i] * yr[i] + xi[i] * yi[i];
            xi[i] = xr[i] * yi[i] - xi[i] * yr[i];
            xr[i] = real;
        }
        fft(xr, xi, true);

        // Rolling, DC-corrected normalization makes gain changes harmless.
        double power = 0, sumL = 0, sumR = 0, best = -1;
        int peak = -1;
        for (int i = 0; i < actual.length / 2; i++) {
            double l = actual[2 * i], r = actual[2 * i + 1];
            power += l * l + r * r;
            sumL += l;
            sumR += r;
            if (i >= frames) {
                l = actual[2 * (i - frames)];
                r = actual[2 * (i - frames) + 1];
                power -= l * l + r * r;
                sumL -= l;
                sumR -= r;
            }
            int start = i + 1 - frames;
            if (start < 0) continue;
            double energy = power - (sumL * sumL + sumR * sumR) / frames;
            double score = energy > expected.length * MIN_POWER
                    ? xr[start] / (size * Math.sqrt(referencePower * energy)) : -1;
            xr[start] = score;
            if (score > best) { best = score; peak = start; }
        }
        if (best < .90) return UNKNOWN;
        int runner = -1;
        for (int i = 0; i <= 2 * marginFrames; i++) {
            if (Math.abs(i - peak) >= 48 && (runner < 0 || xr[i] > xr[runner])) runner = i;
        }
        if (runner >= 0) {
            // Demand more separation when compression or noise weakens the match.
            if (best - xr[runner] < .001 + .2 * (1 - best)) return UNKNOWN;
            // A padded edge can manufacture a unique peak for a repeating waveform.
            int shift = 2 * Math.abs(peak - runner);
            if (shift <= expected.length / 2) {
                double difference = 0;
                for (int i = shift; i < expected.length; i++) {
                    double delta = expected[i] - expected[i - shift];
                    difference += delta * delta;
                }
                if (difference < .001 * referencePower) return UNKNOWN;
            }
        }
        return peak - marginFrames;
    }

    /** In-place, unscaled radix-2 FFT. The inverse scale is included in the score. */
    private static void fft(double[] real, double[] imag, boolean inverse) {
        int n = real.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double r = real[i], s = imag[i];
                real[i] = real[j]; imag[i] = imag[j];
                real[j] = r; imag[j] = s;
            }
        }
        for (int width = 2; width <= n; width <<= 1) {
            double angle = (inverse ? 2 : -2) * Math.PI / width;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            for (int first = 0; first < n; first += width) {
                double wr = 1, wi = 0;
                for (int i = first; i < first + width / 2; i++) {
                    int j = i + width / 2;
                    double r = wr * real[j] - wi * imag[j];
                    double s = wr * imag[j] + wi * real[j];
                    real[j] = real[i] - r; imag[j] = imag[i] - s;
                    real[i] += r; imag[i] += s;
                    double next = wr * cos - wi * sin;
                    wi = wr * sin + wi * cos;
                    wr = next;
                }
            }
        }
    }
}
