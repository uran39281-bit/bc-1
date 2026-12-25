package com.blackice.bc1;

import android.content.Context;
import android.net.Uri;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.Keyframes;
import com.blackice.bc1.editor.MediaImporter;
import com.blackice.bc1.editor.Motion;
import java.io.File;
import java.util.Arrays;
import java.util.List;

/** One visible channel per case. The control renders have no time-varying properties. */
final class MotionFixtures {
    private MotionFixtures() {}

    private static final long DURATION = 4000, RISE = 900, HOLD = 2800;
    private static final int[] EASING = {1, 2, 3, -1};

    static EditProject create(Context context, String id, File image, File video) throws Exception {
        if (labCase(id)) return createLab(context,id,image,video);
        String[] parts = id.split("/", -1);
        if (parts.length != 3 || !parts[0].equals("keyframe"))
            throw new IllegalArgumentException(id);
        int channel = Arrays.asList(Motion.PROPERTIES).indexOf(parts[1]);
        if (channel < 0 || channel == Motion.VOLUME) throw new IllegalArgumentException(id);
        boolean trimmed = parts[2].equals("trim-seek-resume");
        boolean eased = parts[2].equals("easing");
        if (!trimmed && !eased && !parts[2].equals("linear")) throw new IllegalArgumentException(id);

        EditProject project = new EditProject();
        project.name = id;
        project.previewHeight = 360;
        project.frameRate = 30;
        EditProject.Clip c = new MediaImporter(context).importClip(
                Uri.fromFile(eased ? video : image), false);
        if (c.image == eased || c.audioOnly || c.width != 320 || c.height != 180 ||
                (eased && c.sourceDurationMs < DURATION)) {
            throw new IllegalArgumentException("Wrong input media for " + id);
        }
        project.clips.add(c);
        c.outMs = trimmed ? 5000 : DURATION;
        c.volume = 0f;
        c.scale = .60f;
        float start, finish;
        switch (channel) {
            case Motion.X: case Motion.Y:
                start = -.34f; finish = .34f; break;
            case Motion.SCALE:
                start = .42f; finish = .96f; break;
            case Motion.ROTATION:
                c.scale = .50f;
                start = -27f; finish = 27f; break;
            case Motion.OPACITY:
                c.scale = 1f;
                start = .12f; finish = 1f; break;
            case Motion.INTENSITY:
                c.scale = 1f;
                c.addEffect(25); // Invert has a visible, monotonic strength on color patches.
                start = 0f; finish = 1f; break;
            case Motion.SKEW_X: case Motion.SKEW_Y:
                c.scale = .55f;
                start = -22f; finish = 22f; break;
            case Motion.ANCHOR_X: case Motion.ANCHOR_Y:
                // An identity transform would make all anchor positions indistinguishable.
                c.scale = .55f;
                start = -.72f; finish = .72f; break;
            case Motion.HEIGHT:
                c.scale = .80f;
                start = .35f; finish = .95f; break;
            default: throw new IllegalArgumentException("Missing fixture for " + id);
        }
        set(c, channel, start);
        long offset = trimmed ? 700 : 0;
        Motion.Key left = new Motion.Key(offset + RISE, start);
        int preset = eased ? EASING[channel % EASING.length] : 0;
        if (preset == -1) {
            // A custom cubic with x(t) = t and y(t) = t^3, independently solvable.
            left.easingToNext = -1;
            left.x1 = 1f / 3f; left.x2 = 2f / 3f;
            left.y1 = 0f; left.y2 = 0f;
        } else {
            Keyframes.ease(left, preset);
        }
        // Motion holds its first and last values outside this interval.
        c.motion.put(channel, left);
        c.motion.put(channel, new Motion.Key(offset + HOLD, finish));
        if (trimmed) project.trim(0, offset, offset + DURATION);
        project.validate();
        if (c.inMs != offset || project.durationMs() != DURATION)
            throw new AssertionError("Unexpected source range for " + id);
        return project;
    }

