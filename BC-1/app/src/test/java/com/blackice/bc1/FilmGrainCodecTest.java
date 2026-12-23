package com.blackice.bc1;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Guards Film Grain's default against disappearing in prepared-preview and export H.264. */
public final class FilmGrainCodecTest {
    private static String shader() throws Exception {
        File file = new File("app/src/main/assets/shaders/video.frag");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void defaultGrainCoversAtLeastTwoSourceTexels() throws Exception {
        String source = shader();
        int at = source.indexOf("if(e==42){");
        int end = source.indexOf("#endif", at);
        assertTrue("Missing guarded Film Grain shader", at >= 0 && end > at);
        String grain = source.substring(at, end);
        assertTrue("One-pixel grain was averaged toward bypass by the shipping 4:2:0 encoder",
                grain.contains("float gs=2.0*exp2((uParams.x-.5)*4.0)"));
        assertFalse("Do not restore the one-pixel default that failed real Play QC",
                grain.contains("float gs=exp2((uParams.x-.5)*4.0)"));
    }
}
