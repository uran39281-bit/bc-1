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
        assertTrue("Remove the previous hierarchy", !output.exists() || output.delete());
        // The legacy UiDevice API resolves relative dump names under /data/local/tmp.
        // Unlike the CLI dump command, it reads the current root without a global idle wait.
        getUiDevice().dumpWindowHierarchy(output.getName());
        assertTrue("Fresh live hierarchy must be nonempty", output.isFile() && output.length() > 0);
    }
}
