package com.blackice.bc1;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Rect;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Black Ice UI Guardian, initial diagnostic layer. Main-thread only.
 * Checks explicitly registered native UI subtrees after layout, not video frames.
 * No project text, filenames, media, screenshots or view references are kept in reports.
 * Heuristic warnings are review candidates, not an automatic release gate.
 */
final class UiGuardian {
    private static final int MAX_NODES=300,MAX_ISSUES=40,MAX_SCREENS=8;
    private static final Map<View,Boolean> pending=new WeakHashMap<>();
    private static final LinkedHashMap<String,String> reports=new LinkedHashMap<>();
    private UiGuardian(){}
    static boolean enabled(Context c){return (c.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0;}

    /** Safe opt-in correction for shared action constructors; custom controls may override it. */
    static void standardAction(TextView view){if(view.getGravity()!=Gravity.CENTER)view.setGravity(Gravity.CENTER);}
    static void schedule(View root,String screen){
        if(root==null||!enabled(root.getContext())||pending.containsKey(root))return;
        pending.put(root,Boolean.TRUE);
        root.postOnAnimation(()->afterLayout(root,screen,3));
    }
    private static void afterLayout(View root,String screen,int retries){
        if(!root.isAttachedToWindow()||!root.isShown()){pending.remove(root);return;}
        if(root.isLayoutRequested()&&retries>0){root.postOnAnimation(()->afterLayout(root,screen,retries-1));return;}
        pending.remove(root);
        if(root.isLayoutRequested()||root.getWidth()==0||root.getHeight()==0)return;
        Report report=scan(root);
        reports.put(screen,report.summary());
        while(reports.size()>MAX_SCREENS)reports.remove(reports.keySet().iterator().next());
    }
    static final class Report {
        int examined,nodes,issues;
        final ArrayList<String> details=new ArrayList<>();
        void issue(String kind,String path){issues++;if(details.size()<MAX_ISSUES)details.add(kind+" — "+path);}
        String summary(){
            StringBuilder b=new StringBuilder().append(nodes).append(" visible nodes; ").append(issues).append(" review warnings");
            for(String detail:details)b.append('\n').append(detail);
            if(examined>=MAX_NODES)b.append("\nScan limit reached; coverage is partial.");
            if(issues>details.size())b.append("\nAdditional warnings omitted.");
            return b.toString();
        }
    }
    static Report scan(View root){
        Report report=new Report();
        float density=root.getResources().getDisplayMetrics().density;
        visit(root,"root",Math.max(1,Math.round(density)),Math.round(48*density),report);
        return report;
    }
    private static void visit(View v,String path,int tolerance,int target,Report out){
        if(out.examined>=MAX_NODES)return;
        out.examined++;
        if(v.getVisibility()!=View.VISIBLE||v.getAlpha()==0||!v.isShown())return;
        Rect visible=new Rect();
        if(!v.getGlobalVisibleRect(visible))return;
        out.nodes++;
        String here=path+"/"+v.getClass().getSimpleName();
        if(v.isClickable()&&v.isEnabled()&&!(v instanceof ViewGroup)&&!(v instanceof EditText)
                &&UiGuardianRules.undersized(v.getWidth(),v.getHeight(),target,tolerance))
            out.issue("Small touch target (check intentional compact controls)",here);
        if(v instanceof TextView&&!(v instanceof EditText)){
            TextView t=(TextView)v;Layout layout=t.getLayout();
            if(layout!=null&&t.getEllipsize()==null&&layout.getLineCount()>0
                    &&UiGuardianRules.clippedText(layout.getLineBottom(layout.getLineCount()-1),
                    t.getHeight()-t.getCompoundPaddingTop()-t.getCompoundPaddingBottom(),tolerance))
                out.issue("Possible vertical text clipping",here);
        }
        if(!(v instanceof ViewGroup))return;
        ViewGroup g=(ViewGroup)v;
        // Explicitly exclude frame/overlay/scroll/list containers from sibling overlap rules.
        boolean ordered=g instanceof LinearLayout||g instanceof GridLayout;
        ArrayList<Rect> occupied=new ArrayList<>();
        ArrayList<Integer> indices=new ArrayList<>();
        for(int i=0;i<g.getChildCount()&&out.examined<MAX_NODES;i++){
            View child=g.getChildAt(i);
            if(ordered&&child.getVisibility()==View.VISIBLE&&child.getAlpha()>0){
                Rect bounds=new Rect();
                if(child.getGlobalVisibleRect(bounds)){
                    for(int k=0;k<occupied.size();k++){
                        Rect prior=occupied.get(k);
                        if(UiGuardianRules.overlap(prior.left,prior.top,prior.right,prior.bottom,
                                bounds.left,bounds.top,bounds.right,bounds.bottom,tolerance))
                            out.issue("Overlapping sibling bounds",here+"/"+indices.get(k)+","+i);
                        else if(g instanceof LinearLayout&&child.isClickable()&&g.getChildAt(indices.get(k)).isClickable()){
                            boolean horizontal=((LinearLayout)g).getOrientation()==LinearLayout.HORIZONTAL;
                            if(UiGuardianRules.tightGap(prior.left,prior.top,prior.right,prior.bottom,
                                    bounds.left,bounds.top,bounds.right,bounds.bottom,horizontal,4*tolerance))
                                out.issue("Tight action spacing (review intentional grouped controls)",here+"/"+indices.get(k)+","+i);
                        }
                    }
                    occupied.add(bounds);indices.add(i);
                }
            }
            visit(child,here+"/"+i,tolerance,target,out);
        }
    }
    static void show(Activity activity){
        if(!enabled(activity))return;
        StringBuilder b=new StringBuilder("Black Ice UI Guardian\nLayout diagnostics • review only\n");
        b.append("Window: ").append(activity.getResources().getConfiguration().screenWidthDp).append(" × ")
                .append(activity.getResources().getConfiguration().screenHeightDp).append(" dp; font scale ")
                .append(activity.getResources().getConfiguration().fontScale).append('\n');
        if(reports.isEmpty())b.append("\nNo completed registered scans yet. Open an editor panel or catalog.");
        for(Map.Entry<String,String> entry:reports.entrySet())
            b.append("\n\n").append(entry.getKey()).append("\n").append(entry.getValue());
        b.append("\n\nNo screenshots or project content are included. Intentional overlays and offscreen content are not inspected.");
        String report=b.toString();
        new TraceDialogBuilder(activity).setTitle("UI Guardian").setMessage(report)
            .setNegativeButton("Close",null)
            .setPositiveButton("Share report",(d,which)->{
                Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,report);
                activity.startActivity(Intent.createChooser(share,"Export UI Guardian report"));
            }).show();
    }
}
