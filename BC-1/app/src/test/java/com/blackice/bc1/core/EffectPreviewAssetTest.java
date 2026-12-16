package com.blackice.bc1.core;

import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** A shader/catalog change must regenerate its demonstrations before an APK can pass QC. */
public class EffectPreviewAssetTest {
    private File appRoot() {
        for(String root:new String[]{".","app","BC-1/app"}) {
            File dir=new File(root);
            if(new File(dir,"src/main/assets/effect-previews/manifest.json").isFile())return dir.getAbsoluteFile();
        }
        throw new AssertionError("Effect previews are missing");
    }
    private static String sha(byte[] bytes)throws Exception {
        StringBuilder text=new StringBuilder();
        for(byte value:MessageDigest.getInstance("SHA-256").digest(bytes))text.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
        return text.toString();
    }
    private JSONObject manifest(File root)throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File(root,"src/main/assets/effect-previews/manifest.json").toPath()),java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test public void everyStoredEffectHasItsOwnVerifiedLoopAtTheRealDefaultSettings()throws Exception {
        File root=appRoot(),assets=new File(root,"src/main/assets/effect-previews");JSONObject manifest=manifest(root);
        assertEquals(192,manifest.getInt("width"));assertEquals(108,manifest.getInt("height"));assertEquals(3000,manifest.getInt("durationMs"));
        JSONArray effects=manifest.getJSONArray("effects");assertEquals(EffectCatalog.count()-1,effects.length());
        Set<Integer> ids=new HashSet<>();Set<String> sources=new HashSet<>();long total=0;
        for(int i=0;i<effects.length();i++) {
            JSONObject effect=effects.getJSONObject(i);int id=effect.getInt("id");
            assertTrue(EffectCatalog.valid(id)&&id>0);assertTrue(ids.add(id));
            assertEquals(EffectCatalog.name(id),effect.getString("name"));
            assertEquals(EffectCatalog.defaultStrength(id),effect.getDouble("strength"),1e-6);
            JSONArray parameters=effect.getJSONArray("params");float[] expected=EffectCatalog.resolve(id,null);
            for(int p=0;p<expected.length;p++)assertEquals(EffectCatalog.name(id)+" control "+p,expected[p],parameters.getDouble(p),1e-6);
            String stem=String.format(java.util.Locale.ROOT,"effect-%03d",id);
            assertEquals(stem+".gif",effect.getString("gif"));assertEquals(stem+".webp",effect.getString("poster"));
            byte[] gif=Files.readAllBytes(new File(assets,effect.getString("gif")).toPath());
            byte[] poster=Files.readAllBytes(new File(assets,effect.getString("poster")).toPath());
            assertEquals(effect.getString("sha256"),sha(gif));assertEquals(effect.getString("posterSha256"),sha(poster));
            assertEquals("GIF89a",new String(gif,0,6,java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(192,(gif[6]&255)|((gif[7]&255)<<8));assertEquals(108,(gif[8]&255)|((gif[9]&255)<<8));
            assertEquals(3000,effect.getInt("durationMs"));assertEquals(0,effect.getInt("loop"));assertTrue(effect.getBoolean("firstLastFramesIdentical"));
            assertTrue(effect.getInt("frameCount")>1);assertTrue(effect.getJSONObject("comparison").getDouble("meanAbsoluteDifferenceRgb255")>0);
            sources.add(effect.getJSONObject("source").getString("file"));total+=gif.length+poster.length;
        }
        for(int id=1;id<EffectCatalog.count();id++)assertTrue("Missing "+EffectCatalog.name(id),ids.contains(id));
        assertEquals("All supplied 16:9 photos contribute",20,sources.size());assertTrue("Previews stay under 10 MiB",total<10L*1024*1024);
    }

    @Test public void previewsAreGeneratedFromTheExactShippingShadersAndCatalog()throws Exception {
        File root=appRoot();JSONObject hashes=manifest(root).getJSONObject("sourceHashes");
        for(Iterator<String> keys=hashes.keys();keys.hasNext();) {
            String path=keys.next();File source=new File(root.getCanonicalFile().getParentFile(),path);
            assertEquals("Regenerate effect previews after changing "+path,hashes.getString(path),sha(Files.readAllBytes(source.toPath())));
        }
        assertTrue(hashes.has("app/src/main/assets/shaders/video.frag"));
        assertTrue(hashes.has("app/src/main/java/com/blackice/bc1/core/EffectCatalog.java"));
        assertTrue(hashes.has("app/src/main/java/com/blackice/bc1/core/LayerShader.java"));
    }
}
