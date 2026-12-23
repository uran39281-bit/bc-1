package com.blackice.bc1.editor;

import java.nio.ByteBuffer;

/**
 * Copies one P010 plane (little-endian 16-bit samples, 10 significant bits in
 * the high bits) into tightly packed 10-bit codes for a GL integer texture.
 * Respects the buffer's position, row stride and pixel stride (2 for luma,
 * 4 for interleaved chroma), and never reads padding.
 */
final class P010Unpack {
    private P010Unpack() {}

    /**
     * @param dst destination; sample (col,row) goes to {@code dst[offset + (row*width+col)*step]}
     */
    static void plane(ByteBuffer src, int rowStride, int pixelStride, int x, int y, int width, int height,
                      short[] dst, int offset, int step) {
        if (src == null || rowStride <= 0 || pixelStride < 2 || x < 0 || y < 0 || width <= 0 || height <= 0
                || (x + (long) width - 1) * pixelStride + 2 > rowStride)
            throw new IllegalArgumentException("Invalid P010 plane geometry");
        int base = src.position();
        long last = base + (y + (long) height - 1) * rowStride + (x + (long) width - 1) * pixelStride + 1;
        if (last >= src.limit()) throw new IllegalArgumentException("P010 plane is truncated");
        if (offset < 0 || step < 1 || offset + ((long) width * height - 1) * step >= dst.length)
            throw new IllegalArgumentException("Destination too small");
        for (int r = 0; r < height; r++) {
            int row = base + (y + r) * rowStride + x * pixelStride;
            int out = offset + r * width * step;
            for (int c = 0; c < width; c++) {
                int at = row + c * pixelStride;
                int sample = (src.get(at) & 255) | (src.get(at + 1) & 255) << 8;
                dst[out + c * step] = (short) (sample >>> 6);
            }
        }
    }
}
