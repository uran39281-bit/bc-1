package com.blackice.bc1;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** InputDispatcher, not the accessibility tree, owns the native pointer routing order. */
final class NativeDispatcherWindows {
    private static final Pattern WINDOW=Pattern.compile("^\\s*\\d+: name='([^']*)', id=-?\\d+, displayId=(\\d+), (.*)$");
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
        boolean dispatcher=false,windows=false;
        for(String line:dump.split("\\R")){
            String trimmed=line.trim();
            if(trimmed.equals("Input Dispatcher State:")){dispatcher=true;continue;}
            if(!dispatcher)continue;
            if(trimmed.equals("Windows:")){windows=true;continue;}
            if(!windows)continue;
            Matcher window=WINDOW.matcher(line);
            if(!window.matches()){
                // Do not silently discard a window with a changed dump format.
                if(trimmed.matches("\\d+: name=.*")&&trimmed.contains("displayId="+displayId+","))return null;
                continue;
            }
            if(!window.group(2).equals(Integer.toString(displayId)))continue;
            String name=window.group(1),details=window.group(3);
            Matcher config=CONFIG.matcher(details);
            if(!config.find())return null;
            String flags=config.group(1);
            boolean inert=flags.contains("NOT_VISIBLE")||flags.contains("NOT_TOUCHABLE")||flags.contains("SPY");
            boolean target=name.equals(editor)||name.endsWith(" "+editor)||name.endsWith(" "+editor+"}");
            if(inert){if(target)return null;continue;}
            // Use the actual touchable region, not the rectangular surface frame.
            int start=details.indexOf("touchableRegion="),end=details.indexOf(", ownerPid=",start);
            if(start<0||end<0)return null;
            int[][] region=rectangles(details.substring(start+"touchableRegion=".length(),end));
            if(region==null)return null;
            if(target)return region.length==0?null:new NativeDispatcherWindows(region,blockers.toArray(new int[0][]));
            for(int[] rect:region)blockers.add(rect);
        }
        return null;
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
