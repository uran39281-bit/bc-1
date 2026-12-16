package com.blackice.bc1.core;

/**
 * Streaming linear-interpolation resampler for interleaved stereo float PCM. Pure Java.
 * Playback speed is folded into the ratio except for audio already time-stretched by PitchSource.
 */
public final class Resampler {
    /** Pulls interleaved stereo frames at the source rate. Returns frames read, or −1 at the end. */
    public interface Source { int read(float[] stereo, int maxFrames) throws Exception; }

    private final Source source;
    private final double step;
    private float[] buffer = new float[2 * 4096];
    private int frames;          // valid frames in buffer
    private double position;     // fractional read position in buffer frames
    private boolean ended;

    public Resampler(Source source, int sourceRate, int outputRate, double speed) {
        if (sourceRate <= 0 || outputRate <= 0 || !(speed > 0)) throw new IllegalArgumentException("Invalid resampling rates.");
        this.source = source;
        step = sourceRate * speed / outputRate;
    }

    public double step() { return step; }

    /** Fills up to {@code maxFrames} output frames. Returns the frames written; fewer only at the end. */
    public int read(float[] out, int maxFrames) throws Exception {
        int written = 0;
        while (written < maxFrames) {
            int i = (int) position;
            if (i + 1 >= frames) {
                if (!refill()) {
                    // The final source frame is emitted only when a step lands on it exactly.
                    int j = (int) position; // refill may have shifted the buffer
                    if (j == frames - 1 && position == j) { out[written * 2] = buffer[j * 2]; out[written * 2 + 1] = buffer[j * 2 + 1]; written++; position += step; continue; }
                    break;
                }
                continue;
            }
            float t = (float) (position - i);
            out[written * 2] = buffer[i * 2] + (buffer[i * 2 + 2] - buffer[i * 2]) * t;
            out[written * 2 + 1] = buffer[i * 2 + 1] + (buffer[i * 2 + 3] - buffer[i * 2 + 1]) * t;
            written++;
            position += step;
        }
        return written;
    }

    /** Discards consumed frames and appends more source frames. False once nothing more can be read. */
    private boolean refill() throws Exception {
        if (ended) return false;
        int keep = Math.max(0, Math.min(frames, frames - (int) position));
        int drop = frames - keep;
        if (drop > 0) {
            System.arraycopy(buffer, drop * 2, buffer, 0, keep * 2);
            frames = keep; position -= drop;
        }
        if (frames * 2 + 2 * 1024 > buffer.length) {
            float[] grown = new float[buffer.length * 2];
            System.arraycopy(buffer, 0, grown, 0, frames * 2);
            buffer = grown;
        }
        int room = (buffer.length / 2) - frames;
        float[] chunk = new float[room * 2];
        int n;
        do { n = source.read(chunk, room); } while (n == 0);
        if (n < 0) { ended = true; return false; }
        System.arraycopy(chunk, 0, buffer, frames * 2, n * 2);
        frames += n;
        return true;
    }

    /** Fold multichannel PCM into stereo. Android channel-mask order determines sample order. */
    public static int toStereo(float[] in, int frames, int channels, float[] out) {
        return toStereo(in,frames,channels,0,out);
    }

    public static int toStereo(float[] in, int frames, int channels, int mask, float[] out) {
        if(channels<1 || channels>32)throw new IllegalArgumentException("Invalid channel count.");
        if(channels==2){System.arraycopy(in,0,out,0,frames*2);return frames;}
        if(channels==1){for(int i=frames-1;i>=0;i--)out[i*2]=out[i*2+1]=in[i];return frames;}
        // A decoder may not report a mask. Use common Android speaker layouts when possible.
        if((mask&3)!=0 || Integer.bitCount(mask)!=channels){
            switch(channels){
                case 3: mask=0x1c;break;   // L R C
                case 4: mask=0xcc;break;   // Quad
                case 5: mask=0xdc;break;   // 5.0
                case 6: mask=0xfc;break;   // 5.1
                case 7: mask=0x4fc;break;  // 6.1
                case 8: mask=0x18fc;break; // 7.1
                default:mask=0;
            }
        }
        float[] left=new float[channels], right=new float[channels];
        float lSum=0,rSum=0;
        for(int i=0;i<channels;i++){
            int speaker=Integer.lowestOneBit(mask);mask&=mask-1;
            switch(speaker){
                case 4:left[i]=1;break;
                case 8:right[i]=1;break;
                case 16:left[i]=right[i]=.70710678f;break; // dialogue
                case 32:break; // omit the dedicated low-frequency channel
                case 64:case 256:case 2048:left[i]=.70710678f;break;
                case 128:case 512:case 4096:right[i]=.70710678f;break;
                default:left[i]=right[i]=.5f;
            }
            lSum+=left[i];rSum+=right[i];
        }
        float norm=1f/Math.max(1f,Math.max(lSum,rSum));
        for(int i=0;i<frames;i++){
            float l=0,r=0;
            for(int j=0;j<channels;j++){
                float sample=in[i*channels+j];l+=sample*left[j];r+=sample*right[j];
            }
            out[i*2]=l*norm;out[i*2+1]=r*norm;
        }
        return frames;
    }

    /** Hard limiter so summed sources never wrap when converted to 16-bit. */
    public static float clamp(float v) { return v > 1f ? 1f : v < -1f ? -1f : v; }
}
