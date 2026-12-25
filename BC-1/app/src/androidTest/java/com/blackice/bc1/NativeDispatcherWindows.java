package com.blackice.bc1;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** InputDispatcher, not the accessibility tree, owns the native pointer routing order. */
final class NativeDispatcherWindows {
    private static final Pattern WINDOW=Pattern.compile("^\\s*\\d+: name=(.*?), id=-?\\d+, displayId=(\\d+), (.*)$");
    private static final Pattern DISPLAY=Pattern.compile("Display: (\\d+)");
    private static final Pattern CONFIG=Pattern.compile("inputConfig=([^,]*),");
    private static final Pattern RECT=Pattern.compile("\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]");
    final int[][] appRegion,blockers;

    private NativeDispatcherWindows(int[][] appRegion,int[][] blockers){
        this.appRegion=appRegion;this.blockers=blockers;
    }

    /**
     * dumpsys input lists native windows in front-to-back order for each display.
     * A null result is not a clear surface: it means the snapshot is unavailable,
     * malformed, or does not contain a touchable editor window.
     */
    static NativeDispatcherWindows parse(String dump,String editor,int displayId){
        if(dump==null||!dump.contains("Input Dispatcher State:"))return null;
        ArrayList<int[]> blockers=new ArrayList<>();
        boolean dispatcher=false,selectedDisplay=false,windows=false,logicalSize=false;
        int windowIndent=-1;
        DisplayTransform transform=null;
        String[] lines=dump.split("\\R");
        for(int i=0;i<lines.length;i++){
            String line=lines[i],trimmed=line.trim();
            if(trimmed.equals("Input Dispatcher State:")){dispatcher=true;continue;}
            if(!dispatcher)continue;
            Matcher display=DISPLAY.matcher(trimmed);
            if(display.matches()){
                selectedDisplay=display.group(1).equals(Integer.toString(displayId));
                windows=false;logicalSize=false;transform=null;continue;
            }
            if(!selectedDisplay)continue;
            if(trimmed.equals("Windows:")){windows=true;windowIndent=line.indexOf('W');continue;}
            if(!windows){
                if(trimmed.startsWith("logicalSize="))logicalSize=true;
                // This is the display transform, NOT the per-window transform
                // dumped between window rows. Only the former maps regions to
                // the logical coordinates used by View and input injection.
                if(trimmed.startsWith("transform (")){
                    if(transform!=null)return null;
                    // Android omits matrix rows for the explicit identity transform.
                    if(trimmed.equals("transform (ROT_0) (IDENTITY)")){
                        transform=DisplayTransform.IDENTITY;
                    }else{
                        if(i+3>=lines.length)return null;
                        transform=DisplayTransform.parse(lines[i+1],lines[i+2],lines[i+3]);
                        if(transform==null)return null;
                        i+=3;
                    }
                }
                continue;
            }
            if(trimmed.isEmpty())continue;
            int indent=0;while(indent<line.length()&&Character.isWhitespace(line.charAt(indent)))indent++;
            // Newer dumps include the per-window matrix at the same indent
            // as Windows:. It does not terminate the z-ordered window list.
            if(indent==windowIndent&&trimmed.startsWith("transform ("))continue;
            if(indent<windowIndent||(indent==windowIndent&&!trimmed.matches("\\d+:.*")))return null;
            Matcher window=WINDOW.matcher(line);
            if(!window.matches()){
                // A malformed numbered window above the editor cannot be
                // silently ignored, even if its displayId field is missing.
                if(trimmed.matches("\\d+:.*"))return null;
                continue;
            }
            if(!window.group(2).equals(Integer.toString(displayId)))return null;
            String name=window.group(1),details=window.group(3);
            boolean quoted=name.startsWith("'")&&name.endsWith("'");
            if(name.isEmpty()||name.equals("'")||name.startsWith("'")!=name.endsWith("'"))return null;
            if(quoted)name=name.substring(1,name.length()-1);
            // Legacy quoted test/older dump format already used logical
            // coordinates. The observed modern format needs its transform,
            // even when the matrix is identity. Unknown geometry fails closed.
            if(transform==null&&(!quoted||logicalSize))return null;
            Matcher config=CONFIG.matcher(details);
            if(!config.find())return null;
            String flags=config.group(1);
            boolean inert=flags.contains("NOT_VISIBLE")||flags.contains("NOT_TOUCHABLE")||flags.contains("SPY");
            boolean target=name.equals(editor)||name.endsWith(" "+editor)||name.endsWith(" "+editor+"}");
            if(inert){if(target)return null;continue;}
            if(target&&flags.contains("NO_INPUT_CHANNEL"))return null;
            // Use the actual touchable region, not the rectangular surface frame.
            int start=details.indexOf("touchableRegion="),end=details.indexOf(", ownerPid=",start);
            if(start<0||end<0)return null;
            int[][] region=rectangles(details.substring(start+"touchableRegion=".length(),end));
            if(region==null)return null;
            if(transform!=null){
                region=transform.toLogical(region,target);
                if(region==null)return null;
            }
            if(target)return region.length==0?null:new NativeDispatcherWindows(region,blockers.toArray(new int[0][]));
            for(int[] rect:region)blockers.add(rect);
        }
        return null;
    }

    /** Axis-aligned display rotations/scales map a native Region to logical pixels. */
    private static final class DisplayTransform {
        private static final DisplayTransform IDENTITY=new DisplayTransform(new double[]{1,0,0,0,1,0,0,0,1});
        private final double[] m;
        private DisplayTransform(double[] m){this.m=m;}

