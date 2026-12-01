import android.os.Environment;
import android.os.SystemClock;
import com.android.uiautomator.core.Configurator;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import java.io.File;

/** Read the live accessibility tree without requiring a ticking work clock to become idle. */
@SuppressWarnings("deprecation")
public final class Bc1UiSnapshot extends UiAutomatorTestCase {
    public void testSnapshot() throws Exception {
        Configurator.getInstance().setWaitForIdleTimeout(0);
        getUiDevice().setCompressedLayoutHeirarchy(true);
        File output = new File("/data/local/tmp/v156-ui.xml").getCanonicalFile();
        // The shell launcher relocates ANDROID_DATA. UiDevice appends local/tmp
        // to that data directory, which is not necessarily the published path.
        File dumpDirectory = new File(Environment.getDataDirectory(), "local/tmp").getCanonicalFile();
        assertTrue("Create the runtime dump directory", dumpDirectory.isDirectory() || dumpDirectory.mkdirs());
        assertTrue("Runtime dump directory must be writable", dumpDirectory.canWrite());
        File actual = new File(dumpDirectory, output.getName()).getCanonicalFile();
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            assertTrue("Remove the previous runtime hierarchy", !actual.exists() || actual.delete());
            if (!actual.equals(output))
                assertTrue("Remove the previous published hierarchy", !output.exists() || output.delete());
            // Launch/resizing can briefly have no accessibility root. Wait for a fresh
            // tree, without requiring the foreground work clock to stop updating.
            getUiDevice().dumpWindowHierarchy(actual.getName());
            if (actual.isFile() && actual.length() > 0) {
                if (!actual.equals(output))
                    assertTrue("Publish the fresh hierarchy", actual.renameTo(output));
                assertTrue("Published hierarchy must be nonempty", output.isFile() && output.length() > 0);
                return;
            }
            SystemClock.sleep(100);
        }
        assertTrue("Fresh live hierarchy must be nonempty within 10 seconds",
                output.isFile() && output.length() > 0);
    }
}
