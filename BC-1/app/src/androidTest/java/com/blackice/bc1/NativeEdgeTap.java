package com.blackice.bc1;

import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import androidx.test.core.app.ActivityScenario;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import static org.junit.Assert.*;

/** Verify the actual native route, then send exactly one bottom-edge gesture. */
final class NativeEdgeTap {
    private final WorkspaceV2Test h;
    private final Context context;

    NativeEdgeTap(WorkspaceV2Test harness) {
        h=harness;
        context=h.inst.getTargetContext();
    }

    // Query the actual interactive window stack off the app thread. The
    // foreground application's insets alone missed a real Taskbar window.
    int[][] higherWindows(){
        java.util.List<AccessibilityWindowInfo> windows=h.inst.getUiAutomation().getWindows();
        try{
            int appLayer=Integer.MIN_VALUE;
            for(AccessibilityWindowInfo window:windows){
                if(window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!window.isFocused())continue;
                AccessibilityNodeInfo root=window.getRoot();
                if(root!=null){
                    try{if(root.getPackageName()!=null&&context.getPackageName().contentEquals(root.getPackageName()))appLayer=window.getLayer();}
                    finally{root.recycle();}
                }
            }
            if(appLayer==Integer.MIN_VALUE)return null;
            ArrayList<int[]> blockers=new ArrayList<>();
            for(AccessibilityWindowInfo window:windows){
                if(window.getLayer()<=appLayer)continue;
                Rect bounds=new Rect();window.getBoundsInScreen(bounds);
                if(!bounds.isEmpty())blockers.add(new int[]{bounds.left,bounds.top,bounds.right,bounds.bottom});
            }
            return blockers.toArray(new int[0][]);
        }finally{for(AccessibilityWindowInfo window:windows)window.recycle();}
    }

    interface FrameCheck { void await() throws Exception; }

