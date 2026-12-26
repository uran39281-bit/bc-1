package com.blackice.bc1.editor;

import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Versioned JSON, atomic writes and one file per project; v0.3 sessions stay untouched. */
public final class ProjectStore {
    static JSONObject writeTextPath(TextPath p)throws JSONException{
        return p==null?null:new JSONObject().put("bend",p.bend).put("offset",p.offset).put("reverse",p.reverse);
    }
    static TextPath readTextPath(JSONObject p)throws JSONException{
        return p==null?null:new TextPath((float)p.getDouble("bend"),(float)p.getDouble("offset"),p.getBoolean("reverse"));
    }
    // AtomicFile has no locking of its own. openRead() may discard another instance's active
    // .new file, so every project transaction shares this process-wide, reentrant lock.
    static final Object FILE_LOCK = new Object();
    private final File directory, cacheDirectory;
    private final boolean templates;
    public ProjectStore(Context context) { this(context,false); }
    /** Reuse the project codec and atomic writes. Templates never enter recents or consume a project slot. */
    public static ProjectStore templates(Context context) { return new ProjectStore(context,true); }
    private ProjectStore(Context context,boolean templates) {
        this.templates=templates;
        cacheDirectory=context.getCacheDir();
        directory=new File(context.getFilesDir(),templates?"templates-v1":"projects-v1");
        directory.mkdirs();
    }
    public void save(EditProject p) throws IOException, JSONException {
        synchronized (FILE_LOCK) {
            if(new File(directory,p.id+".deleted").exists())throw new IOException("This project was deleted and cannot be overwritten by a pending save.");
            File existing=new File(directory,p.id+".json");
            if(!existing.exists()){
                File[] records=directory.listFiles((d,n)->n.endsWith(".json"));
                if(records==null)throw new IOException("Project storage is unavailable.");
                if(records.length>=99)throw new IOException(templates?"Template limit reached (99). Delete a template to make room.":"Project limit reached (99). Delete a project before creating, importing or duplicating another. Existing projects are kept.");
                if(p.name==null||p.name.isBlank()){
                    Set<String> names=new HashSet<>();for(File record:records)try{names.add(load(record.getName().replace(".json","")).name);}catch(Exception ignored){}
                    for(int i=1;i<=99;i++){String name=String.format(Locale.ROOT,"ICE_%02d",i);if(!names.contains(name)){p.name=name;break;}}
                }
            }
            String json=encode(p);EditProject verified=decode(json);if(!p.id.equals(verified.id))throw new IOException("Project identity validation failed");File old=new File(directory,p.id+".json"),backup=new File(directory,p.id+".v1-backup");
            if(old.isFile()){byte[] bytes=new AtomicFile(old).readFully();try{int schema=new JSONObject(new String(bytes,StandardCharsets.UTF_8)).optInt("schema");backup=new File(directory,p.id+".v"+schema+"-backup");if(schema<EditProject.SCHEMA&&!backup.exists())java.nio.file.Files.write(backup.toPath(),bytes);}catch(JSONException ignored){}}
            AtomicFile file=new AtomicFile(new File(directory,p.id+".json"));
            FileOutputStream stream=null;
            try { stream=file.startWrite(); stream.write(json.getBytes(StandardCharsets.UTF_8)); stream.getFD().sync();file.finishWrite(stream); }
            catch(IOException e) { if(stream!=null) file.failWrite(stream); throw e; }
        }
    }
    public EditProject load(String id) throws IOException,JSONException {
        synchronized (FILE_LOCK) {
            if(id==null || !id.matches("[a-zA-Z0-9-]{1,80}")) throw new IOException("Invalid project ID");
            return decode(new String(new AtomicFile(new File(directory,id+".json")).readFully(),StandardCharsets.UTF_8));
        }
    }
    public static final class Entry {
        public final String id,name;
        Entry(String id,String name) { this.id=id; this.name=name; }
    }
    public List<Entry> recent() {
        synchronized (FILE_LOCK) {
            List<Entry> result=new ArrayList<>(); File[] files=directory.listFiles((d,n)->n.endsWith(".json"));
            if(files==null) return result;
            Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
            for(File f:files) try { EditProject p=load(f.getName().replace(".json","")); result.add(new Entry(p.id,p.name)); }
            catch(Exception ignored) { /* A damaged file is retained for recovery, never overwritten. */ }
            return result;
        }
    }
    /** Browser rows retain damaged files as visible, recoverable entries. Call off the UI thread. */
    public static final class BrowserEntry {
        public final String id, name, error;
        public final long edited;
        public final EditProject project;
        BrowserEntry(String id, String name, long edited, EditProject project, String error) {
            this.id=id; this.name=name; this.edited=edited; this.project=project; this.error=error;
        }
    }
    public List<BrowserEntry> browser() throws IOException {
        synchronized (FILE_LOCK) {
            File[] files=directory.listFiles((d,n)->n.endsWith(".json"));
            if(files==null) throw new IOException("Project storage is unavailable. Try again.");
            List<BrowserEntry> result=new ArrayList<>();
            for(File f:files) {
                String id=f.getName().substring(0,f.getName().length()-5);
                try { EditProject p=load(id); result.add(new BrowserEntry(id,p.name,f.lastModified(),p,null)); }
                catch(Exception e) { result.add(new BrowserEntry(id,"Unavailable project",f.lastModified(),null,"Project file is damaged or unsupported. Original retained.")); }
            }
            result.sort((a,b)->Long.compare(b.edited,a.edited)); return result;
        }
    }
    /** Display-only data, scoped to this browser instance. Project operations still read the original. */
    public static final class Summary {
        public final String id,name,searchName,error,ratio;
        public final long edited,duration;
        public final int fps;
        public final boolean canFrame;
        private final long inode,size;
        private final String sourceUri;
        private final boolean sourceImage;
        private final long sourceIn;
        Summary(String id,File file,long inode,EditProject document){
            this.id=id;this.inode=inode;edited=file.lastModified();size=file.length();
            name=document==null?"Unavailable project":document.name;
            searchName=name.toLowerCase(Locale.ROOT);
            error=document==null?"Project file is damaged or unsupported. Original retained.":null;
            ratio=document==null?"":document.ratioName();
            fps=document==null?0:document.frameRate;
            duration=document==null?0:document.durationMs();
            EditProject.Clip first=null;boolean main=false;
            if(document!=null){
                for(EditProject.Clip clip:document.clips)if(!clip.audioOnly){
                    if(first==null)first=clip;
                    if(clip.track==0&&clip.parentId==null)main=true;
                }
                if(first==null)for(EditProject.Clip clip:document.library)if(!clip.audioOnly){first=clip;break;}
            }
            canFrame=main;sourceUri=first==null?null:first.uri;
            sourceImage=first!=null&&first.image;sourceIn=first==null?0:first.inMs;
        }
        public EditProject.Clip thumbnail(){
            if(sourceUri==null)return null;
            EditProject.Clip clip=new EditProject.Clip();
            clip.uri=sourceUri;clip.inMs=sourceIn;clip.image=sourceImage;return clip;
        }
    }
    private final Map<String,Summary> cards=new HashMap<>();
    /** Android AtomicFile replaces the inode on commit. Also check timestamps, length and
     * pending backup recovery. A changed or unreadable file is always examined afresh. */
    public List<Summary> summaries()throws IOException{
        synchronized(FILE_LOCK){
            File[] files=directory.listFiles((d,n)->n.endsWith(".json"));
            if(files==null)throw new IOException("Project storage is unavailable. Try again.");
            Map<String,Summary> next=new HashMap<>();
            for(File file:files){
                String id=file.getName().substring(0,file.getName().length()-5);
                long inode=0;
                try{inode=android.system.Os.stat(file.getPath()).st_ino;}catch(android.system.ErrnoException ignored){}
                Summary card=cards.get(id);
                if(card==null||card.error!=null||inode==0||card.inode!=inode||card.edited!=file.lastModified()
                        ||card.size!=file.length()||new File(file+".bak").exists()){
                    try{card=new Summary(id,file,inode,load(id));}
                    catch(Exception damaged){card=new Summary(id,file,inode,null);}
                }
                next.put(id,card);
            }
            cards.clear();cards.putAll(next);
            List<Summary> result=new ArrayList<>(cards.values());
            result.sort((a,b)->Long.compare(b.edited,a.edited));return result;
        }
    }