    static boolean labCase(String id) { return id.startsWith("motion-lab/"); }
    static boolean labDolly(String id) { return id.startsWith("motion-lab/dolly-zoom/"); }
    static boolean labPulse(String id) { return id.startsWith("motion-lab/zoom-pulse/"); }
    private static EditProject createLab(Context context,String id,File image,File video) throws Exception {
        String[] parts=id.split("/");
        if(parts.length!=3||(!parts[2].equals("image")&&!parts[2].equals("video")))
            throw new IllegalArgumentException(id);
        String preset;
        switch(parts[1]){
            case "dolly-zoom":preset="Dolly Zoom";break;
            case "zoom-pulse":preset="Zoom Pulse";break;
            case "push-in":preset="Push In";break;
            case "pull-out":preset="Pull Out";break;
            case "drift-up":preset="Drift Up";break;
            case "drift-down":preset="Drift Down";break;
            case "pan-left":preset="Pan Left";break;
            case "pan-right":preset="Pan Right";break;
            case "roll-in-left":preset="Roll In Left";break;
            case "roll-in-right":preset="Roll In Right";break;
            default:throw new IllegalArgumentException(id);
        }
        boolean still=parts[2].equals("image");
        EditProject project=new EditProject();
        project.name=id;project.previewHeight=360;project.frameRate=30;project.setCanvasRatio("16:9");
        EditProject.Clip clip=new MediaImporter(context).importClip(Uri.fromFile(still?image:video),false);
        if(clip.image!=still||clip.audioOnly||clip.width!=320||clip.height!=180||clip.sourceDurationMs<DURATION)
            throw new IllegalArgumentException("Wrong input media for "+id);
        clip.outMs=DURATION;clip.volume=0;clip.scale=.65f;clip.heightScale=clip.scale*clip.aspect;
        float[] values=new float[Motion.COUNT];
        values[Motion.SCALE]=clip.scale;values[Motion.HEIGHT]=clip.heightScale;values[Motion.Y]=clip.y;values[Motion.X]=clip.x;
        values[Motion.ROTATION]=clip.rotation;
        if(labDolly(id)){
            EditProject.Overlay subject=new EditProject.Overlay();
            subject.text="CURVED TITLE";subject.x=subject.y=0;subject.scale=2.1f;
            subject.color=0xFFFFD020;subject.endMs=DURATION;
            project.overlays.add(subject);
        }
        if(id.startsWith("motion-lab/roll-in-")){
            // The playhead is halfway between two existing keys. A static
            // rotation fallback would incorrectly settle at zero degrees.
            clip.motion.put(Motion.ROTATION,new Motion.Key(clip.inMs,4f));
            clip.motion.put(Motion.ROTATION,new Motion.Key(clip.outMs,20f));
        }
        float[] pose=Keyframes.motionLabValues(clip.motion,clip.inMs+DURATION/2,values,-1f);
        Keyframes.preset(clip.motion,preset,clip.inMs,clip.outMs,pose);
        project.clips.add(clip);project.validate();
        return project;
    }

