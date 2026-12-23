package com.blackice.bc1;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

/** Guards Film Grain's default against disappearing in prepared-preview and export H.264. */
public final class FilmGrainCodecTest {
    private static Path findShader(Path start) throws IOException {
        for (Path base = start.toAbsolutePath().normalize(); base != null; base = base.getParent()) {
            Path moduleAsset = base.resolve("src/main/assets/shaders/video.frag");
            if (Files.isRegularFile(moduleAsset)) return moduleAsset;
            Path projectAsset = base.resolve("app/src/main/assets/shaders/video.frag");
            if (Files.isRegularFile(projectAsset)) return projectAsset;
            Path repositoryAsset = base.resolve("BC-1/app/src/main/assets/shaders/video.frag");
            if (Files.isRegularFile(repositoryAsset)) return repositoryAsset;
        }
        throw new IOException("Cannot find the Film Grain shader from " + start.toAbsolutePath());
    }

    private static String shader(Path start) throws Exception {
        return new String(Files.readAllBytes(findShader(start)), StandardCharsets.UTF_8);
    }

    @Test public void defaultGrainCoversAtLeastTwoSourceTexels() throws Exception {
        String source = shader(Paths.get(System.getProperty("user.dir")));
        int at = source.indexOf("if(e==42){");
        int end = source.indexOf("#endif", at);
        assertTrue("Missing guarded Film Grain shader", at >= 0 && end > at);
        String grain = source.substring(at, end);
        assertTrue("One-pixel grain was averaged toward bypass by the shipping 4:2:0 encoder",
                grain.contains("float gs=2.0*exp2((uParams.x-.5)*4.0)"));
        assertFalse("Do not restore the one-pixel default that failed real Play QC",
                grain.contains("float gs=exp2((uParams.x-.5)*4.0)"));
    }

    @Test public void shaderLookupWorksFromGradleModuleDirectory() throws Exception {
        Path project = findShader(Paths.get(System.getProperty("user.dir"))).getParent();
        for (int i = 0; i < 4; i++) project = project.getParent();
        assertTrue("Test must model Gradle's app-module working directory",
                project.getFileName().toString().equals("app"));
        assertTrue(shader(project).contains("if(e==42){"));
    }

    @Test public void grainPhaseIsQuantizedToSourceFrames() throws Exception {
        String source = shader(Paths.get(System.getProperty("user.dir")));
        int at = source.indexOf("if(e==42){");
        int end = source.indexOf("#endif", at);
        assertTrue("Missing guarded Film Grain shader", at >= 0 && end > at);
        String grain = source.substring(at, end);
        assertTrue("Film Grain must use a deterministic frame phase across Play and export",
                grain.contains("float gf=floor(uTime*30.0*gt+0.5)"));
        assertFalse("Continuous time makes tiny renderer timestamp differences choose unrelated noise",
                grain.contains("fract(uTime*7.13*gt)"));
        assertFalse("Continuous time makes tiny renderer timestamp differences choose unrelated noise",
                grain.contains("fract(uTime*3.7*gt)"));
    }
}