    public void rename(String id,String name) throws Exception {
        synchronized (FILE_LOCK) {
            if(name==null || name.isBlank() || name.length()>120) throw new IOException("Use a name from 1 to 120 characters.");
            EditProject p=load(id);p.name=name.trim();save(p);
        }
    }
    public EditProject duplicate(String id) throws Exception {
        synchronized (FILE_LOCK) {
            EditProject p=load(id);p.id=UUID.randomUUID().toString();
            p.name=p.name.substring(0,Math.min(113,p.name.length()))+" (copy)";save(p);return p;
        }
    }
    /** Delete only project-owned records. Shared media copies and original sources remain intact. */
    public void delete(String id) throws IOException {
        synchronized (FILE_LOCK) {
            if(id==null || !id.matches("[a-zA-Z0-9-]{1,80}")) throw new IOException("Invalid project ID");
            File record=new File(directory,id+".json");
            if(!record.isFile()) throw new IOException(templates?"Template no longer exists.":"Project no longer exists.");
            if(templates) {
                // A saved template has no editing session, preview cache or recovery checkpoints.
                new AtomicFile(record).delete();
                if(record.exists())throw new IOException("Could not delete the template.");
                return;
            }
            // Proxy keys include project identity; duplicates have different keys even when media is shared.
            String previewKey=null;
            try { previewKey=new PreviewIdentity(load(id)).whole();
            } catch(Exception ignored) { /* A damaged project can still be deleted. */ }
            File tombstone=new File(directory,id+".deleted");if(!tombstone.createNewFile()&&!tombstone.exists())throw new IOException("Could not record deletion.");
            if(!record.delete()){tombstone.delete();throw new IOException("Could not delete project.");}
            File recoveryDir=new File(directory.getParentFile(),"project-recovery-v1");for(String suffix:new String[]{".current",".previous"})new AtomicFile(new File(recoveryDir,id+suffix)).delete();
            if(previewKey!=null){
                final String key=previewKey;
                File[] previews=new File(cacheDirectory,"bc1-preview-v12").listFiles((d,n)->
                    n.equals(key+".mp4")||n.equals(key+".part.mp4")||(n.startsWith(key+".")&&n.endsWith(".part.mp4")));
                if(previews!=null)for(File proxy:previews)if(!proxy.delete())throw new IOException("Project deleted, but its temporary preview could not be removed.");
            }
            File[] companions=directory.listFiles((d,n)->n.equals(id+".json.bak") || n.equals(id+".json.new") || n.matches(java.util.regex.Pattern.quote(id)+"\\.v[0-9]+-backup"));
            if(companions!=null)for(File f:companions)if(!f.delete())throw new IOException("Project deleted, but a recovery file could not be removed.");
        }
    }
    public static String encode(EditProject p) throws JSONException {
        // Anything on the timeline is also listed in the media bin.
        p.ensureLibrary(); p.validate(); JSONObject j=new JSONObject(); j.put("appliedCaptionJobId",p.appliedCaptionJobId).put("schema",EditProject.SCHEMA).put("id",p.id).put("name",p.name)
                .put("portrait",p.portrait).put("canvasRatio",p.canvasRatio).put("previewHeight",p.previewHeight).put("playheadMs",p.playheadMs)
                .put("frameRate",p.frameRate).put("loopInMs",p.loopInMs).put("loopOutMs",p.loopOutMs);
        JSONArray tracks=new JSONArray();
        for(EditProject.Track t:p.tracks) tracks.put(new JSONObject().put("name",t.name).put("color",t.color).put("hidden",t.hidden).put("solo",t.solo)
                .put("locked",t.locked).put("muted",t.muted).put("collapsed",t.collapsed));
        j.put("tracks",tracks); JSONArray markers=new JSONArray(); for(long m:p.markers) markers.put(m); j.put("markers",markers);
        JSONArray landmarks=new JSONArray();for(EditProject.Landmark m:p.landmarks)landmarks.put(new JSONObject().put("id",m.id).put("label",m.label).put("time",m.timeMs).put("slot",m.slot));j.put("landmarks",landmarks);
        JSONArray clips=new JSONArray();
        for(EditProject.Clip c:p.clips) clips.put(link(new JSONObject().put("id",c.id).put("uri",c.uri).put("nestedSource",c.nestedSource).put("name",c.name)
                .put("audio",c.audio.json()).put("audioOnly",c.audioOnly).put("image",c.image).put("sourceDurationMs",c.sourceDurationMs).put("inMs",c.inMs).put("outMs",c.outMs)
                .put("effects",c.effectsJson()).put("effect",c.effect).put("intensity",c.intensity).put("opacity",c.opacity).put("volume",c.volume).put("unmutedVolume",c.unmutedVolume).put("speed",c.speed)
                .put("track",c.track).put("startMs",c.startMs).put("gapMs",c.gapMs).put("fadeInMs",c.fadeInMs).put("fadeOutMs",c.fadeOutMs)
                .put("x",c.x).put("y",c.y).put("scale",c.scale).put("rotation",c.rotation).put("motion",motion(c.motion))
                .put("chroma",c.chroma).put("keyColor",c.keyColor).put("keyTolerance",c.keyTolerance).put("keySoftness",c.keySoftness).put("keySpill",c.keySpill)
                .put("transition",c.transition).put("transitionMs",c.transitionMs).put("easing",c.easing).put("blend",c.blend)
                .put("heightScale",c.heightScale).put("aspect",c.aspect).put("skewX",c.skewX).put("skewY",c.skewY).put("anchorX",c.anchorX).put("anchorY",c.anchorY)
                .put("flipH",c.flipH).put("flipV",c.flipV).put("width",c.width).put("height",c.height).put("group",c.group),c.parentId,c.attach).put("fx",fxJson(c)).put("fxEffect",c.fx!=null&&c.fxEffect==c.effect?c.fxEffect:null).put("reversed",c.reversed?true:null).put("forwardUri",c.reversed?c.forwardUri:null).put("forwardName",c.reversed?c.forwardName:null).put("forwardSourceDurationMs",c.reversed?c.forwardSourceDurationMs:null).put("reverseBaseMs",c.reversed?c.reverseBaseMs:null).put("reverseSpanMs",c.reversed?c.reverseSpanMs:null));
        j.put("clips",clips); JSONArray library=new JSONArray();
        for(EditProject.Clip a:p.library) library.put(new JSONObject().put("id",a.id).put("uri",a.uri).put("name",a.name).put("image",a.image).put("audioOnly",a.audioOnly)
                .put("sourceDurationMs",a.sourceDurationMs).put("inMs",a.inMs).put("outMs",a.outMs).put("width",a.width).put("height",a.height));
        j.put("library",library); JSONArray overlays=new JSONArray();
        for(EditProject.Overlay o:p.overlays) overlays.put(link(new JSONObject().put("id",o.id).put("text",o.text).put("effects",o.hasEffects()?o.effectsJson():null).put("adjustment",o.adjustment?Boolean.TRUE:null)
                .put("visualizerClipId",o.visualizerClipId).put("visualizerStyle",o.visualizerStyle).put("motion",motion(o.motion)).put("imageUri",o.imageUri).put("startMs",o.startMs).put("endMs",o.endMs)
                .put("x",o.x).put("y",o.y).put("scale",o.scale).put("opacity",o.opacity).put("font",o.font).put("textPath",writeTextPath(o.textPath)).put("color",o.color).put("fill",o.fill==null?null:o.fill.json()).put("alignment",o.alignment)
                .put("shape",o.shape).put("name",o.name).put("group",o.group).put("textRow",o.textRow).put("hidden",o.hidden).put("solo",o.solo).put("locked",o.locked)
                .put("flipH",o.flipH).put("flipV",o.flipV).put("rotation",o.rotation).put("heightScale",o.heightScale).put("aspect",o.aspect).put("skewX",o.skewX).put("skewY",o.skewY)
                .put("anchorX",o.anchorX).put("anchorY",o.anchorY).put("borderWidth",o.borderWidth).put("shadow",o.shadow).put("borderColor",o.borderColor).put("blend",o.blend),o.parentId,o.attach));
        j.put("overlays",overlays);
        if(p.music!=null) { EditProject.Music m=p.music;
            j.put("music",new JSONObject().put("uri",m.uri).put("name",m.name).put("sourceDurationMs",m.sourceDurationMs)
                    .put("inMs",m.inMs).put("outMs",m.outMs).put("startMs",m.startMs).put("volume",m.volume).put("loop",m.loop)); }
        // Compact: projects with many captions stay small on disk and in undo history.
        return j.toString();
    }
    public static EditProject decode(String json) throws JSONException {
        JSONObject j=new JSONObject(json);
        if(j.getInt("schema")<1||j.getInt("schema")>EditProject.SCHEMA) throw new JSONException("Project version not supported; original file is preserved.");
        EditProject p=new EditProject();p.appliedCaptionJobId=j.optString("appliedCaptionJobId",""); p.id=j.getString("id"); p.name=j.getString("name"); p.portrait=j.getBoolean("portrait");p.canvasRatio=j.optString("canvasRatio","");
        p.previewHeight=j.getInt("previewHeight"); p.playheadMs=j.getLong("playheadMs");
        // Schema 4 additions; earlier files receive defaults that render identically.
        p.frameRate=j.optInt("frameRate",30); p.loopInMs=j.optLong("loopInMs",-1); p.loopOutMs=j.optLong("loopOutMs",-1);
        // Schema 5 moved audio from tracks 4–7 to 8–11 to make room for visual layers 4–7.
        boolean legacyTracks=j.getInt("schema")<5;
        JSONArray tracks=j.optJSONArray("tracks");
        if(tracks!=null) for(int t=0;t<tracks.length();t++) { int target=legacyTracks&&t>=4?t+4:t; if(target>=p.tracks.length)continue; JSONObject v=tracks.getJSONObject(t); EditProject.Track track=p.tracks[target];
            track.name=v.optString("name",track.name); track.color=v.optInt("color",track.color); track.hidden=v.optBoolean("hidden"); track.solo=v.optBoolean("solo");
            track.locked=v.optBoolean("locked"); track.muted=v.optBoolean("muted"); track.collapsed=v.optBoolean("collapsed"); }
        JSONArray markers=j.optJSONArray("markers"); if(markers!=null) for(int i=0;i<markers.length();i++) p.markers.add(markers.getLong(i));
        JSONArray landmarks=j.optJSONArray("landmarks");if(landmarks!=null)for(int i=0;i<landmarks.length();i++){JSONObject v=landmarks.getJSONObject(i);EditProject.Landmark m=new EditProject.Landmark();m.id=v.getString("id");m.label=v.getString("label");m.timeMs=v.getLong("time");m.slot=v.getInt("slot");p.landmarks.add(m);}
        JSONArray clips=j.getJSONArray("clips");
        for(int i=0;i<clips.length();i++) { JSONObject v=clips.getJSONObject(i); EditProject.Clip c=new EditProject.Clip();c.audio=com.blackice.bc1.audio.AudioSettings.from(v.optJSONObject("audio"));
            c.track=v.optInt("track",0);if(legacyTracks&&c.track>=4)c.track+=4;c.startMs=v.optLong("startMs",0);c.gapMs=v.optLong("gapMs",0);c.fadeInMs=v.optLong("fadeInMs",0);c.fadeOutMs=v.optLong("fadeOutMs",0);
            c.x=(float)v.optDouble("x",0);c.y=(float)v.optDouble("y",0);c.scale=(float)v.optDouble("scale",1);c.rotation=(float)v.optDouble("rotation",0);c.motion=motion(v.optJSONArray("motion"));
            c.chroma=v.optBoolean("chroma",false);c.keyColor=v.optInt("keyColor",0xFF00FF00);c.keyTolerance=(float)v.optDouble("keyTolerance",.25);c.keySoftness=(float)v.optDouble("keySoftness",.08);c.keySpill=(float)v.optDouble("keySpill",.5);
            c.id=v.getString("id"); c.uri=v.getString("uri"); c.nestedSource=v.isNull("nestedSource")?null:v.getString("nestedSource"); c.name=v.getString("name"); c.image=v.getBoolean("image");c.audioOnly=v.optBoolean("audioOnly",false);
            c.sourceDurationMs=v.getLong("sourceDurationMs"); c.inMs=v.getLong("inMs"); c.outMs=v.getLong("outMs");
            c.effect=v.getInt("effect"); c.intensity=(float)v.getDouble("intensity"); c.opacity=(float)v.getDouble("opacity");
            c.volume=(float)v.getDouble("volume");c.unmutedVolume=(float)v.optDouble("unmutedVolume",-1);c.speed=(float)v.optDouble("speed",1); c.transition=v.getInt("transition"); c.transitionMs=v.getLong("transitionMs"); c.easing=v.getInt("easing");c.blend=v.optInt("blend",0);
            c.heightScale=(float)v.optDouble("heightScale",-1); c.aspect=(float)v.optDouble("aspect",1); c.skewX=(float)v.optDouble("skewX",0); c.skewY=(float)v.optDouble("skewY",0); c.anchorX=(float)v.optDouble("anchorX",0); c.anchorY=(float)v.optDouble("anchorY",0);
            c.flipH=v.optBoolean("flipH"); c.flipV=v.optBoolean("flipV"); c.width=v.optInt("width",0); c.height=v.optInt("height",0); c.group=v.isNull("group")?null:v.optString("group",null);c.parentId=v.isNull("parentId")?null:v.optString("parentId",null);c.attach=attach(v.optJSONArray("attach"));c.fx=fx(v.optJSONArray("fx"));c.fxEffect=v.optInt("fxEffect",0);if(c.fx!=null&&c.fxEffect!=c.effect)c.fx=null;c.reversed=v.optBoolean("reversed")&&(v.has("forwardUri")||v.has("forwardSourceDurationMs"));if(c.reversed){c.forwardUri=v.isNull("forwardUri")?"":v.optString("forwardUri","");c.forwardName=v.optString("forwardName",c.name);c.forwardSourceDurationMs=v.optLong("forwardSourceDurationMs",c.sourceDurationMs);c.reverseBaseMs=v.optLong("reverseBaseMs",0);c.reverseSpanMs=v.optLong("reverseSpanMs",c.outMs-c.inMs);} c.readEffects(v.optJSONArray("effects"),false);p.clips.add(c); }
        // The media bin is optional: older files rebuild it from their timeline sources.
        JSONArray library=j.optJSONArray("library");
        if(library!=null) for(int i=0;i<library.length();i++) { JSONObject v=library.getJSONObject(i); EditProject.Clip a=new EditProject.Clip();
            a.id=v.optString("id",a.id); a.uri=v.getString("uri"); a.name=v.getString("name"); a.image=v.optBoolean("image"); a.audioOnly=v.optBoolean("audioOnly");
            a.sourceDurationMs=v.getLong("sourceDurationMs"); a.inMs=v.optLong("inMs",0); a.outMs=v.optLong("outMs",a.sourceDurationMs); a.width=v.optInt("width",0); a.height=v.optInt("height",0);
            if(p.libraryIndex(a.uri)<0&&p.library.size()<EditProject.LIBRARY_LIMIT) p.library.add(a); }
        p.ensureLibrary();
        JSONArray overlays=j.getJSONArray("overlays");
        for(int i=0;i<overlays.length();i++) { JSONObject v=overlays.getJSONObject(i); EditProject.Overlay o=new EditProject.Overlay();o.visualizerClipId=v.optString("visualizerClipId",null);o.visualizerStyle=v.optInt("visualizerStyle",0);
            o.motion=motion(v.optJSONArray("motion"));o.id=v.getString("id"); o.readEffects(v.optJSONArray("effects"),false); o.adjustment=v.optBoolean("adjustment"); o.text=v.getString("text"); o.imageUri=v.optString("imageUri",null);
            o.startMs=v.getLong("startMs"); o.endMs=v.getLong("endMs"); o.x=(float)v.getDouble("x"); o.y=(float)v.getDouble("y");
            o.scale=(float)v.getDouble("scale"); o.opacity=(float)v.getDouble("opacity");o.font=v.optString("font","sans-serif-medium");o.textPath=readTextPath(v.optJSONObject("textPath"));o.color=v.optInt("color",0xFFFFFFFF);o.fill=FillStyle.read(v.optJSONObject("fill"));o.alignment=v.optInt("alignment",1);
            o.shape=v.optInt("shape",0); o.name=v.isNull("name")?null:v.optString("name",null); o.group=v.isNull("group")?null:v.optString("group",null);
            if (o.isText() && !v.isNull("textRow")) o.textRow=v.optString("textRow",null);
            o.hidden=v.optBoolean("hidden"); o.solo=v.optBoolean("solo"); o.locked=v.optBoolean("locked"); o.flipH=v.optBoolean("flipH"); o.flipV=v.optBoolean("flipV");
            o.rotation=(float)v.optDouble("rotation",0); o.heightScale=(float)v.optDouble("heightScale",-1); o.aspect=(float)v.optDouble("aspect",1); o.skewX=(float)v.optDouble("skewX",0); o.skewY=(float)v.optDouble("skewY",0);
            o.anchorX=(float)v.optDouble("anchorX",0); o.anchorY=(float)v.optDouble("anchorY",0); o.borderWidth=(float)v.optDouble("borderWidth",0); o.shadow=(float)v.optDouble("shadow",0);
            o.borderColor=v.optInt("borderColor",0xFF000000); o.blend=v.optInt("blend",0);o.parentId=v.isNull("parentId")?null:v.optString("parentId",null);o.attach=attach(v.optJSONArray("attach")); p.overlays.add(o); }
        if(j.has("music")) { JSONObject v=j.getJSONObject("music"); EditProject.Music m=new EditProject.Music();
            m.uri=v.getString("uri"); m.name=v.getString("name"); m.sourceDurationMs=v.getLong("sourceDurationMs");
            m.inMs=v.getLong("inMs"); m.outMs=v.getLong("outMs"); m.startMs=v.getLong("startMs");
            m.volume=(float)v.getDouble("volume"); m.loop=v.getBoolean("loop"); p.music=m; }
        ParentTransforms.sanitize(p); p.validate(); return p;
    }
    static JSONArray motion(Motion m)throws JSONException{JSONArray all=new JSONArray();for(java.util.List<Motion.Key> curve:m.curves){JSONArray keys=new JSONArray();for(Motion.Key k:curve)keys.put(new JSONArray().put(k.timeMs).put(k.value).put(k.x1).put(k.y1).put(k.x2).put(k.y2).put(k.id).put(k.easingToNext));all.put(keys);}return all;}
    static Motion motion(JSONArray all)throws JSONException{Motion m=new Motion();if(all==null)return m;if(all.length()!=6&&all.length()!=10&&all.length()!=11&&all.length()!=Motion.COUNT)throw new JSONException("Invalid motion channels");for(int p=0;p<all.length();p++){JSONArray keys=all.getJSONArray(p);for(int i=0;i<keys.length();i++){JSONArray a=keys.getJSONArray(i);Motion.Key k=new Motion.Key(a.getLong(0),(float)a.getDouble(1));k.id=a.optString(6,"legacy-"+p+"-"+i+"-"+k.timeMs);k.easingToNext=a.optInt(7,-1);k.x1=(float)a.getDouble(2);k.y1=(float)a.getDouble(3);k.x2=(float)a.getDouble(4);k.y2=(float)a.getDouble(5);m.curves.get(p).add(k);}}return m;}
    /** Optional Joint Movement fields: omitted entirely for layers that have no relationship, so old projects are byte-identical. */
    private static JSONObject link(JSONObject layer,String parentId,float[] attach)throws JSONException{
        if(parentId!=null)layer.put("parentId",parentId);
        if(attach!=null){JSONArray values=new JSONArray();for(float v:attach)values.put((double)v);layer.put("attach",values);}
        return layer;
    }
    /** Effect controls are written only while they belong to the clip's current effect. */
    private static JSONArray fxJson(EditProject.Clip c)throws JSONException{
        if(c.fx==null||c.fxEffect!=c.effect||c.effect==0)return null;
        JSONArray values=new JSONArray();for(float v:c.fx)values.put((double)v);return values;
    }
    private static float[] fx(JSONArray values){
        if(values==null||values.length()==0||values.length()>com.blackice.bc1.core.EffectCatalog.MAX_PARAMS)return null;
        float[] out=new float[values.length()];for(int i=0;i<out.length;i++)out[i]=(float)values.optDouble(i,0);
        return out;
    }
    private static float[] attach(JSONArray values){
        if(values==null||values.length()!=6)return null;
        float[] out=new float[6];for(int i=0;i<6;i++)out[i]=(float)values.optDouble(i,Double.NaN);
        return out;
    }
    public static EditProject snapshot(EditProject p) {
        p.ensureLibrary();p.validate();return p.copy();
    }
}