    void activate(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find,int source,FrameCheck frameCheck)throws Exception{
        View[] selected={null};
        float[] point=new float[2];
        java.util.concurrent.atomic.AtomicBoolean landedOnTarget=new java.util.concurrent.atomic.AtomicBoolean();
        // Install the observer before sampling so setup cannot delay the checked injection.
        // Observe actual arrival without substituting a click, consuming any
        // event, or altering the view's handlers. A Taskbar ACTION_OUTSIDE
        // rejection alone cannot establish whether the editor got the tap.
        android.view.Window.Callback[] original={null},observer={null};
        java.util.concurrent.atomic.AtomicInteger downs=new java.util.concurrent.atomic.AtomicInteger(),
                ups=new java.util.concurrent.atomic.AtomicInteger();
        scene.onActivity(a->{
            original[0]=a.getWindow().getCallback();
            observer[0]=(android.view.Window.Callback)java.lang.reflect.Proxy.newProxyInstance(
                    android.view.Window.Callback.class.getClassLoader(),
                    new Class<?>[]{android.view.Window.Callback.class},(proxy,method,args)->{
                        MotionEvent motion="dispatchTouchEvent".equals(method.getName())?(MotionEvent)args[0]:null;
                        if(motion!=null){
                            int action=motion.getActionMasked();
                            if(action==MotionEvent.ACTION_DOWN){
                                downs.incrementAndGet();
                                View target=find.apply(a);
                                Rect actual=target==null?new Rect():bounds(target);
                                Rect visible=new Rect();
                                boolean complete=target!=null&&target.isAttachedToWindow()&&target.isShown()
                                        &&target.isEnabled()&&target.getGlobalVisibleRect(visible)&&actual.equals(visible);
                                Rect safe=target==null?new Rect():safeBounds(target);
                                landedOnTarget.set(selected[0]!=null&&target==selected[0]&&complete
                                        &&safe.contains(actual)
                                        &&actual.contains((int)motion.getRawX(),(int)motion.getRawY())
                                        &&Math.abs(motion.getRawY()-(actual.bottom-a.dp(1)))<=1f
                                        &&Math.abs(motion.getRawX()-actual.exactCenterX())<=1f);
                                android.util.Log.i("BC1DeviceTest","Native edge DOWN target="+actual+
                                        " safe="+safe+" hit="+landedOnTarget.get());
                            }
                            if(action==MotionEvent.ACTION_UP)ups.incrementAndGet();
                            android.util.Log.i("BC1DeviceTest","Native editor arrival action="+action+
                                    " raw="+motion.getRawX()+","+motion.getRawY()+" source="+motion.getSource());
                        }
                        try{return method.invoke(original[0],args);}
                        catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
                    });
            a.getWindow().setCallback(observer[0]);
        });
        try{
            awaitEdge(scene,find,frameCheck,selected,point);
            android.util.Log.i("BC1DeviceTest","Injecting one native edge pointer at "+point[0]+","+point[1]+" source="+source);
            long down=SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;
                pointer.toolType=source==InputDevice.SOURCE_MOUSE?MotionEvent.TOOL_TYPE_MOUSE:MotionEvent.TOOL_TYPE_FINGER;
                MotionEvent.PointerCoords coordinate=new MotionEvent.PointerCoords();coordinate.x=point[0];coordinate.y=point[1];coordinate.pressure=action==MotionEvent.ACTION_UP?0:1;coordinate.size=1;
                MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{coordinate},0,
                    source==InputDevice.SOURCE_MOUSE&&action==MotionEvent.ACTION_DOWN?MotionEvent.BUTTON_PRIMARY:0,1,1,0,0,source,0);
                try{h.inst.sendPointerSync(event);}finally{event.recycle();}
            }
            h.inst.waitForIdleSync();
        }finally{
            scene.onActivity(a->{if(a.getWindow().getCallback()==observer[0])a.getWindow().setCallback(original[0]);});
        }
        assertEquals("One native DOWN arrived at the editor",1,downs.get());
        assertEquals("One native UP arrived at the editor",1,ups.get());
        assertTrue("The native DOWN hit the complete current target",landedOnTarget.get());
    }

    private void awaitEdge(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find,
            FrameCheck frameCheck,View[] selected,float[] point)throws Exception{
        // The first cold launch may have a measured drawer while the splash window is
        // still exiting or the drawer's restored scroll position is being applied. Inject
        // just one DOWN/UP, one dp from the edge, after that exact hit box is presented.
        long deadline=SystemClock.elapsedRealtime()+10000;
        boolean[] settled={false};
        // Run 621 spent 1,335 ms settling window transitions after the original hit check.
        // Require a quiet period longer than that recorded gap inside the existing deadline.
        NativeHitStability stability=new NativeHitStability(2,1500);
        String lastNativeDump=null;String[] lastHitState={"No complete routing sample"};
        String editor=context.getPackageName()+"/"+EditorActivity.class.getName();
        do{
            Rect[] prior={null},priorSafe={null};View[] observed={null};CountDownLatch shown=new CountDownLatch(1);
            scene.onActivity(a->{
                View target=find.apply(a);
                if(target==null){stability.reset();return;}
                observed[0]=target;prior[0]=bounds(target);priorSafe[0]=safeBounds(target);
                View root=target.getRootView();
                root.getViewTreeObserver().registerFrameCommitCallback(
                        ()->root.postOnAnimation(()->root.postOnAnimation(shown::countDown)));
                root.invalidate();
            });
            if(observed[0]==null){Thread.sleep(16);continue;}
            assertTrue("Phone action did not reach the display",shown.await(5,TimeUnit.SECONDS));
            if(frameCheck!=null)frameCheck.await();
            int[][] accessibility=higherWindows();
            // CI591's InputDispatcher observed a Taskbar target which the
            // prior accessibility-only precondition did not reject.
            // InputDispatcher's independent native z-order and real touch regions
            // must agree before the original bottom-edge pointer can be injected.
            String nativeDump=h.shell("dumpsys input");
            lastNativeDump=nativeDump;
            NativeDispatcherWindows dispatch=NativeDispatcherWindows.parse(nativeDump,editor,0);
            if(accessibility==null||dispatch==null){
                android.util.Log.i("BC1DeviceTest","Native hit snapshot unavailable: accessibility="+(accessibility!=null)+" dispatcher="+(dispatch!=null));
                if(dispatch==null)for(String line:nativeDump.split("\\R")){
                    if(line.contains("name=")&&(line.contains(editor)||line.contains(" Taskbar")))
                        android.util.Log.i("BC1DeviceTest","Relevant native window: "+line.trim());
                }
                stability.reset();Thread.sleep(50);continue;
            }
            int[][] blockers=dispatch.combine(accessibility);
            scene.onActivity(a->{
                View target=find.apply(a);
                if(target==null||target!=observed[0]){stability.reset();return;}
                Rect current=bounds(target),safe=safeBounds(target);
                boolean ready=target.hasWindowFocus()&&target.isShown()&&!target.isLayoutRequested()
                        &&!target.getRootView().isLayoutRequested()&&prior[0].equals(current)&&priorSafe[0].equals(safe)&&target.isEnabled()
                        &&dispatch.containsTarget(current.left,current.top,current.right,current.bottom);
                int obscured=NativeHitStability.obscuredBottom(current.left,current.top,current.right,current.bottom,blockers);
                int reveal=safe.isEmpty()?obscured:NativeHitStability.bottomReveal(current.bottom,safe.bottom,obscured);
                lastHitState[0]="target="+current+" safe="+safe+" ready="+ready+" covered="+obscured+" reveal="+reveal
                        +" nativeApp="+java.util.Arrays.deepToString(dispatch.appRegion)
                        +" nativeBlockers="+java.util.Arrays.deepToString(dispatch.blockers)
                        +" accessibilityBlockers="+java.util.Arrays.deepToString(accessibility);
                if(reveal>0){
                    stability.reset();
                    // Reveal the *same whole target*, including the original
                    // one-dp bottom-edge hit point. Never retry a delivered tap.
                    target.requestRectangleOnScreen(new Rect(0,0,target.getWidth(),
                            target.getHeight()+reveal+a.dp(2)),true);
                    android.util.Log.i("BC1DeviceTest","Waiting for unobscured native hit: "+lastHitState[0]);
                    return;
                }
                if(!stability.observe(target,ready,current.left,current.top,current.right,current.bottom,
                        safe.left,safe.top,safe.right,safe.bottom,blockers))return;
                Rect visible=fullyVisible(target);
                point[0]=visible.exactCenterX();point[1]=visible.bottom-a.dp(1);selected[0]=target;settled[0]=true;
            });
            if(settled[0]){
                // One final independent native snapshot immediately before the
                // first injection. No retry is ever allowed after a DOWN.
                int[][] finalAccessibility=higherWindows();
                NativeDispatcherWindows last=NativeDispatcherWindows.parse(h.shell("dumpsys input"),editor,0);
                Rect hit=prior[0];
                if(finalAccessibility==null||NativeHitStability.obscuredBottom(hit.left,hit.top,hit.right,hit.bottom,finalAccessibility)>0
                        ||!NativeDispatcherWindows.clearTarget(last,hit.left,hit.top,hit.right,hit.bottom)){
                    settled[0]=false;stability.reset();
                }else scene.onActivity(a->{
                    View target=find.apply(a);
                    Rect current=target==null?new Rect():bounds(target),safe=target==null?new Rect():safeBounds(target);
                    if(target!=observed[0]||!target.hasWindowFocus()||!target.isShown()
                            ||!target.isEnabled()||target.isLayoutRequested()||target.getRootView().isLayoutRequested()
                            ||!stability.matches(target,current.left,current.top,current.right,current.bottom,
                                    safe.left,safe.top,safe.right,safe.bottom)){
                        settled[0]=false;stability.reset();
                    }
                });
            }
            if(!settled[0])Thread.sleep(50);
        }while(!settled[0]&&SystemClock.elapsedRealtime()<deadline);
        if(!settled[0]){
            android.util.Log.i("BC1DeviceTest","Last native hit state: "+lastHitState[0]);
            // Save the real native routing section from the failed fixture.
            // A focused-window name alone cannot diagnose a missing window list.
            java.io.File qa=new java.io.File(context.getFilesDir(),"qa");
            if(qa.isDirectory()||qa.mkdirs())
                java.nio.file.Files.write(new java.io.File(qa,"part2-native-hit-routing.txt").toPath(),
                        NativeDispatcherWindows.routingEvidence(lastNativeDump).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue("Phone action must have stable unobscured InputDispatcher hit bounds",settled[0]);
    }
    private static Rect safeBounds(View target){
        View root=target.getRootView();Rect safe=new Rect();root.getWindowVisibleDisplayFrame(safe);
        WindowInsets insets=target.getRootWindowInsets();
        if(insets!=null){
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int[] xy=new int[2];root.getLocationOnScreen(xy);
            if(!safe.intersect(xy[0]+bars.left,xy[1]+bars.top,xy[0]+root.getWidth()-bars.right,xy[1]+root.getHeight()-bars.bottom))safe.setEmpty();
        }
        return safe;
    }
    private static Rect bounds(View view){int[] xy=new int[2];view.getLocationOnScreen(xy);return new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());}
    private static Rect fullyVisible(View view){Rect visible=new Rect();assertTrue("Action is visible",view.getGlobalVisibleRect(visible));assertEquals("Complete target is reachable",bounds(view),visible);return visible;}
}
