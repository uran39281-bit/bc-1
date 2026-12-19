package com.blackice.bc1;

/** Shared RGB block metric for qualification and non-qualifying diagnostics. */
final class VisualFrameMetrics {
    static final int WIDTH = 160, HEIGHT = 90;
    private VisualFrameMetrics() {}

    static double distance(int[] a, int[] b, boolean border) {
        if (a.length != WIDTH * HEIGHT || b.length != WIDTH * HEIGHT)
            throw new IllegalArgumentException("Wrong comparison grid");
        double sum = 0;
        int count = 0;
        for (int y = 0; y < HEIGHT; y += 2) for (int x = 0; x < WIDTH; x += 2) {
            boolean edge = x == 0 || y == 0 || x == WIDTH - 2 || y == HEIGHT - 2;
            if (edge != border) continue;
            int i = y * WIDTH + x;
            for (int k = 0; k < 24; k += 8) {
                int delta = 0;
                for (int p = 0; p < 4; p++) {
                    int offset = i + (p / 2) * WIDTH + p % 2;
                    delta += ((a[offset] >>> k) & 255) - ((b[offset] >>> k) & 255);
                }
                sum += delta * delta / 16.0;
                count++;
            }
        }
        return Math.sqrt(sum / count);
    }
}
