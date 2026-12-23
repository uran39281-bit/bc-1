package com.blackice.bc1;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONArray;
import org.json.JSONObject;

/** Diagnostic only: decode the same synthetic input without Media3, GL or a Surface.
 * The byte-buffer output and Surface output may differ; never use this to waive a failed render. */
final class HdrDecoderProbe {
    static void record(File input,String decoder,File folder) {
        JSONObject report=new JSONObject();
        try {
            report.put("decoder",decoder).put("path","MediaCodec P010 output image; no Surface");
            if(Build.VERSION.SDK_INT<33)throw new IllegalStateException("P010 Image requires API 33");
            report.put("sample",decode(input,decoder)).put("status","measured");
        } catch(Exception e) {
            try { report.put("status","unavailable").put("reason",e.toString()); }
            catch(Exception ignored) { }
        }
        Log.i("MediaQC","HDR raw decoder probe "+report);
        try { Files.write(new File(folder,"hdr-raw-decoder.json").toPath(),report.toString(2).getBytes(StandardCharsets.UTF_8)); }
        catch(Exception e){ Log.w("MediaQC","Cannot preserve HDR raw decoder report",e); }
    }
    private static JSONObject decode(File input,String decoder)throws Exception {
        MediaExtractor extractor=new MediaExtractor();
        MediaCodec codec=null;
        try {
            extractor.setDataSource(input.getAbsolutePath());
            MediaFormat format=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat f=extractor.getTrackFormat(i);
                String mime=f.getString(MediaFormat.KEY_MIME);
                if(mime!=null&&mime.startsWith("video/")){format=f;extractor.selectTrack(i);break;}
            }
            if(format==null)throw new IllegalStateException("Missing video track");
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010);
            codec=MediaCodec.createByCodecName(decoder);
            codec.configure(format,null,null,0);
            codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean eos=false;
            long deadline=SystemClock.elapsedRealtime()+10000;
            while(SystemClock.elapsedRealtime()<deadline) {
                if(!eos){
                    int in=codec.dequeueInputBuffer(5000);
                    if(in>=0){
                        ByteBuffer data=codec.getInputBuffer(in);
                        if(data==null)throw new IllegalStateException("Missing input buffer");
                        data.clear();
                        int size=extractor.readSampleData(data,0);
                        if(size<0){codec.queueInputBuffer(in,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);eos=true;}
                        else {codec.queueInputBuffer(in,0,size,extractor.getSampleTime(),0);extractor.advance();}
                    }
                }
                int out=codec.dequeueOutputBuffer(info,5000);
                if(out<0)continue;
                try {
                    if(info.size>0&&info.presentationTimeUs>=250000) {
                        Image frame=codec.getOutputImage(out);
                        if(frame==null)throw new IllegalStateException("Decoder did not expose an Image");
                        try {
                            if(frame.getFormat()!=ImageFormat.YCBCR_P010)
                                throw new IllegalStateException("Decoder output not P010: "+frame.getFormat());
                            Rect crop=frame.getCropRect();
                            if(((crop.left|crop.top|crop.width()|crop.height())&1)!=0)
                                throw new IllegalStateException("Unexpected odd P010 crop "+crop);
                            Image.Plane[] planes=frame.getPlanes();
                            if(planes.length!=3)throw new IllegalStateException("Unexpected P010 plane count "+planes.length);
                            JSONObject result=new JSONObject().put("pts_us",info.presentationTimeUs)
                                    .put("crop",crop.toString()).put("format",codec.getOutputFormat(out).toString());
                            String[] names={"Y","Cb","Cr"};
                            for(int i=0;i<3;i++){
                                int div=i==0?1:2;
                                Image.Plane plane=planes[i];
                                P010PlaneStats s=P010PlaneStats.read(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),
                                        crop.left/div,crop.top/div,crop.width()/div,crop.height()/div);
                                JSONArray rows=new JSONArray();
                                for(int r=0;r<s.rowMin.length;r++)rows.put(new JSONArray().put(s.rowMin[r]).put(s.rowMax[r]));
                                result.put(names[i],new JSONObject().put("min",s.min).put("max",s.max).put("mean",s.mean)
                                        .put("row_stride",plane.getRowStride()).put("pixel_stride",plane.getPixelStride()).put("rows",rows));
                            }
                            return result;
                        } finally { frame.close(); }
                    }
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                } finally { codec.releaseOutputBuffer(out,false); }
            }
            throw new IllegalStateException("No raw P010 output in diagnostic window");
        } finally {
            try { if(codec!=null)codec.release(); }
            finally { extractor.release(); }
        }
    }
}
