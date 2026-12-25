package com.blackice.bc1.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Keeps device QC deadlines behind a genuinely presented BLACK ICE window. */
public class AndroidPresentationSyncSourceTest {
    private static String source(String name)throws Exception{
        for(String root:new String[]{"src/androidTest/java/com/blackice/bc1/","app/src/androidTest/java/com/blackice/bc1/"}){
            File file=new File(root+name);
            if(file.isFile())return new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
        }
        throw new AssertionError(name+" not found from "+new File(".").getAbsolutePath());
    }

    private static String method(String source,String start,String end){
        int from=source.indexOf(start),to=source.indexOf(end,from+start.length());
        assertTrue(start+" must remain in the device test",from>=0);
        assertTrue(end+" must follow "+start,to>from);
        return source.substring(from,to);
    }

    @Test public void modelReadinessAndPixelPresentationUseSeparateGates()throws Exception{
        String workspace=source("WorkspaceV2Test.java");
        String loaded=method(workspace,"void waitLoaded(","void waitPresented(");
        String presented=method(workspace,"void waitPresented(","private static void verifyTextAction");
        assertTrue("Model readiness remains required",loaded.contains("!a.loading"));
        assertTrue("The usable native hierarchy must be attached and visible",loaded.contains("decor.isAttachedToWindow()")&&loaded.contains("decor.isShown()"));
        assertTrue("A chooser or transition may own focus while model-only tests inspect state",loaded.contains("loaded.set(!a.loading&&usable)"));
        assertTrue("Pixel presentation must require the focused window",presented.contains("decor.hasWindowFocus()"));
        assertTrue("Both gates retain the system-transition budget",loaded.contains("+45000")&&presented.contains("+45000"));
        String catalog=source("CatalogLayoutTest.java");
        assertTrue("Catalog pixel checks wait for presentation before their own deadline",catalog.contains("h.waitPresented(scene);\n                    awaitFixtureFrame(scene,config[0]);"));
    }

    private static String nativeEdge()throws Exception{
        String accessibility=method(source("AccessibilityPolishTest.java"),"private void activateEdge(","private void activateKeyboard(");
        String guardian=method(source("UiGuardianPhoneRegressionTest.java"),"private void tapStableEdge(","@Test public void backEdgeRequiresAClearFinalDispatcherRoute(");
        String hit=method(source("NativeEdgeTap.java"),"void activate(","private static Rect bounds(");
        assertTrue("Accessibility must use the shared route without an idle wait",
                accessibility.contains("new NativeEdgeTap(h).activate(scene,find,source,null)")&&
                !accessibility.contains("waitForIdle"));
        assertTrue("Guardian must preserve the original idle check on each committed touch sample",
                guardian.contains("new NativeEdgeTap(h).activate(scene,find,InputDevice.SOURCE_TOUCHSCREEN,")&&
                guardian.contains("()->automation.waitForIdle(300,5000)")&&
                hit.contains("if(frameCheck!=null)frameCheck.await()"));
        assertFalse("Neither caller may replace the gesture with a direct click",
                accessibility.contains(".performClick(")||guardian.contains(".performClick("));
        return hit;
    }

    @Test public void committedAccessibilityFramesAreNotDelayedByUnrelatedGlobalIdle()throws Exception{
        String accessibility=source("AccessibilityPolishTest.java");
        String hit=nativeEdge();
        String wait=method(accessibility,"private void awaitLayout(","private JSONObject capture(");
        // The native gate now requires the same two committed frames plus a
        // 500 ms continuously clear input region. Reject the old count-only
        // constructor as well as one-frame or shortened quiet gates.
        assertTrue("Native activation requires two stable committed frames and the full quiet interval",
                hit.contains("new NativeHitStability(2,500)")&&hit.contains("registerFrameCommitCallback"));
        assertTrue("Native activation still requires focus and completed layout",hit.contains("target.hasWindowFocus()")&&hit.contains("!target.isLayoutRequested()"));
        assertFalse("Periodic editor accessibility work must not consume the hit-test deadline",hit.contains("getUiAutomation().waitForIdle"));
        assertTrue("Two committed frames still prove stable presentation",wait.contains("new PresentedLayoutStability(2)")&&wait.contains("registerFrameCommitCallback"));
        assertTrue("Focus and layout completion assertions remain strict",wait.contains("view.hasWindowFocus()")&&wait.contains("!view.isLayoutRequested()"));
        assertFalse("Periodic editor accessibility work must not consume the presentation deadline",wait.contains("getUiAutomation().waitForIdle"));
    }

    @Test public void nativeEdgeChecksIndependentRoutingAndActualArrival()throws Exception{
        String hit=nativeEdge();
        assertTrue("The initial sample must use both native and accessibility blockers",
                hit.contains("NativeDispatcherWindows.parse(nativeDump,editor,0)")&&
                hit.contains("dispatch.combine(accessibility)")&&hit.contains("dispatch.containsTarget("));
        int finalSample=hit.indexOf("NativeDispatcherWindows.parse(h.shell(\"dumpsys input\"),editor,0)");
        int inject=hit.indexOf("h.inst.sendPointerSync(event)");
        String clear=method(source("NativeDispatcherWindows.java"),"static boolean clearTarget(","boolean containsTarget(");
        assertTrue("The last dispatcher snapshot must contain the entire unobscured target",
                clear.contains("snapshot!=null && snapshot.containsTarget(left,top,right,bottom)")&&
                clear.contains("&& NativeHitStability.obscuredBottom(left,top,right,bottom,snapshot.blockers)==0"));
        int guard=hit.indexOf("if(!NativeDispatcherWindows.clearTarget(last,hit.left,hit.top,hit.right,hit.bottom))");
        assertTrue("Independently revalidate the native hit before injecting its original edge pointer",
                finalSample>=0&&guard>finalSample&&inject>guard&&
                hit.substring(guard,inject).contains("settled[0]=false;stability.reset();")&&
                hit.substring(guard,inject).contains("assertTrue(\"Phone action must have stable unobscured InputDispatcher hit bounds\",settled[0])"));
        assertTrue("Do not substitute a synthetic click for the original native edge gesture",
                hit.contains("point[1]=visible.bottom-a.dp(1)")&&
                hit.contains("new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}")&&
                !hit.contains(".performClick("));
        assertTrue("Both native events must actually arrive at the editor",
                hit.contains("assertEquals(\"One native DOWN arrived at the editor\",1,downs.get())")&&
                hit.contains("assertEquals(\"One native UP arrived at the editor\",1,ups.get())"));
    }
}
