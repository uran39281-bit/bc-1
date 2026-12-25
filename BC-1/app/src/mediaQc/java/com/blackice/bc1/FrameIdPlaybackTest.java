package com.blackice.bc1;

import android.app.Instrumentation;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Extra frame-counter probe, independent of the baseline case matrix. */
@RunWith(AndroidJUnit4.class)
public final class FrameIdPlaybackTest {
    @Test public void preparedPlaybackFrameIdentity() throws Exception {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        File source=new File(inst.getTargetContext().getFilesDir(),"qc-frame-id.mp4");
        try(InputStream in=inst.getContext().getAssets().open("qc-frame-id.mp4");
            FileOutputStream out=new FileOutputStream(source)) {
            byte[] bytes=new byte[8192]; int n;
            while((n=in.read(bytes))!=-1)out.write(bytes,0,n);
        }
        File dir=new File(inst.getTargetContext().getFilesDir(),"qa/diagnostics/frame-identity");
        assertTrue("Fresh frame identity evidence",dir.mkdirs());
        new VisualMediaCase(inst).probeFrameIdentity(source,dir);
        File fractional=new File(dir.getParentFile(),"frame-identity-fractional");
        assertTrue("Fresh fractional frame identity evidence",fractional.mkdirs());
        new VisualMediaCase(inst).probeFrameIdentity(source,fractional,99);
    }
}
