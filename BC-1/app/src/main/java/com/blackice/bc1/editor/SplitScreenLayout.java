package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Arrange independent concurrent video/image clips in non-overlapping screen panels.
 * Fit preserves source aspect; normal transform fields carry the layout through
 * undo, project persistence, live draw, prepared Play and export without a new effect ID.
 * The operation does not move clips, replace media, crop or overwrite authored keys. */
public final class SplitScreenLayout {
    private SplitScreenLayout() {}

    public enum Layout {
        SIDE_BY_SIDE("Side by side", new double[][]{{0,0,.5,1},{.5,0,1,1}}),
        STACKED("Stacked", new double[][]{{0,0,1,.5},{0,.5,1,1}}),
        THREE_LEFT("Three · large left", new double[][]{{0,0,.5,1},{.5,0,1,.5},{.5,.5,1,1}}),
        THREE_TOP("Three · large top", new double[][]{{0,0,1,.5},{0,.5,.5,1},{.5,.5,1,1}}),
        GRID("Four · 2 × 2", new double[][]{{0,0,.5,.5},{.5,0,1,.5},{0,.5,.5,1},{.5,.5,1,1}});

        public final String label;
        private final double[][] cells; // x/y fractions down/right from the top left
        Layout(String label,double[][] cells){this.label=label;this.cells=cells;}
        public int count(){return cells.length;}
    }

    public static Layout[] choices(int count) {
        List<Layout> out=new ArrayList<>();
        for(Layout layout:Layout.values())if(layout.count()==count)out.add(layout);
        return out.toArray(new Layout[0]);
    }

    /** Stable selection across a native dialog handoff and subsequent confirmation. */
    public static final class Request {
        private final String projectId;
        private final List<Integer> indices;
        private final List<String> clipIds;

        private Request(EditProject project,List<Integer> selected) {
            projectId=project.id;
            indices=new ArrayList<>(selected);
            clipIds=new ArrayList<>();
            for(int i:indices)clipIds.add(project.clips.get(i).id);
        }

        public static Request capture(EditProject project,List<Integer> selected) {
            if(project==null||selected==null||SplitScreenLayout.choices(selected.size()).length==0)
                throw new IllegalArgumentException("Select two, three or four visual clips.");
            Set<Integer> seen=new HashSet<>();
            for(Integer i:selected)if(i==null||i<0||i>=project.clips.size()||!seen.add(i))
                throw new IllegalArgumentException("Select distinct visual clips.");
            return new Request(project,selected);
        }

        public Layout[] choices(){return SplitScreenLayout.choices(indices.size());}

        public boolean matches(EditProject project,List<Integer> selected) {
            if(project==null||!projectId.equals(project.id)||!indices.equals(selected))return false;
            for(int n=0;n<indices.size();n++){
                int i=indices.get(n);
                if(i>=project.clips.size()||!clipIds.get(n).equals(project.clips.get(i).id))return false;
            }
            return true;
        }

        public void apply(EditProject project,List<Integer> selected,Layout layout) {
            if(!matches(project,selected))
                throw new IllegalArgumentException("Selection changed. Open Split Screen again.");
            SplitScreenLayout.apply(project,indices,layout);
        }
    }

    private static final int[] SPATIAL={Motion.X,Motion.Y,Motion.SCALE,Motion.HEIGHT,
            Motion.ROTATION,Motion.SKEW_X,Motion.SKEW_Y,Motion.ANCHOR_X,Motion.ANCHOR_Y};

    /** The first selected clip occupies the first (top/left) cell, etc.
     * Check every input before publishing even the first transform. */
    public static void apply(EditProject project,List<Integer> selected,Layout layout) {
        if(project==null||selected==null||layout==null||selected.size()!=layout.count())
            throw new IllegalArgumentException("Select the required two, three or four visual clips.");
        double frameAspect=project.canvasAspect();
        Set<Integer> indices=new HashSet<>(),tracks=new HashSet<>();
        List<EditProject.Clip> clips=new ArrayList<>();
        List<TransformMath.Transform> poses=new ArrayList<>();
        List<EditProject.Placement> placements=project.placements();
        ParentTransforms parents=new ParentTransforms(project);
        long sharedStart=0,sharedEnd=Long.MAX_VALUE;
        for(int i=0;i<selected.size();i++){
            Integer index=selected.get(i);
            if(index==null||index<0||index>=placements.size()||!indices.add(index))
                throw new IllegalArgumentException("Select distinct visual clips.");
            EditProject.Placement placement=placements.get(index);
            EditProject.Clip c=placement.clip;
            if(!c.supportsEffects()||!tracks.add(c.track))
                throw new IllegalArgumentException("Split Screen needs visual clips on distinct tracks.");
            if(project.tracks[c.track].locked||!LayerOps.renders(project,c,true))
                throw new IllegalArgumentException("Unlock and show all selected clip tracks (exit Solo if needed).");
            if(ParentTransforms.linked(c)||!parents.childrenOf(c.id).isEmpty())
                throw new IllegalArgumentException("Detach joint movement before arranging these clips.");
            for(int property:SPATIAL)if(!c.motion.curves.get(property).isEmpty())
                throw new IllegalArgumentException("Split Screen does not replace transform keyframes. Choose clips without spatial animation.");
            if(c.width<=0||c.height<=0)
                throw new IllegalArgumentException("Source dimensions are unknown. Use Fit on the clip to measure its media first.");
            sharedStart=Math.max(sharedStart,placement.startMs+placement.incomingMs);
            sharedEnd=Math.min(sharedEnd,placement.endMs-placement.outgoingMs);
            double[] cell=layout.cells[i];
            double[] fitted=TransformMath.fittedHalf(frameAspect,c.width/(double)c.height);
            double scale=Math.min((cell[2]-cell[0])*frameAspect/(2*fitted[0]),
                    (cell[3]-cell[1])/(2*fitted[1]));
            TransformMath.Transform pose=new TransformMath.Transform();
            pose.x=(float)(cell[0]+cell[2]-1);
            pose.y=(float)(1-cell[1]-cell[3]);
            pose.scale=(float)scale;
            if(!Motion.allowed(Motion.SCALE,pose.scale)||!Motion.allowed(Motion.HEIGHT,pose.scale))
                throw new IllegalArgumentException("Split Screen size is outside the supported transform range.");
            clips.add(c);poses.add(pose);
        }
        if(sharedEnd<sharedStart||sharedEnd-sharedStart<EditProject.MIN_CLIP_MS)
            throw new IllegalArgumentException("Clips must overlap for at least 0.10 seconds outside transitions.");

        // The stored transforms are editable; leave flip, effect, opacity, audio,
        // trim, speed, URI, clip identity and every curve untouched.
        for(int i=0;i<clips.size();i++){
            EditProject.Clip c=clips.get(i);
            TransformMath.Transform pose=poses.get(i);
            c.x=pose.x;c.y=pose.y;c.scale=pose.scale;c.heightScale=pose.scale;c.aspect=1;
            c.rotation=0;c.skewX=0;c.skewY=0;c.anchorX=0;c.anchorY=0;
        }
    }
}
