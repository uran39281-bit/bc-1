package com.blackice.bc1;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.core.ExportSpan;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.bc.BcExporter;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class RangeOutputTest {
    @Test public void rangeStartsAtZeroIncludesLastFrameAndLeavesProjectIntact() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        EditProject p=new EditProject();
        p.frameRate=60;
        EditProject.Overlay title=new EditProject.Overlay();
        title.startMs=70000;title.endMs=104000;
        title.text="Highlight";p.overlays.add(title);
        EditProject.Overlay bars=ShapeCatalog.create(ShapeCatalog.CINEMA,71000);
        bars.endMs=103000;p.overlays.add(bars);
        String before=ProjectStore.encode(p);
        File output=new File(context.getFilesDir(),"qa/v1514-highlight.mp4");
        output.getParentFile().mkdirs();output.delete();
        new BcExporter(context,p,180,new AtomicBoolean(),percent->{})
            .range(ExportSpan.of(p.durationMs(),72000,102000)).export(output);
        assertEquals(before,ProjectStore.encode(p));
        MediaExtractor probe=new MediaExtractor();
        try{
            probe.setDataSource(output.getPath());
            int frames=0;long first=Long.MAX_VALUE,last=-1;
            for(int i=0;i<probe.getTrackCount();i++){
                if(!probe.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/"))continue;
                probe.selectTrack(i);
                while(probe.getSampleTrackIndex()==i){
                    first=Math.min(first,probe.getSampleTime());last=Math.max(last,probe.getSampleTime());
                    frames++;if(!probe.advance())break;
                }
                break;
            }
            assertEquals(1800,frames);assertEquals(0,first);assertEquals(29983333,last,1);
        }finally{probe.release();}
    }
}
