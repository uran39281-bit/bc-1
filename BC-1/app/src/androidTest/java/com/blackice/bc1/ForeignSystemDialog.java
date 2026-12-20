package com.blackice.bc1;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** Removes only a foreign launcher ANR that would otherwise intercept device-test input. */
final class ForeignSystemDialog {
    enum Decision { NONE, DISMISS_LAUNCHER, FAIL_APP }

    static Decision decide(List<String> visibleText) {
        boolean wait = false, launcherAnr = false;
        for (String text : visibleText) {
            if (text == null) continue;
            if (text.contains("BLACK ICE")
                    && (text.contains("isn't responding") || text.contains("keeps stopping"))) {
                return Decision.FAIL_APP;
            }
            if (text.equals("Pixel Launcher isn't responding")) launcherAnr = true;
            if (text.equals("Wait")) wait = true;
        }
        return launcherAnr && wait ? Decision.DISMISS_LAUNCHER : Decision.NONE;
    }

    static boolean clearLauncherAnr(Instrumentation instrumentation) {
        AccessibilityNodeInfo root = instrumentation.getUiAutomation().getRootInActiveWindow();
        if (root == null) return false;
        List<String> text = new ArrayList<>();
        collect(root, text);
        Decision decision = decide(text);
        if (decision == Decision.FAIL_APP) {
            fail("BLACK ICE crash/ANR dialog is a product failure and must not be dismissed");
        }
        if (decision != Decision.DISMISS_LAUNCHER) return false;
        AccessibilityNodeInfo wait = find(root, "Wait");
        assertNotNull("Pixel Launcher ANR exposed no Wait action", wait);
        assertTrue("Could not dismiss the foreign Pixel Launcher ANR", click(wait));
        android.util.Log.w("BC1DeviceTest", "Dismissed foreign Pixel Launcher ANR before app input");
        long deadline = SystemClock.elapsedRealtime() + 2_000;
        do {
            instrumentation.waitForIdleSync();
            SystemClock.sleep(50);
            AccessibilityNodeInfo current = instrumentation.getUiAutomation().getRootInActiveWindow();
            if (current == null) return true;
            List<String> currentText = new ArrayList<>();
            collect(current, currentText);
            Decision currentDecision = decide(currentText);
            if (currentDecision == Decision.FAIL_APP) {
                fail("BLACK ICE crash/ANR appeared after clearing the foreign launcher dialog");
            }
            if (currentDecision == Decision.NONE) return true;
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Pixel Launcher ANR still intercepted input after choosing Wait");
        return false;
    }

    private static void collect(AccessibilityNodeInfo node, List<String> text) {
        CharSequence value = node.getText();
        if (value != null) text.add(value.toString());
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) collect(child, text);
        }
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, String text) {
        CharSequence value = node.getText();
        if (value != null && text.contentEquals(value)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo found = find(child, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean click(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        for (int depth = 0; current != null && depth < 4; depth++) {
            if (current.isClickable() && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            current = current.getParent();
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
