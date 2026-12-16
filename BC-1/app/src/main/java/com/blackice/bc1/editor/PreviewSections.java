package com.blackice.bc1.editor;

import android.content.Context;
import com.blackice.bc1.core.*;
import com.blackice.bc1.engine.bc.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Render independent sections, joining them on the player's continuous time axis. */
final class PreviewSections {
    private static final long LIMIT=512L*1024*1024, MARGIN=64L*1024*1024;
    static File[] build(Context context,EditProject project,File dir,AtomicBoolean stop,java.util.function.IntConsumer progress)throws Exception{
        PreviewIdentity identity=new PreviewIdentity(project);
        int count=identity.count();
        ExportPlanner.Plan plan=ExportPlanner.fixed(project.previewHeight,project.frameRate,VideoCodec.H264,project.ratioName()).withBitrate(2000000);
        if(count>250||plan.estimatedBytes(project.durationMs())>LIMIT*3/4||HdrCheck.anyHdr(context,project))return null;
        File[] parts=new File[count];Set<File> pinned=new HashSet<>();
        for(int i=0;i<count;i++){parts[i]=new File(dir,identity.part(i)+".mp4");pinned.add(parts[i]);}
        File[] older=dir.listFiles(f->f.isFile()&&f.getName().endsWith(".mp4")&&!f.getName().contains(".part."));
        if(older!=null){
            Arrays.sort(older,Comparator.comparingLong(File::lastModified));
            long bytes=0;for(File f:older)if(!pinned.contains(f))bytes+=f.length();
            long reserve=plan.estimatedBytes(project.durationMs());
            for(File f:older)if(!pinned.contains(f)&&(bytes+reserve>LIMIT||dir.getUsableSpace()<MARGIN+reserve)){
                long n=f.length();if(f.delete())bytes-=n;
            }
        }
        int first=Math.max(0,Math.min(count-1,(int)(project.playheadMs/PreviewIdentity.PART_MS)));
        long size=0;
        for(int order=0;order<count;order++){
            if(stop.get())throw new java.util.concurrent.CancellationException();
            int i=(order+first)%count;File dst=parts[i];
            if(!dst.isFile()||dst.length()==0){
                File tmp=new File(dir,UUID.randomUUID()+".part.mp4");
                int step=order;
                try{
                    if(dir.getUsableSpace()<MARGIN)throw new IOException("Free space to prepare playback.");
                    ExportSpan span=ExportSpan.of(project.durationMs(),i*PreviewIdentity.PART_MS,identity.end(i));
                    new BcExporter(context,project,plan,stop,p->progress.accept((step*100+p)/count))
                        .previewSemantics(true).range(span).export(tmp);
                    if(stop.get())throw new java.util.concurrent.CancellationException();
                    if(!tmp.renameTo(dst))throw new IOException("Cannot save preview section.");
                }finally{tmp.delete();}
            }
            dst.setLastModified(System.currentTimeMillis());size+=dst.length();
            if(size>LIMIT)throw new IOException("Preview exceeds the cache. Lower preview resolution.");
            progress.accept((order+1)*100/count);
        }
        return parts;
    }
}
