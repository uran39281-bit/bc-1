package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Owns only explicitly registered test projects; screenshots, exports and prior projects survive. */
final class ProjectFixtureScope implements AutoCloseable {
    private final Context context;
    private final ProjectStore store;
    private final Set<String> priorIds=new HashSet<>(),createdIds=new LinkedHashSet<>();
    private final Map<SharedPreferences,Map<String,Object>> preferences=new LinkedHashMap<>();
    private boolean closed;

    ProjectFixtureScope(Context context,String... preferenceFiles)throws IOException {
        this.context=context;store=new ProjectStore(context);
        for(ProjectStore.BrowserEntry entry:store.browser())priorIds.add(entry.id);
        for(String file:preferenceFiles){
            SharedPreferences prefs=context.getSharedPreferences(file,0);
            Map<String,Object> snapshot=new HashMap<>();
            for(Map.Entry<String,?> entry:prefs.getAll().entrySet())snapshot.put(entry.getKey(),copy(entry.getValue()));
            preferences.put(prefs,snapshot);
        }
    }

    EditProject track(EditProject project){
        if(closed)throw new IllegalStateException("Fixture scope already closed");
        if(project==null||priorIds.contains(project.id))throw new IllegalArgumentException("Only new fixture projects may be tracked");
        createdIds.add(project.id);return project;
    }

    /** Call only after every ActivityScenario using these projects has closed. */
    @Override public void close()throws Exception {
        if(closed)return;closed=true;
        Exception failure=null;
        try{
            InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
                for(String id:createdIds){ProjectSession session=ProjectSession.ACTIVE.get(id);if(session!=null)session.finish();}
            });
            // Existing writes can finish after Activity destruction. Drain them before deleting;
            // ProjectStore's deletion tombstone also prevents a stale save from recreating a fixture.
            for(int i=0;i<3;i++){
                ProjectSession.WRITER.submit(()->{}).get(10,TimeUnit.SECONDS);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            }
            for(String id:createdIds)try{
                if(new File(context.getFilesDir(),"projects-v1/"+id+".json").isFile())store.delete(id);
            }catch(Exception error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        }catch(Exception error){failure=error;}
        finally{
            for(Map.Entry<SharedPreferences,Map<String,Object>> entry:preferences.entrySet())try{
                SharedPreferences.Editor editor=entry.getKey().edit().clear();
                for(Map.Entry<String,Object> value:entry.getValue().entrySet())put(editor,value.getKey(),value.getValue());
                if(!editor.commit())throw new IOException("Could not restore test preferences");
            }catch(Exception error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        }
        if(failure!=null)throw failure;
    }

    @SuppressWarnings("unchecked")
    private static Object copy(Object value){return value instanceof Set?new HashSet<>((Set<String>)value):value;}

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor editor,String key,Object value){
        if(value instanceof String)editor.putString(key,(String)value);
        else if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
        else if(value instanceof Integer)editor.putInt(key,(Integer)value);
        else if(value instanceof Long)editor.putLong(key,(Long)value);
        else if(value instanceof Float)editor.putFloat(key,(Float)value);
        else if(value instanceof Set)editor.putStringSet(key,new HashSet<>((Set<String>)value));
        else throw new IllegalArgumentException("Unsupported preference type for "+key);
    }
}
