package com.blackice.bc1.editor;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CancellationException;

/** Decode display peaks and analysis windows separately so long songs retain cue timing. */
public final class AudioWaveform {
    private AudioWaveform() {}

    public static boolean hasAudio(Context c,String uri)throws Exception {
        MediaExtractor e=new MediaExtractor();
        try {
            e.setDataSource(c,Uri.parse(uri),null);
            return audioTrack(e)>=0;
        } finally { e.release(); }
    }

    private static int audioTrack(MediaExtractor e) {
        for(int i=0;i<e.getTrackCount();i++) {
            String mime=e.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if(mime!=null&&mime.startsWith("audio/"))return i;
        }
        return -1;
    }

    public static float[] read(Context context,String uri,long duration)throws Exception {
        return decode(context,uri,0,Math.max(1,duration),512);
    }

    public static float[] analyze(Context context,String uri,long start,long end)throws Exception {
        if(start<0 || end<=start) throw new IllegalArgumentException("Select a valid audio range.");
        long count=1+(end-start-1)/Beats.WINDOW_MS;
        if(count>1_440_000)throw new IllegalArgumentException("Trim the selected range to four hours or less.");
        return decode(context,uri,start,end,(int)count);
    }

    private static float[] decode(Context context,String uri,long start,long end,int count)throws Exception {
        MediaExtractor e=new MediaExtractor();
        MediaCodec codec=null;
        float[] peaks=new float[count];
        try {
            e.setDataSource(context,Uri.parse(uri),null);
            int track=audioTrack(e);
            if(track<0)throw new IllegalArgumentException("No audio track in this source.");
            e.selectTrack(track);
            if(start>0)e.seekTo(start*1000L,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaFormat format=e.getTrackFormat(track);
            codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0);
            codec.start();
            boolean inputEnd=false,outputEnd=false,received=false;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            int channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE),encoding=2;
            long duration=end-start,deadline=SystemClock.elapsedRealtime()+15000;
            while(!outputEnd) {
                if(Thread.currentThread().isInterrupted())throw new CancellationException();
                if(SystemClock.elapsedRealtime()>deadline)throw new IllegalStateException("Audio decoder stalled.");
                if(!inputEnd) {
                    int i=codec.dequeueInputBuffer(5000);
                    if(i>=0) {
                        ByteBuffer b=codec.getInputBuffer(i);
                        int n=e.getSampleTime()>=end*1000L?-1:e.readSampleData(b,0);
                        if(n<0){
                            codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnd=true;
                        } else {
                            codec.queueInputBuffer(i,0,n,e.getSampleTime(),0);
                            e.advance();
                        }
                    }
                }
                int o=codec.dequeueOutputBuffer(info,5000);
                if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f=codec.getOutputFormat();
                    channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):2;
                }
                if(o>=0) {
                    deadline=SystemClock.elapsedRealtime()+15000;
                    try {
                        ByteBuffer b=codec.getOutputBuffer(o).order(ByteOrder.LITTLE_ENDIAN);
                        b.position(info.offset); b.limit(info.offset+info.size);
                        int bytes=encoding==4?4:2;
                        if(channels<1 || rate<1 || (encoding!=4&&encoding!=2))
                            throw new IllegalArgumentException("Unsupported decoded audio format.");
                        for(int frame=0;b.remaining()>=bytes*channels;frame++){
                            float peak=0;
                            for(int ch=0;ch<channels;ch++){
                                float value=encoding==4?b.getFloat():b.getShort()/32768f;
                                peak=Math.max(peak,Math.abs(value));
                            }
                            long sampleUs=info.presentationTimeUs+frame*1_000_000L/rate;
                            if(sampleUs<start*1000L)continue;
                            if(sampleUs>=end*1000L){outputEnd=true;break;}
                            int bin=(int)((sampleUs/1000L-start)*count/duration);
                            peaks[bin]=Math.max(peaks[bin],peak);
                            received=true;
                        }
                        outputEnd|=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    }finally{codec.releaseOutputBuffer(o,false);}
                }
            }
            if(!received)throw new IllegalArgumentException("No audio in the selected range.");
            return peaks;
        }finally{
            if(codec!=null){try{codec.stop();}catch(Exception ignored){}codec.release();}
            e.release();
        }
    }
}
