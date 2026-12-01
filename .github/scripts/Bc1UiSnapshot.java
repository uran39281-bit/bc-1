import android.os.SystemClock;
import com.android.uiautomator.core.Configurator;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import java.io.File;

/** Read the live accessibility tree without requiring a ticking work clock to become idle. */
@SuppressWarnings("deprecation")
public final class Bc1UiSnapshot extends UiAutomatorTestCase {
    public void testSnapshot() {
        Configurator.getInstance().setWaitForIdleTimeout(0);
        getUiDevice().setCompressedLayoutHeirarchy(true);
        File output = new File("/data/local/tmp/v156-ui.xml");
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            assertTrue("Remove the previous hierarchy", !output.exists() || output.delete());
            // Launch/resizing can briefly have no accessibility root. Wait for a fresh
            // tree, without requiring the foreground work clock to stop updating.
            // This API resolves relative dump names under /data/local/tmp.
            getUiDevice().dumpWindowHierarchy(output.getName());
            if (output.isFile() && output.length() > 0) return;
            SystemClock.sleep(100);
        }
        assertTrue("Fresh live hierarchy must be nonempty within 10 seconds",
                output.isFile() && output.length() > 0);
    }
}