    /** Independent expected template parameter at the actual frame time.
     * Scale templates return a multiplier. Directional templates return an offset. */
    static double labValue(String id,long ms) {
        if(labDolly(id)){
            // Independent fixed references. Distance in sixteenths of a unit.
            int[] depth={64,63,60,55,48,41,36,33,32};
            double u=Math.max(0,Math.min(8,(ms-1000)/250d));
            int i=Math.min(7,(int)u);
            double a=3d*depth[i]/(depth[i]+64), b=3d*depth[i+1]/(depth[i+1]+64);
            return a+(b-a)*(u-i);
        }
        if(labPulse(id)) {
            double t=Math.max(0,1-Math.abs(ms-2000)/1000d);
            return 1+.4*easeInOut(t);
        }
        double t=Math.max(0,Math.min(1,(ms-1000)/2000d));
        double remaining=1-easeInOut(t);
        if(id.startsWith("motion-lab/push-in/"))return 1-.35*remaining;
        if(id.startsWith("motion-lab/pull-out/"))return 1+.4*remaining;
        if(id.startsWith("motion-lab/drift-up/")||id.startsWith("motion-lab/pan-left/"))return .35*remaining;
        if(id.startsWith("motion-lab/drift-down/")||id.startsWith("motion-lab/pan-right/"))return -.35*remaining;
        if(id.startsWith("motion-lab/roll-in-left/"))return 22*remaining;
        if(id.startsWith("motion-lab/roll-in-right/"))return -22*remaining;
        throw new IllegalArgumentException(id);
    }
    private static double easeInOut(double t) { return t<.5?2*t*t:1-2*(1-t)*(1-t); }
    private static EditProject freezeLab(EditProject animated,long ms) {
        EditProject reference=animated.copy();
        EditProject.Clip clip=reference.clips.get(0);
        int axis=animated.name.startsWith("motion-lab/drift-")?Motion.Y
                :animated.name.startsWith("motion-lab/pan-")?Motion.X
                :animated.name.startsWith("motion-lab/roll-in-")?Motion.ROTATION:-1;
        double v=labValue(animated.name,ms);
        // Roll masters must settle on the independent midpoint (4 + 20) / 2.
        float base=axis==Motion.Y?clip.y:axis==Motion.X?clip.x:12f;
        int found=0;
        for(int property=0;property<Motion.COUNT;property++){
            List<Motion.Key> keys=clip.motion.curves.get(property);
            boolean affected=axis>=0?property==axis:property==Motion.SCALE||property==Motion.HEIGHT;
            if(!affected){
                if(!keys.isEmpty())throw new AssertionError("Unexpected Motion Lab key property");
                continue;
            }
            if(keys.size()!=(labDolly(animated.name)?11:labPulse(animated.name)?5:4))throw new AssertionError("Missing authored Motion Lab keys");
            float fixed=axis>=0?(float)(base+v)
                    :(float)((property==Motion.SCALE?clip.scale:clip.heightScale)*v);
            // The expected image uses the independently evaluated fixed property.
            // Check the persisted animation too, but never use that value for the reference.
            float authored=clip.motion.value(property,clip.inMs+ms,Float.NaN);
            if(!(Math.abs(authored-fixed)<1e-5f))throw new AssertionError("Motion Lab curve differs from template");
            set(clip,property,fixed);keys.clear();found++;
        }
        if(found!=(axis>=0?1:2))throw new AssertionError("Incomplete Motion Lab channels");
        reference.validate();return reference;
    }

    /** Calculate the authored curve without consulting Motion.value/ease or render state. */
    static EditProject freeze(EditProject animated, long timelineMs) {
        if(labCase(animated.name))return freezeLab(animated,timelineMs);
        if (animated.clips.size() != 1 || timelineMs < 0 || timelineMs > DURATION)
            throw new IllegalArgumentException("Invalid motion reference");
        EditProject reference = animated.copy();
        EditProject.Clip c = reference.clips.get(0);
        int found = 0;
        for (int property = 0; property < Motion.COUNT; property++) {
            List<Motion.Key> keys = c.motion.curves.get(property);
            if (keys.isEmpty()) continue;
            if (keys.size() != 2 || ++found != 1) throw new AssertionError("Expected a single ramp");
            Motion.Key a = keys.get(0), b = keys.get(1);
            if (a.timeMs != c.inMs + RISE || b.timeMs != c.inMs + HOLD)
                throw new AssertionError("Key times changed on trim");
            double t = Math.max(0d, Math.min(1d, (timelineMs - RISE) / (double)(HOLD - RISE)));
            double u;
            switch (a.easingToNext) {
                case 0: u = t; break;
                case 1: u = t * t; break;
                case 2: u = t * (2 - t); break;
                case 3: u = t < .5 ? 2*t*t : 1 - 2*(1-t)*(1-t); break;
                case -1: u = t * t * t; break;
                default: throw new AssertionError("Unsupported easing");
            }
            set(c, property, (float)((1 - u) * a.value + u * b.value));
            keys.clear();
        }
        if (found != 1) throw new AssertionError("No motion keys");
        reference.validate();
        return reference;
    }

    static EditProject bypass(EditProject animated) {
        return freeze(animated, 0);
    }

    private static void set(EditProject.Clip c, int property, float value) {
        switch (property) {
            case Motion.X: c.x = value; break;
            case Motion.Y: c.y = value; break;
            case Motion.SCALE: c.scale = value; break;
            case Motion.ROTATION: c.rotation = value; break;
            case Motion.OPACITY: c.opacity = value; break;
            case Motion.INTENSITY: c.intensity = value; break;
            case Motion.SKEW_X: c.skewX = value; break;
            case Motion.SKEW_Y: c.skewY = value; break;
            case Motion.ANCHOR_X: c.anchorX = value; break;
            case Motion.ANCHOR_Y: c.anchorY = value; break;
            case Motion.HEIGHT: c.heightScale = value; break;
            default: throw new IllegalArgumentException("Unsupported visual channel " + property);
        }
    }
}
