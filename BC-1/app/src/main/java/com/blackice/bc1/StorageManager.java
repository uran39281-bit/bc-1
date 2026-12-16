package com.blackice.bc1;

import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

/** Cleanup is explicit and limited to the app's generated previews and unreferenced private imports. */
final class StorageManager {
    private StorageManager(){}
    private static final long DAY=86400000L;
    private static File[] children(File f)throws IOException{
        if(!f.exists())return new File[0];
        File[] result=f.listFiles();
        if(result==null)throw new IOException("Storage unavailable.");
        return result;
    }
    private static long bytes(File f)throws IOException{
        if(Files.isSymbolicLink(f.toPath()))return 0;
        if(!f.isDirectory())return f.length();
        long size=0;for(File child:children(f))size+=bytes(child);return size;
    }
    static String size(long n){return String.format(Locale.US,"%.1f MB",n/1e6);}
    private static List<File> previews(File cache)throws IOException{
        List<File> all=new ArrayList<>();
        for(File folder:children(cache))if(folder.isDirectory()&&folder.getName().matches("bc1-preview-v[0-9]+"))
            for(File f:children(folder))if(f.isFile()&&f.getName().matches("[0-9a-f]{64}\\.mp4"))all.add(f);
        return all;
    }
    static void show(EditorActivity a){inspect(a,null);}
    private static void inspect(EditorActivity a,Set<String> confirmed){
        if(!a.editable())return;
        List<String> live=new ArrayList<>(a.undo);live.addAll(a.redo);
        try{
            for(ProjectSession session:ProjectSession.ACTIVE.values())live.add(ProjectStore.encode(session.model));
            if(a.copiedAttributes!=null)live.add(a.copiedAttributes.encode());
        }catch(Exception e){a.tell("Cannot check open projects safely.");return;}
        boolean single=ProjectSession.ACTIVE.size()==1;
        a.importing=true;
        a.io.execute(()->{
            try{
                File root=a.getFilesDir(),media=new File(root,"media");
                List<File> previews=previews(a.getCacheDir());long cache=0,used=bytes(media)+bytes(new File(root,"reversed"));
                for(File f:previews)cache+=f.length();
                for(File f:children(root))if(f.getName().startsWith("bundle-"))used+=bytes(f);
                long models=bytes(new File(root,"speech-models"));
                Map<String,File> candidates=new HashMap<>();
                for(File f:children(media))if(single&&f.isFile()&&!Files.isSymbolicLink(f.toPath())&&
                        f.getName().matches("[a-f0-9-]{36}\\.source(\\.png)?")&&f.lastModified()>0&&f.lastModified()<System.currentTimeMillis()-DAY)
                    candidates.put(f.getName(),f);
                for(String s:live)protect(s,candidates);
                // Scan every saved version and backup, including nested documents, jobs and recovery payloads.
                for(String name:new String[]{"projects-v1","templates-v1","project-recovery-v1","caption-jobs","bc1-presets.json","bc1-presets.json.bak","bc1-presets.json.new"})
                    protectFile(new File(root,name),candidates);
                long unused=0;
                for(File f:candidates.values())unused+=f.length();
                String info="Imported and rendered media   "+size(used)+"\nPreview cache   "+size(cache)+"\nSpeech files   "+size(models)+"\nUnused imports   "+size(unused)+"\nFree space   "+size(root.getUsableSpace());
                if(confirmed!=null){
                    long freed=0;
                    for(File f:candidates.values())if(confirmed.contains(f.getName())){long length=f.length();if(f.delete())freed+=length;}
                    String message="Removed "+size(freed)+" of unused copies.";
                    a.main.post(()->{a.importing=false;if(!a.isDestroyed())a.tell(message);});return;
                }
                a.main.post(()->{
                    a.importing=false;if(a.isDestroyed())return;
                    android.app.AlertDialog.Builder dlg=new TraceDialogBuilder(a).setTitle("Storage manager").setMessage(info+"\n\nPreview files can be rebuilt. Original files on your device are never removed.").setNegativeButton("Close",null);
                    if(!previews.isEmpty())dlg.setPositiveButton("Clear previews",(d,w)->{
                        if(!a.editable()||ProjectSession.ACTIVE.size()>1){a.tell("Close other projects before clearing previews.");return;}
                        a.pausePlayback();a.releasePreview();a.main.removeCallbacks(a.warmPreview);a.previewProxy.cancel();
                        a.io.execute(()->{long sum=0;for(File f:previews){long n=f.length();if(f.delete())sum+=n;}
                            String message="Removed "+size(sum)+" of previews.";a.main.post(()->{if(!a.isDestroyed()){a.tell(message);a.renderLive();}});});
                    });
                    if(!candidates.isEmpty())dlg.setNeutralButton("Unused copies",(d,w)->new TraceDialogBuilder(a)
                        .setTitle("Delete "+candidates.size()+" unused imports?").setMessage("Only unreferenced private copies more than a day old are eligible. Projects, templates, recovery data, presets and undo history are checked again. This cannot be undone.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Delete unused",(x,y)->inspect(a,new HashSet<>(candidates.keySet()))).show());
                    dlg.show();
                });
            }catch(Exception e){a.main.post(()->{a.importing=false;if(!a.isDestroyed())a.tell("Storage check unavailable. "+e.getMessage());});}
        });
    }
    private static void protect(String text,Map<String,File> files){files.keySet().removeIf(text::contains);}
    private static void protectFile(File f,Map<String,File> files)throws IOException{
        if(files.isEmpty()||!f.exists())return;
        if(Files.isSymbolicLink(f.toPath()))throw new IOException("Unable to verify storage.");
        if(f.isDirectory()){for(File child:children(f))protectFile(child,files);return;}
        if(f.length()>16*1024*1024L||f.getName().endsWith(".new")){files.clear();return;}
        protect(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8),files);
    }
}
