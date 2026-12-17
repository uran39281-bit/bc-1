package com.blackice.bc1.editor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read a standalone IRIDAS or Resolve 1D or 3D LUT, including non-unit input domains.
 * Convert to a bounded, portable SDR RGB atlas once at import. No URI is persisted.
 */
final class CubeLut {
    private CubeLut() {}
    private static final java.util.regex.Pattern SPACE = java.util.regex.Pattern.compile("\\s+");
    private static final int MAX_CHARS = 32 * 1024 * 1024;
    private static final int MAX_LINE = 4096;

    static JSONObject read(InputStream source) throws IOException, JSONException {
        if (source == null) throw new IOException("Could not open this LUT.");
        BufferedReader in = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8));
        StringBuilder line = new StringBuilder();
        int n = 0, count = 0, bytes = 0;
        boolean one = false;
        float[] lo = {0,0,0}, hi = {1,1,1}, table = null;
        while (true) {
            line.setLength(0);
            int c;
            while ((c = in.read()) != -1) {
                if (++bytes > MAX_CHARS) throw new IOException("The LUT file is too large.");
                if (c == '\n' || c == '\r') break;
                if (line.length() == MAX_LINE) throw new IOException("The LUT contains an oversized line.");
                if (c != 0xfeff) line.append((char)c);
            }
            if (line.length() == 0 && c == -1) break;
            int comment = line.indexOf("#");
            if (comment >= 0) line.setLength(comment);
            String s = line.toString().trim();
            if (s.isEmpty()) continue;
            String[] row = SPACE.split(s, 4);
            switch (row[0]) {
                case "TITLE": break;
                case "LUT_1D_SIZE":
                case "LUT_3D_SIZE":
                    if (table != null || row.length != 2)
                        throw new IOException("Choose a single 1D or 3D .cube LUT.");
                    one = row[0].equals("LUT_1D_SIZE");
                    try { n = Integer.parseInt(row[1]); }
                    catch (NumberFormatException e) { throw new IOException("Invalid LUT size."); }
                    if (n < 2 || n > (one ? 65536 : 65))
                        throw new IOException("Use a 3D LUT up to 65³ or a 1D LUT up to 65,536 entries.");
                    table = new float[3 * (one ? n : n*n*n)];
                    break;
                case "LUT_1D_INPUT_RANGE":
                case "LUT_3D_INPUT_RANGE":
                    if (row.length != 3 || count != 0) throw new IOException("Invalid LUT range.");
                    Arrays.fill(lo, number(row[1]));
                    Arrays.fill(hi, number(row[2]));
                    break;
                case "DOMAIN_MIN":
                case "DOMAIN_MAX":
                    if (row.length != 4 || count != 0) throw new IOException("Invalid LUT domain.");
                    float[] endpoint = row[0].equals("DOMAIN_MIN") ? lo : hi;
                    for (int i=0; i<3; i++) endpoint[i] = number(row[i+1]);
                    break;
                default:
                    if (row.length != 3 || table == null || count >= table.length)
                        throw new IOException("Choose a valid .cube file with RGB rows.");
                    for (String value : row) table[count++] = number(value);
            }
        }
        if (table == null || count != table.length) throw new IOException("Incomplete .cube file.");
        for (int i=0; i<3; i++) if (hi[i] <= lo[i]) throw new IOException("Invalid LUT input domain.");
        int edge = (one || n > GradeLut.EDGE || lo[0]!=0 || lo[1]!=0 || lo[2]!=0 ||
                     hi[0]!=1 || hi[1]!=1 || hi[2]!=1) ? GradeLut.EDGE : n;
        byte[] rgb = new byte[3*edge*edge*edge];
        int out = 0;
        for (int b=0; b<edge; b++) for (int g=0; g<edge; g++) for (int r=0; r<edge; r++) {
            float x = position(r, edge, lo[0], hi[0], n);
            float y = position(g, edge, lo[1], hi[1], n);
            float z = position(b, edge, lo[2], hi[2], n);
            for (int i=0; i<3; i++) {
                float value = one ? linear(table, n, i, i==0 ? x : i==1 ? y : z)
                                  : trilinear(table, n, i, x,y,z);
                rgb[out++] = (byte)GradeLut.byteValue(value);
            }
        }
        return new JSONObject().put("size",edge).put("source",one ? "1D" : "3D")
                .put("sourceSize",n).put("data",Base64.getUrlEncoder().encodeToString(rgb));
    }

    private static float number(String value) throws IOException {
        try {
            float f = Float.parseFloat(value);
            if (Float.isFinite(f) && Math.abs(f) <= 65536) return f;
        } catch (NumberFormatException ignored) {}
        throw new IOException("The LUT contains an invalid number.");
    }

    private static float position(int index, int edge, float lo, float hi, int n) {
        return GradeLut.clamp((index/(float)(edge-1) - lo) / (hi-lo)) * (n-1);
    }

    private static float linear(float[] values, int n, int c, float x) {
        int i = Math.min(n-2, (int)x);
        return values[i*3+c]*(1-x+i) + values[(i+1)*3+c]*(x-i);
    }

    private static float trilinear(float[] table, int n, int c, float x, float y, float z) {
        int i=Math.min(n-2,(int)x), j=Math.min(n-2,(int)y), k=Math.min(n-2,(int)z);
        float sum=0;
        for(int dz=0;dz<2;dz++) for(int dy=0;dy<2;dy++) for(int dx=0;dx<2;dx++) {
            int offset = ((k+dz)*n*n+(j+dy)*n+i+dx)*3+c;
            sum += table[offset] * (dx==0?1-x+i:x-i) * (dy==0?1-y+j:y-j) * (dz==0?1-z+k:z-k);
        }
        return sum;
    }
}
