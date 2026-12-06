package com.blackice.bc1.engine;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.core.ExportEngine;
import com.blackice.bc1.editor.ExportService;
import com.blackice.bc1.engine.bc.IceLiteRuntime;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class IceLiteStartupTest {
    @Test public void applicationLaunchInitializesAndValidatesTheRealCompositor() throws Exception {
        // Application.onCreate starts this before any activity or test calls initialize().
        assertNotEquals(IceLiteRuntime.State.NOT_STARTED, IceLiteRuntime.state());
        assertTrue("Startup check timed out", IceLiteRuntime.awaitInitialization(60_000));
        assertEquals(IceLiteRuntime.status(), IceLiteRuntime.State.READY, IceLiteRuntime.state());
        long duration = IceLiteRuntime.elapsedMs();
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        IceLiteRuntime.initialize(context);
        assertEquals("Reopening a window must not run startup GL again", duration, IceLiteRuntime.elapsedMs());
        assertEquals(IceLiteRuntime.State.READY, IceLiteRuntime.state());
    }

    @Test public void defaultRoutesSdrToIceLiteAndPreservesHdrToneMapping() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ExportEngine selected = ExportEngine.resolve(null, context.getPackageName());
        assertEquals(ExportEngine.BC_CORE, selected);
        assertEquals(ExportEngine.BC_CORE, ExportEngine.route(selected, 1, false).engine);
        assertEquals(ExportEngine.MEDIA3, ExportEngine.route(selected, 1, true).engine);
        assertEquals(ExportEngine.MEDIA3, ExportEngine.resolve("MEDIA3", context.getPackageName()));
    }

    @Test public void initializationStoresMissingDefaultAndKeepsTheExplicitCompatibilityChoice() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.SharedPreferences prefs = context.getSharedPreferences(ExportService.PREFS, Context.MODE_PRIVATE);
        String previous = prefs.getString(ExportEngine.PREF_KEY, null);
        try {
            prefs.edit().remove(ExportEngine.PREF_KEY).commit();
            IceLiteRuntime.initialize(context);
            assertEquals("BC_CORE", prefs.getString(ExportEngine.PREF_KEY, null));
            prefs.edit().putString(ExportEngine.PREF_KEY, "MEDIA3").commit();
            IceLiteRuntime.initialize(context);
            assertEquals("MEDIA3", prefs.getString(ExportEngine.PREF_KEY, null));
        } finally {
            if (previous == null) prefs.edit().remove(ExportEngine.PREF_KEY).commit();
            else prefs.edit().putString(ExportEngine.PREF_KEY, previous).commit();
        }
    }
}