        static DisplayTransform parse(String... rows){
            double[] values=new double[9];
            try{
                for(int r=0;r<3;r++){
                    String[] cols=rows[r].trim().split("\\s+");
                    if(cols.length!=3)return null;
                    for(int c=0;c<3;c++){
                        double v=Double.parseDouble(cols[c]);
                        if(!Double.isFinite(v))return null;
                        values[3*r+c]=v;
                    }
                }
            }catch(NumberFormatException error){return null;}
            if(values[6]!=0||values[7]!=0||values[8]!=1)return null;
            boolean diagonal=values[1]==0&&values[3]==0&&values[0]!=0&&values[4]!=0;
            boolean rotated=values[0]==0&&values[4]==0&&values[1]!=0&&values[3]!=0;
            if(!diagonal&&!rotated)return null;
            return new DisplayTransform(values);
        }

        int[][] toLogical(int[][] raw,boolean target){
            ArrayList<int[]> result=new ArrayList<>();
            for(int[] r:raw){
                double minX=Double.POSITIVE_INFINITY,minY=minX,maxX=Double.NEGATIVE_INFINITY,maxY=maxX;
                for(int x:new int[]{r[0],r[2]})for(int y:new int[]{r[1],r[3]}){
                    double lx=m[0]*x+m[1]*y+m[2],ly=m[3]*x+m[4]*y+m[5];
                    minX=Math.min(minX,lx);maxX=Math.max(maxX,lx);
                    minY=Math.min(minY,ly);maxY=Math.max(maxY,ly);
                }
                // AOSP rounds transformed rectangle edges to the nearest
                // pixel. The dump prints only four decimals, so conservatively
                // resolve an uncertain half-pixel inward for the editor and
                // outward for a blocker. Never enlarge an editor hit region.
                double px=0.000051*(1+Math.max(Math.abs((double)r[0]),Math.abs((double)r[2])));
                double py=0.000051*(1+Math.max(Math.abs((double)r[1]),Math.abs((double)r[3])));
                double ex=m[0]!=0?px:py,ey=m[3]!=0?px:py;
                double sign=target?1:-1;
                double[] rounded={Math.floor(minX+0.5+sign*ex),Math.floor(minY+0.5+sign*ey),
                        Math.floor(maxX+0.5-sign*ex),Math.floor(maxY+0.5-sign*ey)};
                int[] rect=new int[4];
                for(int j=0;j<4;j++){
                    if(!Double.isFinite(rounded[j])||rounded[j]<Integer.MIN_VALUE||rounded[j]>Integer.MAX_VALUE)return null;
                    rect[j]=(int)rounded[j];
                }
                if(rect[0]<rect[2]&&rect[1]<rect[3])result.add(rect);
            }
            return result.toArray(new int[0][]);
        }
    }

    // Capture diagnostic routing metadata from the synthetic instrumentation
    // fixture, not the reader's device identifiers or recent input event queues.
    // A missing header is reported explicitly and cannot become a clear route.
    static String routingEvidence(String dump){
        if(dump==null)return "Input dispatcher dump unavailable";
        int header=dump.indexOf("Input Dispatcher State:");
        if(header<0)return "Input dispatcher header missing; characters="+dump.length();
        String section=dump.substring(header);
        int cut=section.length();
        for(String marker:new String[]{"\n  RecentQueue:", "\n  PendingEvent:", "\n  InboundQueue:"}){
            int pos=section.indexOf(marker);if(pos>=0)cut=Math.min(cut,pos);
        }
        int limit=Math.min(cut,96000);
        return section.substring(0,limit)+(limit<cut?"\n[bounded routing evidence]":"");
    }

    private static int[][] rectangles(String text){
        if(text.equals("<empty>"))return new int[0][];
        ArrayList<int[]> result=new ArrayList<>();
        try{
            for(String part:text.split("\\|",-1)){
                Matcher rect=RECT.matcher(part);
                if(!rect.matches())return null;
                int[] r=new int[4];
                for(int i=0;i<4;i++)r[i]=Integer.parseInt(rect.group(i+1));
                if(r[2]<=r[0]||r[3]<=r[1])return null;
                result.add(r);
            }
        }catch(NumberFormatException error){return null;}
        return result.toArray(new int[0][]);
    }

    static boolean clearTarget(NativeDispatcherWindows snapshot,int left,int top,int right,int bottom){
        return snapshot!=null && snapshot.containsTarget(left,top,right,bottom)
                && NativeHitStability.obscuredBottom(left,top,right,bottom,snapshot.blockers)==0;
    }

    boolean containsTarget(int left,int top,int right,int bottom){
        if(left>=right||top>=bottom)return false;
        // A Region may be decomposed into adjacent rectangles (for example
        // narrow top bands around a cutout). Prove every slab of the target
        // is covered by the union, without accepting even a one-pixel gap.
        for(int y=top;y<bottom;){
            int next=bottom;
            for(int[] r:appRegion){
                if(r[1]>y&&r[1]<next)next=r[1];
                if(r[3]>y&&r[3]<next)next=r[3];
            }
            for(int x=left;x<right;){
                int covered=x;
                for(int[] r:appRegion)
                    if(r[1]<=y&&r[3]>=next&&r[0]<=x&&r[2]>covered)covered=r[2];
                if(covered==x)return false;
                x=covered;
            }
            y=next;
        }
        return true;
    }

    int[][] combine(int[][] accessibility){
        int[][] all=java.util.Arrays.copyOf(accessibility,accessibility.length+blockers.length);
        System.arraycopy(blockers,0,all,accessibility.length,blockers.length);
        return all;
    }
}
