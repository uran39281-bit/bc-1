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

    private static void inOrder(String body,String... steps){
        int cursor=0;
        for(String step:steps){
            int next=body.indexOf(step,cursor);
            assertTrue("Missing or out of order: "+step,next>=0);
            cursor=next+step.length();
        }
    }

    @Test public void keyboardDeliveryWaitsForTheOriginalFieldWithoutReinjectingText()throws Exception{
        String typing=method(source("AccessibilityPolishTest.java"),"private void typeLayerText(","@Test public void nativeHitGate");
        String send="h.inst.sendStringSync(value)";
        inOrder(typing,"if(value.contentEquals(text))delivered.countDown()",
                "entry.requestFocus()","entry.selectAll()","target[0]=entry",
                "entry.addTextChangedListener(watcher)",send,"delivered.await(5,TimeUnit.SECONDS)",
                "h.inst.waitForIdleSync()","assertSame(target[0],entry)","assertSame(entry,a.getCurrentFocus())",
                "value,entry.getText().toString()","finally","removeTextChangedListener(watcher)");
        assertEquals("Only one native injection",typing.indexOf("sendStringSync("),typing.lastIndexOf("sendStringSync("));
        assertFalse("The test must never fill the field itself",typing.contains(".setText(")||typing.contains(".append("));
    }

    private static String nativeEdge()throws Exception{
        String accessibility=method(source("AccessibilityPolishTest.java"),"private void activateEdge(","private void activateKeyboard(");
        String guardian=method(source("UiGuardianPhoneRegressionTest.java"),"private void tapStableEdge(","@Test public void backEdgeRequiresAClearFinalDispatcherRoute(");
        String edge=source("NativeEdgeTap.java");
        String activate=method(edge,"void activate(","private void awaitEdge(");
        String hit=method(edge,"private void awaitEdge(","private static Rect safeBounds(");
        assertTrue("Accessibility must use the shared route without an idle wait",
                accessibility.contains("new NativeEdgeTap(h).activate(scene,find,source,null)")&&
                !accessibility.contains("waitForIdle"));
        assertTrue("Guardian must preserve the original idle check on each committed touch sample",
                guardian.contains("new NativeEdgeTap(h).activate(scene,find,InputDevice.SOURCE_TOUCHSCREEN,")&&
                guardian.contains("()->automation.waitForIdle(300,5000)")&&
                hit.contains("if(frameCheck!=null)frameCheck.await()"));
        assertFalse("Neither caller may replace the gesture with a direct click",
                accessibility.contains(".performClick(")||guardian.contains(".performClick(")||
                activate.contains(".performClick(")||hit.contains(".performClick("));
        assertFalse("Native input belongs to the caller after readiness",hit.contains("sendPointerSync("));
        assertFalse("Do not wait on unrelated accessibility work",activate.contains("getUiAutomation().waitForIdle"));
        return hit;
    }

    @Test public void committedAccessibilityFramesAreNotDelayedByUnrelatedGlobalIdle()throws Exception{
        String accessibility=source("AccessibilityPolishTest.java");
        String hit=nativeEdge();
        String wait=method(accessibility,"private void awaitLayout(","private JSONObject capture(");
        // A 1,335 ms transition outlasted the previous 500 ms quiet period.
        // Keep two committed samples and the longer quiet interval inside the same deadline.
        inOrder(hit,"deadline=SystemClock.elapsedRealtime()+10000;",
                "new NativeHitStability(2,1500)","registerFrameCommitCallback",
                "shown.await(5,TimeUnit.SECONDS)","stability.observe(target,ready,",
                "SystemClock.elapsedRealtime()<deadline");
        assertTrue("Native activation still requires focus and completed layout",hit.contains("target.hasWindowFocus()")&&hit.contains("!target.isLayoutRequested()"));
        assertFalse("Periodic editor accessibility work must not consume the hit-test deadline",hit.contains("getUiAutomation().waitForIdle"));
        assertTrue("Two committed frames still prove stable presentation",wait.contains("new PresentedLayoutStability(2)")&&wait.contains("registerFrameCommitCallback"));
        assertTrue("Focus and layout completion assertions remain strict",wait.contains("view.hasWindowFocus()")&&wait.contains("!view.isLayoutRequested()"));
        inOrder(wait,"PresentedLayoutStability stability=new PresentedLayoutStability(2)",
                "registerFrameCommitCallback","committed.await(5,TimeUnit.SECONDS)",
                "boolean focused=laidOut&&view.hasWindowFocus()","ready[0]=stability.observe(view,focused,");
        assertFalse("Periodic editor accessibility work must not consume the presentation deadline",wait.contains("getUiAutomation().waitForIdle"));
    }

    @Test public void nativeEdgeChecksIndependentRoutingAndActualArrival()throws Exception{
        String hit=nativeEdge();
        assertTrue("The initial sample must use both native and accessibility blockers",
                hit.contains("NativeDispatcherWindows.parse(nativeDump,editor,0)")&&
                hit.contains("dispatch.combine(accessibility)")&&hit.contains("dispatch.containsTarget("));
        // Follow the call instead of comparing offsets in two separate method bodies.
        String activate=method(source("NativeEdgeTap.java"),"void activate(","private void awaitEdge(");
        String clear=method(source("NativeDispatcherWindows.java"),"static boolean clearTarget(","boolean containsTarget(");
        assertTrue("The last dispatcher snapshot must contain the entire unobscured target",
                clear.contains("snapshot!=null && snapshot.containsTarget(left,top,right,bottom)")&&
                clear.contains("&& NativeHitStability.obscuredBottom(left,top,right,bottom,snapshot.blockers)==0"));
        inOrder(hit,"if(settled[0])","finalAccessibility=higherWindows()",
                "NativeDispatcherWindows.parse(h.shell(\"dumpsys input\"),editor,0)",
                "if(finalAccessibility==null||NativeHitStability.obscuredBottom(hit.left,hit.top,hit.right,hit.bottom,finalAccessibility)>0",
                "||!NativeDispatcherWindows.clearTarget(last,hit.left,hit.top,hit.right,hit.bottom)",
                "settled[0]=false;stability.reset();",
                "target!=observed[0]||!target.hasWindowFocus()",
                "!stability.matches(target,current.left,current.top,current.right,current.bottom,",
                "safe.left,safe.top,safe.right,safe.bottom)",
                "settled[0]=false;stability.reset();",
                "assertTrue(\"Phone action must have stable unobscured InputDispatcher hit bounds\",settled[0])");
        assertTrue("Retain the original bottom-edge hit",hit.contains("point[1]=visible.bottom-a.dp(1)"));
        inOrder(activate,"if(action==MotionEvent.ACTION_DOWN)",
                "landedOnTarget.set(selected[0]!=null&&target==selected[0]&&complete",
                "&&safe.contains(actual)","&&actual.contains((int)motion.getRawX(),(int)motion.getRawY())",
                "&&Math.abs(motion.getRawY()-(actual.bottom-a.dp(1)))<=1f",
                "&&Math.abs(motion.getRawX()-actual.exactCenterX())<=1f",
                "a.getWindow().setCallback(observer[0])",
                "awaitEdge(scene,find,frameCheck,selected,point);",
                "new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}",
                "h.inst.sendPointerSync(event)","a.getWindow().setCallback(original[0])",
                "assertEquals(\"One native DOWN arrived at the editor\",1,downs.get())",
                "assertEquals(\"One native UP arrived at the editor\",1,ups.get())",
                "assertTrue(\"The native DOWN hit the complete current target\",landedOnTarget.get())");
        assertEquals("Only one injection site for the DOWN/UP pair",
                activate.indexOf("sendPointerSync("),activate.lastIndexOf("sendPointerSync("));
    }
}
