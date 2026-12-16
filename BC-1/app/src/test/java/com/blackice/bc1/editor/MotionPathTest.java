package com.blackice.bc1.editor;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class MotionPathTest {
    private static EditProject.Overlay path() {
        return MotionPath.create(new float[]{-.5f,.5f,.5f,.5f,.5f,-.5f},0,6000);
    }
    private static EditProject project(EditProject.Overlay layer) {
        EditProject project=new EditProject();project.overlays.add(layer);return project;
    }
    private static void rejects(Runnable action) {
        try {action.run();fail("Invalid route was accepted");}
        catch(IllegalArgumentException expected) {/* Original project stays unchanged. */}
    }
    private static void reveal(EditProject.Overlay layer) {
        Motion.Key start=new Motion.Key(0,0);Keyframes.ease(start,3);
        layer.motion.put(Motion.DRAW_PROGRESS,start);
        layer.motion.put(Motion.DRAW_PROGRESS,new Motion.Key(4000,1));
    }

    @Test public void createdPathOwnsItsPointsAndUsesNativeTransform() {
        float[] points={-.75f,.25f,.5f,-.4f};
        EditProject.Overlay layer=MotionPath.create(points,1200,7200);
        points[0]=.1f;
        assertEquals(-.75f,layer.routePoints[0],0);
        assertEquals(MotionPath.SHAPE,layer.shape);assertEquals("Motion path",layer.label());
        assertEquals(0,layer.x,0);assertEquals(0,layer.y,0);assertEquals(1,layer.scale,0);
        assertEquals(1200,layer.startMs);assertEquals(7200,layer.endMs);
        project(layer).validate();
    }

    @Test public void pointsStyleAndRevealRoundTripWithOrdinaryProjectCodec() throws Exception {
        EditProject.Overlay layer=path();layer.name="Supply route";layer.routeArrow=true;
        layer.routeWidth=.01f;layer.routeProgress=.4f;layer.color=0xffbad777;
        layer.x=.1f;layer.y=-.2f;layer.scale=.9f;layer.rotation=12;reveal(layer);
        String encoded=ProjectStore.encode(project(layer));
        EditProject restored=ProjectStore.decode(encoded);EditProject.Overlay back=restored.overlays.get(0);
        assertArrayEquals(layer.routePoints,back.routePoints,0);
        assertTrue(back.routeArrow);assertFalse(back.routeClosed);assertFalse(back.routeFilled);
        assertEquals(layer.routeWidth,back.routeWidth,0);assertEquals(.4f,back.routeProgress,0);
        assertEquals(layer.color,back.color);assertEquals(layer.x,back.x,0);assertEquals(layer.rotation,back.rotation,0);
        assertEquals(0,MotionPath.progress(back,0),0);assertEquals(.5f,MotionPath.progress(back,2000),.0001f);
        assertEquals(1,MotionPath.progress(back,4000),0);assertEquals(1,MotionPath.progress(back,5000),0);
        assertEquals(encoded,ProjectStore.encode(restored));
    }

    @Test public void snapshotsAndDuplicatesDoNotSharePointsOrAnimation() {
        EditProject.Overlay layer=path();reveal(layer);EditProject original=project(layer);
        EditProject snapshot=original.copy();EditProject.Overlay duplicate=layer.copy();
        snapshot.overlays.get(0).routePoints[0]=.7f;
        snapshot.overlays.get(0).motion.curves.get(Motion.DRAW_PROGRESS).get(0).value=.3f;
        duplicate.routePoints[2]=.9f;
        assertEquals(-.5f,layer.routePoints[0],0);assertEquals(.5f,layer.routePoints[2],0);
        assertEquals(0,layer.motion.curves.get(Motion.DRAW_PROGRESS).get(0).value,0);
        assertEquals(layer.id,snapshot.overlays.get(0).id);assertNotEquals(layer.id,duplicate.id);
    }

    @Test public void schemaTwelveAndTwelveMotionChannelsRemainReadable() throws Exception {
        EditProject.Overlay title=new EditProject.Overlay();title.text="Existing title";
        title.motion.put(Motion.X,new Motion.Key(500,.25f));
        JSONObject old=new JSONObject(ProjectStore.encode(project(title)));old.put("schema",12);
        JSONObject item=old.getJSONArray("overlays").getJSONObject(0);
        JSONArray channels=item.getJSONArray("motion"),twelve=new JSONArray();
        for(int i=0;i<12;i++)twelve.put(channels.getJSONArray(i));
        item.put("motion",twelve);item.remove("route");
        EditProject restored=ProjectStore.decode(old.toString());EditProject.Overlay back=restored.overlays.get(0);
        assertEquals("Existing title",back.text);assertNull(back.routePoints);
        assertEquals(.25f,back.motion.value(Motion.X,500,0),0);
        assertEquals(Motion.COUNT,back.motion.curves.size());
        assertTrue(back.motion.curves.get(Motion.DRAW_PROGRESS).isEmpty());
        restored.validate();
    }

    @Test public void geometricLengthRespectsCanvasAspectAndClosingEdge() {
        EditProject.Overlay layer=path();
        assertEquals(1250,MotionPath.length(layer,1600,900),.0001);
        layer.routeClosed=true;
        assertEquals(1250+Math.hypot(800,450),MotionPath.length(layer,1600,900),.0001);
    }

    @Test public void trimmingKeepsRevealAttachedToContent() {
        EditProject.Overlay layer=path();reveal(layer);
        float originalAtTwoSeconds=MotionPath.progress(layer,2000);
        layer.trimKeys(1000);layer.startMs+=1000;
        assertEquals(originalAtTwoSeconds,MotionPath.progress(layer,1000),.0001f);
        project(layer).validate();
    }

    @Test public void malformedPointsAndStylesAreRejected() {
        for(float[] points:new float[][]{null,{}, {0,0}, {0,0,1}, {0,0,0,0},
                {0,0,Float.NaN,1}, {0,0,Float.POSITIVE_INFINITY,1}, {0,0,1.01f,0},
                new float[(MotionPath.MAX_POINTS+1)*2]})
            rejects(()->MotionPath.create(points,0,1000));
        rejects(()->MotionPath.create(new float[]{0,0,1,1},-1,1000));
        rejects(()->MotionPath.create(new float[]{0,0,1,1},0,99));
        EditProject.Overlay layer=path();layer.routeClosed=true;layer.routeFilled=true;project(layer).validate();
        layer.routePoints=new float[]{0,0,1,1,0,0};rejects(()->project(layer).validate());
        layer.routePoints=new float[]{0,0,1,1,1,0};layer.routeClosed=false;rejects(()->project(layer).validate());
        layer.routeFilled=false;
        for(float width:new float[]{0,Float.NaN,.151f}){layer.routeWidth=width;rejects(()->project(layer).validate());}
        layer.routeWidth=MotionPath.DEFAULT_WIDTH;
        for(float progress:new float[]{-.01f,1.01f,Float.NaN}){layer.routeProgress=progress;rejects(()->project(layer).validate());}
        layer.routeProgress=1;layer.imageUri="content://unexpected/image";rejects(()->project(layer).validate());
    }

    @Test public void revealCurveRejectsOutOfRangeValuesAndStockShapesNeedNoPoints() {
        EditProject.Overlay layer=path();layer.motion.put(Motion.DRAW_PROGRESS,new Motion.Key(0,1.5f));
        rejects(()->project(layer).validate());
        layer.motion.curves.get(Motion.DRAW_PROGRESS).clear();layer.shape=2;
        rejects(()->project(layer).validate());
        MotionPath.clear(layer);project(layer).validate();assertNull(layer.routePoints);
        assertFalse(contains(ShapeCatalog.ids(),MotionPath.SHAPE));
        rejects(()->ShapeCatalog.create(MotionPath.SHAPE,0));
    }

    @Test public void missingOrOversizedRouteDataCannotDecode() throws Exception {
        JSONObject encoded=new JSONObject(ProjectStore.encode(project(path())));
        encoded.getJSONArray("overlays").getJSONObject(0).remove("route");
        try{ProjectStore.decode(encoded.toString());fail("Path without points was decoded");}
        catch(IllegalArgumentException expected){}
        encoded=new JSONObject(ProjectStore.encode(project(path())));
        JSONArray tooMany=new JSONArray();for(int i=0;i<(MotionPath.MAX_POINTS+1)*2;i++)tooMany.put(0);
        encoded.getJSONArray("overlays").getJSONObject(0).getJSONObject("route").put("points",tooMany);
        try{ProjectStore.decode(encoded.toString());fail("Oversized path was decoded");}
        catch(org.json.JSONException expected){}
    }

    private static boolean contains(int[] values,int wanted){for(int value:values)if(value==wanted)return true;return false;}
}
