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
 * Generic heuristic warnings are review candidates, not an automatic release gate.
 * The catalog's explicitly marked components also have deterministic layout contracts,
 * shared with native regression tests. No arbitrary hierarchy repair is performed.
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
    /** Strict checks for the redesigned catalog only; excludes generic compact-control warnings. */
    static Report scanCatalog(View root){
        Report report=new Report();
        catalogVisit(root,"root",Math.max(1,Math.round(root.getResources().getDisplayMetrics().density)),report);
        return report;
    }
    private static void catalogVisit(View v,String path,int tolerance,Report out){
        if(out.examined>=MAX_NODES)return;
        out.examined++;
        Rect visible=new Rect();
        if(v.getVisibility()!=View.VISIBLE||v.getAlpha()==0||!v.isShown()||!v.getGlobalVisibleRect(visible))return;
        out.nodes++;
        String here=path+"/"+v.getClass().getSimpleName();
        checkCatalogNode(v,here,tolerance,out);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount()&&out.examined<MAX_NODES;i++)
                catalogVisit(group.getChildAt(i),here+"/"+i,tolerance,out);
        }
    }
    private static void visit(View v,String path,int tolerance,int target,Report out){
        if(out.examined>=MAX_NODES)return;
        out.examined++;
        if(v.getVisibility()!=View.VISIBLE||v.getAlpha()==0||!v.isShown())return;
        Rect visible=new Rect();
        if(!v.getGlobalVisibleRect(visible))return;
        out.nodes++;
        String here=path+"/"+v.getClass().getSimpleName();
        checkCatalogNode(v,here,tolerance,out);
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

    private static void checkCatalogNode(View view,String path,int tolerance,Report out){
        Object tag=view.getTag();
        if("effect-catalog-surface".equals(tag))checkCatalogChrome(view,path,tolerance,out);
        if("effect-catalog-title".equals(tag)||"effect-category-name".equals(tag)){
            if(view instanceof TextView){
                TextView title=(TextView)view;
                if(title.getCurrentTextColor()!=BlackIceTheme.ACCENT)out.issue("Catalog title/category color differs from BLACK ICE green",path);
                checkCompleteText(title,path,tolerance,out);
            }
        }
        if("effect-name".equals(tag)&&view instanceof TextView){
            TextView name=(TextView)view;
            checkCompleteText(name,path,tolerance,out);
            if((name.getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK)!=Gravity.CENTER_HORIZONTAL)
                out.issue("Effect name is not horizontally centered",path);
        }
        if(view instanceof EffectCardGrid)checkEffectGrid((EffectCardGrid)view,path,tolerance,out);
    }
    private static void checkCompleteText(TextView text,String path,int tolerance,Report out){
        Layout layout=text.getLayout();
        if(layout==null||layout.getLineCount()==0)return;
        int last=layout.getLineCount()-1;
        int availableWidth=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight();
        int availableHeight=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom();
        if(UiGuardianRules.clippedText(layout.getLineBottom(last),availableHeight,tolerance))
            out.issue("Catalog text clipped vertically",path);
        boolean clipped=layout.getLineEnd(last)<text.length();
        for(int line=0;line<=last;line++)
            clipped|=layout.getEllipsisCount(line)>0||UiGuardianRules.clippedTextWidth(layout.getLineMax(line),availableWidth,tolerance);
        if(clipped)out.issue("Catalog text clipped horizontally or truncated",path);
    }
    private static void checkCatalogChrome(View surface,String path,int tolerance,Report out){
        View header=surface.findViewWithTag("effect-catalog-header");
        View search=findDescribed(surface,"Search effects...");
        View viewport=findDescribed(surface,"Effect preview list");
        if(header==null||search==null||viewport==null){out.issue("Catalog header, search or viewport is missing",path);return;}
        Rect bounds=screenBounds(surface),head=screenBounds(header),field=screenBounds(search),list=screenBounds(viewport);
        View action=findDescribed(header,"Search effects");
        Rect visible=new Rect();
        if(action==null||!action.isEnabled()||!action.hasOnClickListeners()||!action.getGlobalVisibleRect(visible)
                ||outside(screenBounds(action),visible,tolerance)||outside(screenBounds(action),head,tolerance))
            out.issue("Catalog search button is inaccessible",path);
        if(findDescribed(header,"Back from Effect Catalog")!=null||findDescribed(header,"Close Effect Catalog")!=null)
            out.issue("Retired catalog actions consume header space",path);
        if(outside(head,bounds,tolerance)||outside(list,bounds,tolerance))
            out.issue("Catalog chrome escapes its panel boundary",path);
        if(head.bottom>list.top+tolerance)out.issue("Catalog header/results overlap",path);
        if(search.getVisibility()==View.VISIBLE){
            if(outside(field,bounds,tolerance)||head.bottom>field.top+tolerance||field.bottom>list.top+tolerance)
                out.issue("Catalog search outside panel or overlapping results",path);
            if(Math.abs(field.left-list.left)>tolerance||Math.abs(field.right-list.right)>tolerance)
                out.issue("Catalog search and results are misaligned",path);
        }else if(search.getVisibility()!=View.GONE||action!=null&&action.isSelected())
            out.issue("Search toggle is out of sync",path);
    }
    private static void checkEffectGrid(EffectCardGrid grid,String path,int tolerance,Report out){
        View surface=grid;
        while(surface!=null&&!"effect-catalog-surface".equals(surface.getTag()))
            surface=surface.getParent() instanceof View?(View)surface.getParent():null;
        if(surface!=null){
            View search=findDescribed(surface,"Search effects...");
            if(search==null||search.getVisibility()==View.GONE)search=findDescribed(surface,"Effect preview list");
            if(search!=null){
                Rect field=screenBounds(search),bounds=screenBounds(grid);
                if(Math.abs(field.left-bounds.left)>tolerance||Math.abs(field.right-bounds.right)>tolerance)
                    out.issue("Effect grid is not aligned with search",path);
            }
        }
        View reference=null;
        ArrayList<Rect> occupied=new ArrayList<>();
        Integer horizontalGap=null,verticalGap=null;
        for(int i=0;i<grid.getChildCount()&&i<MAX_NODES;i++){
            View card=grid.getChildAt(i);Rect visible=new Rect();
            if(!"effect-card".equals(card.getTag()))continue;
            if(card.getVisibility()!=View.VISIBLE||!card.getGlobalVisibleRect(visible))continue;
            String cardPath=path+"/"+i;
            if(reference==null)reference=card;
            else if(UiGuardianRules.unequalSize(card.getWidth(),card.getHeight(),reference.getWidth(),reference.getHeight(),tolerance))
                out.issue("Uneven effect card dimensions",cardPath);
            if(UiGuardianRules.outside(card.getLeft(),card.getTop(),card.getRight(),card.getBottom(),0,0,grid.getWidth(),grid.getHeight(),tolerance))
                out.issue("Effect card escapes grid boundary",cardPath);
            Rect cardBounds=screenBounds(card);
            int nearestAbove=Integer.MIN_VALUE;
            for(Rect prior:occupied){
                if(UiGuardianRules.overlap(prior.left,prior.top,prior.right,prior.bottom,
                        cardBounds.left,cardBounds.top,cardBounds.right,cardBounds.bottom,tolerance))
                    out.issue("Overlapping effect cards",cardPath);
                if(Math.abs(prior.top-cardBounds.top)<=tolerance){
                    int gap=Math.max(prior.left,cardBounds.left)-Math.min(prior.right,cardBounds.right);
                    if(gap>=0){
                        if(horizontalGap!=null&&Math.abs(gap-horizontalGap)>tolerance)out.issue("Inconsistent horizontal card spacing",cardPath);
                        horizontalGap=gap;
                    }
                }
                if(Math.abs(prior.left-cardBounds.left)<=tolerance&&prior.bottom<=cardBounds.top)
                    nearestAbove=Math.max(nearestAbove,prior.bottom);
            }
            if(nearestAbove!=Integer.MIN_VALUE){
                int gap=cardBounds.top-nearestAbove;
                if(verticalGap!=null&&Math.abs(gap-verticalGap)>tolerance)out.issue("Inconsistent vertical card spacing",cardPath);
                verticalGap=gap;
            }
            occupied.add(cardBounds);
            View preview=findPreview(card),name=card.findViewWithTag("effect-name");
            if(preview==null||name==null){out.issue("Effect preview or name missing from card",cardPath);continue;}
            Rect picture=screenBounds(preview),label=screenBounds(name);
            if(UiGuardianRules.distortedAspect(preview.getWidth(),preview.getHeight(),16,9,tolerance))
                out.issue("Effect preview aspect ratio distorted",cardPath);
            if(picture.bottom>label.top+tolerance)out.issue("Effect preview is not above its name",cardPath);
            if(outside(picture,cardBounds,tolerance)||outside(label,cardBounds,tolerance))
                out.issue("Effect preview/name escapes card boundary",cardPath);
            View mode=card.findViewWithTag("effect-preview-mode");
            Rect caption=new Rect(label);
            if(mode!=null){
                Rect button=screenBounds(mode);
                if(Rect.intersects(button,picture)||Rect.intersects(button,label)||outside(button,cardBounds,tolerance)
                        ||button.top<picture.bottom-tolerance||!mode.isClickable())
                    out.issue("Effect mode control obstructs the tap target",cardPath);
                caption.union(button);
            }
            if(Math.abs(picture.exactCenterX()-cardBounds.exactCenterX())>tolerance
                    ||Math.abs(caption.exactCenterX()-cardBounds.exactCenterX())>tolerance)
                out.issue("Effect preview/name is not centered in card",cardPath);
            if(!card.isClickable()||!card.hasOnClickListeners())out.issue("Effect card has no apply action",cardPath);
        }
    }
    private static boolean outside(Rect inner,Rect outer,int tolerance){
        return UiGuardianRules.outside(inner.left,inner.top,inner.right,inner.bottom,
            outer.left,outer.top,outer.right,outer.bottom,tolerance);
    }
    private static Rect screenBounds(View view){
        int[] location=new int[2];view.getLocationOnScreen(location);
        return new Rect(location[0],location[1],location[0]+view.getWidth(),location[1]+view.getHeight());
    }
    private static View findDescribed(View root,String description){
        if(description.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){
            View found=findDescribed(group.getChildAt(i),description);if(found!=null)return found;
        }}
        return null;
    }
    private static View findPreview(View root){
        if(root instanceof EffectPreviewPlayer.Preview)return root;
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){
            View found=findPreview(group.getChildAt(i));if(found!=null)return found;
        }}
        return null;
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
