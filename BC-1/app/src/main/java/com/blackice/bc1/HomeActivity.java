package com.blackice.bc1;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Native, window-responsive project browser. The editor remains the sole editing workspace. */
public final class HomeActivity extends Activity {
    private static final int BG=0xff050f1b, PANEL=0xff0b1b2c, BORDER=0xff203e5b,
            CYAN=0xff19baff, TEXT=0xffedf7ff, MUTED=0xff91afd2, IMPORT=701;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private static boolean startupRecoveryChecked;
    static void deferRecovery(){startupRecoveryChecked=true;}
    private ProjectStore store, templates;
    private ThumbnailCache thumbnails;
    private java.util.List<ProjectStore.Summary> entries=new ArrayList<>();
    private String query="", destination="Projects", failure;
    private boolean byName, loading=true, busy, searchVisible, wide, listMode, resumed;
    private int generation, scrollY, anchorOffset;
    private String anchorId;
    private final Map<String,Integer> scrolls=new HashMap<>();
    private final Map<String,String> anchors=new HashMap<>();
    private final Map<String,Integer> offsets=new HashMap<>();
    private ListView feed;
    private ProjectRows rows;
    private LinearLayout content, list;
    private TextView state,projectCount,resumeProject;
    private EditText search;
    private ProgressBar progress;
    private int renderedWidth;

    @Override public void onCreate(Bundle saved) {
        // The launcher uses the branded starting window; the real activity uses the normal app theme.
        setTheme(R.style.BlackIceTheme);
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        store=new ProjectStore(this); templates=ProjectStore.templates(this); thumbnails=new ThumbnailCache(this);
        if(saved!=null){query=saved.getString("query","");destination="Settings".equals(saved.getString("destination"))?"Settings":"Projects";
            listMode=saved.getBoolean("listMode");byName=saved.getBoolean("byName");searchVisible=saved.getBoolean("searchVisible");
            scrollY=saved.getInt("scroll");anchorId=saved.getString("anchor");anchorOffset=saved.getInt("offset");}
        build();if(saved!=null&&saved.getBundle("new-project-form")!=null)NewProjectDialog.show(this,project->work("Creating project…",()->{store.save(project);return project;},true),saved.getBundle("new-project-form"));
    }
    @Override protected void onResume(){super.onResume();resumed=true;getWindow().getDecorView().post(()->{if(resumed&&!isDestroyed()&&!isFinishing()){ReleaseNotes.maybeShow(this);refresh();}});}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onDestroy(){ReleaseNotes.dismiss(this);NewProjectDialog.dismiss(this);io.shutdown();thumbnails.close();super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){NewProjectDialog.save(this,out);captureScroll();out.putString("query",query);out.putString("destination",destination);
        out.putBoolean("listMode",listMode);out.putBoolean("byName",byName);out.putBoolean("searchVisible",searchVisible);out.putInt("scroll",scrollY);
        out.putString("anchor",anchorId);out.putInt("offset",anchorOffset);super.onSaveInstanceState(out);}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);captureScroll();build();NewProjectDialog.reflow(this);ReleaseNotes.reflow(this);}
    private void captureScroll(){
        if(loading||feed==null||feed.getChildCount()==0)return;
        View first=feed.getChildAt(0);anchorId=null;scrollY=0;
        if(feed.getFirstVisiblePosition()==0)scrollY=Math.max(0,-first.getTop());
        else if(first.getTag() instanceof String){
            anchorId=(String)first.getTag();anchorOffset=first.getTop();
        }
    }
    private boolean useWide(int width,int height){
        String mode=getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).getString("mode","AUTO");
        if("PHONE".equals(mode))return false;
        return width>=680 && ("WIDE".equals(mode)||width>height||width>=900);
    }
    private void build(){
        search=null;
        int width=getResources().getConfiguration().screenWidthDp,height=getResources().getConfiguration().screenHeightDp;
        wide=useWide(width,height);renderedWidth=width;list=null;feed=null;rows=null;
        LinearLayout root=row();root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff071b31,BG,0xff040c15}));
        root.setFitsSystemWindows(true);
        if(wide){LinearLayout rail=column();rail.setPadding(dp(12),dp(20),dp(12),dp(12));rail.setBackgroundColor(0xaa071321);
            rail.addView(branding(true),new LinearLayout.LayoutParams(-1,dp(130)));
            rail.addView(nav("Projects",true),new LinearLayout.LayoutParams(-1,dp(56)));
            rail.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));rail.addView(nav("Settings",true),new LinearLayout.LayoutParams(-1,dp(56)));
            root.addView(rail,new LinearLayout.LayoutParams(dp(width<900?164:200),-1));}
        LinearLayout page=column();root.addView(page,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(16),dp(8),dp(12),dp(8));
        header.addView(wide?text(destination,28,TEXT,true):branding(false),new LinearLayout.LayoutParams(0,dp(64),1));
        if(wide&&destination.equals("Projects")){header.addView(searchField(),new LinearLayout.LayoutParams(dp(Math.min(280,width/3)),dp(48)));}
        header.addView(icon("Help","Help",v->help()),new LinearLayout.LayoutParams(dp(48),dp(48)));
        if(!wide&&destination.equals("Projects"))header.addView(icon("Search","Search projects",v->{searchVisible=!searchVisible;captureScroll();build();if(searchVisible)search.requestFocus();}),new LinearLayout.LayoutParams(dp(48),dp(48)));
        page.addView(header);
        if(!wide&&searchVisible&&destination.equals("Projects")){View field=searchField();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(48));lp.setMargins(dp(16),0,dp(16),dp(8));page.addView(field,lp);}
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(busy?View.VISIBLE:View.GONE);page.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        content=column();content.setPadding(dp(16),dp(8),dp(16),dp(12));
        if(destination.equals("Settings")){
            ScrollView settings=new ScrollView(this);settings.setFillViewport(true);
            settings.addView(content);page.addView(settings,new LinearLayout.LayoutParams(-1,0,1));
            buildSettings();
        }else{
            feed=new ListView(this);feed.setTag("project-list");feed.setItemsCanFocus(true);
            feed.setDivider(null);feed.setDividerHeight(0);feed.setSelector(android.R.color.transparent);
            feed.addHeaderView(content,null,true);
            page.addView(feed,new LinearLayout.LayoutParams(-1,0,1));
            content.addView(hero(),new LinearLayout.LayoutParams(-1,-2));
            LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.setMinimumHeight(dp(48));LinearLayout.LayoutParams hLp=new LinearLayout.LayoutParams(-1,-2);hLp.topMargin=dp(8);content.addView(heading,hLp);
            heading.addView(text("Your projects",wide?25:22,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
            projectCount=text(entries.size()+" projects",13,MUTED,false);heading.addView(projectCount,new LinearLayout.LayoutParams(-2,dp(48)));
            TextView sort=action(byName?"Project name  ▾":"Last edited  ▾",v->{PopupMenu menu=new PopupMenu(this,v);menu.getMenu().add("Last edited");menu.getMenu().add("Project name");menu.setOnMenuItemClickListener(item->{byName=item.getTitle().equals("Project name");scrollY=0;anchorId=null;build();return true;});menu.show();});sort.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);LinearLayout options=row();options.setGravity(Gravity.CENTER_VERTICAL);sort.setMinHeight(dp(48));options.addView(sort,new LinearLayout.LayoutParams(0,-2,1));
            TextView templateButton=action("Templates",v->browseTemplates());
            templateButton.setMinHeight(dp(48));LinearLayout.LayoutParams templateLp=new LinearLayout.LayoutParams(-2,-2);
            templateLp.leftMargin=dp(8);
            options.addView(templateButton,templateLp);
            if(wide)for(boolean asList:new boolean[]{false,true}){View toggle=icon(asList?"List":"Grid",asList?"List view":"Grid view",v->{captureScroll();listMode=asList;build();});toggle.setSelected(listMode==asList);toggle.setBackground(BlackIceTheme.controlSurface(getResources().getDisplayMetrics().density,getResources().getConfiguration().fontScale,listMode==asList));options.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(48)));}content.addView(options);
            list=column();content.addView(list);rows=new ProjectRows();feed.setAdapter(rows);renderList();
        }
        if(!wide){LinearLayout bottom=row();bottom.setPadding(dp(8),dp(4),dp(8),dp(4));bottom.setBackgroundColor(0xff071522);
            for(String item:new String[]{"Projects","Settings"})bottom.addView(nav(item,false),new LinearLayout.LayoutParams(0,dp(Math.max(64,36+24*getResources().getConfiguration().fontScale)),1));page.addView(bottom);}
        TextView version=text("v"+getVersionName(),10,MUTED,false);version.setGravity(Gravity.END);version.setPadding(0,0,dp(12),0);page.addView(version,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{int now=Math.round((r-l)/getResources().getDisplayMetrics().density);if(now>0&&Math.abs(now-renderedWidth)>4){renderedWidth=now;main.post(()->{if(!isDestroyed()){captureScroll();build();}});}});
    }
    private View searchField(){LinearLayout box=row();box.setGravity(Gravity.CENTER_VERTICAL);box.setBackground(panelSurface());search=new EditText(this);search.setSingleLine();search.setTextColor(TEXT);search.setTextSize(14);search.setHintTextColor(MUTED);search.setHint("Search projects");search.setContentDescription("Search projects by name");search.setBackgroundColor(Color.TRANSPARENT);search.setText(query);box.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));box.addView(icon("Close","Clear search",v->search.setText("")),new LinearLayout.LayoutParams(dp(48),dp(48)));search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();scrollY=0;anchorId=null;renderList();}public void afterTextChanged(Editable e){}});return box;}
    private View hero(){LinearLayout hero=column();hero.setPadding(dp(wide?22:12),dp(12),dp(wide?22:12),dp(12));hero.setBackground(new HomeHeroDrawable());
        TextView lab=text("DEMO / MOTION LAB",12,0xffb1f36a,true);lab.setPadding(0,dp(4),0,dp(4));hero.addView(lab);
        hero.addView(text("Make a moving story",wide?28:24,TEXT,true));
        TextView intro=text("Edit the title, map, route, colors and timing inside BLACK ICE.",14,MUTED,false);intro.setPadding(0,dp(6),0,dp(14));hero.addView(intro);
        TextView example=BlackIceDialog.action(this,"Open motion demo",true,()->openMotionProject(false));
        example.setContentDescription("Open a new editable motion demo");
        hero.addView(example,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout choices=row();boolean small=getResources().getConfiguration().screenWidthDp<600||getResources().getConfiguration().fontScale>1.15f;choices.setOrientation(small?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        TextView blank=BlackIceDialog.action(this,"Start blank motion project",false,()->openMotionProject(true));
        TextView guide=BlackIceDialog.action(this,"Quick tutorial",false,this::motionTutorial);
        LinearLayout.LayoutParams blankLp=new LinearLayout.LayoutParams(small?-1:0,-2,small?0:1);blankLp.topMargin=dp(10);choices.addView(blank,blankLp);
        LinearLayout.LayoutParams guideLp=new LinearLayout.LayoutParams(small?-1:0,-2,small?0:1);guideLp.topMargin=dp(10);if(!small)guideLp.leftMargin=dp(10);choices.addView(guide,guideLp);hero.addView(choices);
        TextView fresh=text("Each demo opens as a fresh project. Your edits stay in Your projects.",12,MUTED,false);fresh.setPadding(0,dp(10),0,dp(12));hero.addView(fresh);
        View divider=new View(this);divider.setBackgroundColor(BORDER);LinearLayout.LayoutParams dividerLp=new LinearLayout.LayoutParams(-1,dp(1));dividerLp.bottomMargin=dp(14);hero.addView(divider,dividerLp);
        resumeProject=action("Resume",null);
        resumeProject.setSingleLine(true);resumeProject.setEllipsize(TextUtils.TruncateAt.END);
        resumeProject.setVisibility(View.GONE);
        LinearLayout.LayoutParams resumeLp=new LinearLayout.LayoutParams(-1,dp(52));resumeLp.bottomMargin=dp(10);
        hero.addView(resumeProject,resumeLp);
        LinearLayout buttons=row();boolean stack=getResources().getConfiguration().screenWidthDp<408||getResources().getConfiguration().fontScale>1.05f;buttons.setOrientation(stack?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        for(boolean importing:new boolean[]{false,true}){TextView b=action(importing?"Import project":"New project",v->{if(!busy){if(importing)pickImport();else newProject();}});b.setCompoundDrawables(newIcon(importing?"ImportProject":"Add",BlackIceTheme.ICE),null,null,null);b.setCompoundDrawablePadding(dp(8));b.setPadding(dp(6),dp(6),dp(6),dp(6));b.setMinHeight(dp(52));BlackIceTheme.styleControl(b,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(stack?-1:wide?dp(188):0,-2,!stack&&!wide?1:0);if(importing){if(stack)lp.topMargin=dp(12);else lp.leftMargin=dp(16);}buttons.addView(b,lp);}hero.addView(buttons);return hero;
    }
    private Drawable newIcon(String name,int color){Drawable d=new V1Icon(name,color);d.setBounds(0,0,dp(24),dp(24));return d;}
    private void emptyProjects(){LinearLayout box=column();box.setGravity(Gravity.CENTER);box.setPadding(dp(24),dp(wide?52:32),dp(24),dp(wide?40:32));box.setBackground(panelSurface());ImageView symbol=new ImageView(this);symbol.setImageDrawable(new V1Icon("Media",MUTED));box.addView(symbol,new LinearLayout.LayoutParams(dp(96),dp(96)));TextView title=text("No projects yet",22,TEXT,true);title.setPadding(0,dp(16),0,dp(8));box.addView(title);TextView sub=text("Your saved projects will appear here.",16,MUTED,false);sub.setGravity(Gravity.CENTER);box.addView(sub);TextView first=action("+  Create your first project",v->newProject());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(56));lp.topMargin=dp(24);box.addView(first,lp);list.addView(box,new LinearLayout.LayoutParams(-1,-2));}
    private final class HomeHeroDrawable extends Drawable {final Paint p=new Paint(3);public void draw(Canvas c){Rect b=getBounds();p.setShader(new LinearGradient(0,0,b.width(),b.height(),new int[]{0xff062039,0xff073566,0xff071323},null,Shader.TileMode.CLAMP));c.drawRoundRect(new RectF(b),dp(16),dp(16),p);p.setShader(null);if(wide){c.save();c.clipRect(b.width()*.60f,b.top,b.right,b.bottom);float x=b.width()*.77f,y=b.centerY(),r=b.height()*.6f;for(int i=0;i<4;i++){Path t=new Path();float size=r+i*dp(30);t.moveTo(x-size*.45f,y-size*.65f);t.lineTo(x+size*.7f,y);t.lineTo(x-size*.45f,y+size*.65f);t.close();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(i==0?dp(10):dp(1));p.setColor(i==0?0x8030d7fa:0x3030bfff);c.drawPath(t,p);}c.restore();}p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(BORDER);c.drawRoundRect(new RectF(b),dp(16),dp(16),p);p.setStyle(Paint.Style.FILL);}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.OPAQUE;}}
    private void navigate(String next){captureScroll();scrolls.put(destination,scrollY);anchors.put(destination,anchorId);offsets.put(destination,anchorOffset);
        destination=next;scrollY=scrolls.getOrDefault(next,0);anchorId=anchors.get(next);anchorOffset=offsets.getOrDefault(next,0);build();}
    private View branding(boolean stacked){LinearLayout box=stacked?column():row();box.setGravity(Gravity.CENTER_VERTICAL|(stacked?Gravity.CENTER_HORIZONTAL:Gravity.START));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_black_ice);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setContentDescription("BLACK ICE BI logo");box.addView(logo,new LinearLayout.LayoutParams(dp(stacked?64:44),dp(stacked?64:52)));
        LinearLayout words=column();words.setGravity(Gravity.CENTER_VERTICAL);TextView name=text("BLACK ICE",stacked?22:24,TEXT,true);name.setSingleLine(true);words.addView(name);TextView sub=text("M O T I O N  D E M O",stacked?8:9,0xffb1f36a,false);sub.setSingleLine(true);words.addView(sub);box.addView(words,new LinearLayout.LayoutParams(-2,-2));return box;}
    private View nav(String name,boolean sidebar){TextView t=action(name,v->navigate(name));boolean selected=name.equals(destination);BlackIceTheme.styleControl(t,selected);t.setTextSize(16);t.setGravity(Gravity.CENTER);
        Drawable glyph=new V1Icon(name.equals("Projects")?"Folder":name,BlackIceTheme.ICE);glyph.setBounds(0,0,dp(26),dp(26));if(sidebar)t.setCompoundDrawables(glyph,null,null,null);else t.setCompoundDrawables(null,glyph,null,null);t.setCompoundDrawablePadding(dp(5));t.setSelected(selected);return t;}
    private void refresh(){if(busy)return;captureScroll();final int token=++generation;loading=true;failure=null;renderList();io.execute(()->{
        try{java.util.List<ProjectStore.Summary> loaded=store.summaries();String recoveryId=null;if(!startupRecoveryChecked){RecoveryStore checkpoints=new RecoveryStore(this);for(ProjectStore.Summary e:loaded)try{RecoveryStore.Candidate c=checkpoints.read(e.id);if(c!=null&&(e.error!=null||!c.fingerprint.equals(DocumentIdentity.fingerprint(store.load(e.id))))){recoveryId=e.id;break;}}catch(Exception ignored){}}String candidate=recoveryId;
            main.post(()->{if(isDestroyed()||token!=generation)return;entries=loaded;loading=false;renderList();if(!startupRecoveryChecked){if(candidate!=null&&!ProjectSession.ACTIVE.containsKey(candidate))ReleaseNotes.whenClosed(this,()->{if(!isDestroyed()&&!isFinishing()&&!startupRecoveryChecked){startupRecoveryChecked=true;launch(candidate,false);}});else startupRecoveryChecked=true;}});}
        catch(Exception e){main.post(()->{if(isDestroyed()||token!=generation)return;loading=false;failure=e.getMessage();renderList();});}});}
    private void renderList(){if(list==null||rows==null||destination.equals("Settings"))return;list.removeAllViews();
        resumeProject.setVisibility(View.GONE);
        if(!loading&&failure==null&&query.isEmpty()){
            String recent=getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).getString("last-project",null);
            for(ProjectStore.Summary e:entries)if(e.error==null&&e.id.equals(recent)){
                String title="Resume  ·  "+e.name;
                resumeProject.setText(title);resumeProject.setContentDescription(title);
                resumeProject.setOnClickListener(v->open(e));resumeProject.setVisibility(View.VISIBLE);break;
            }
        }
        if(projectCount!=null)projectCount.setText(entries.size()+" projects");
        if(loading||failure!=null){
            rows.replace(Collections.emptyList());
            if(loading)message("Loading projects…",null,null);
            else message("Could not load projects. "+failure,"Try again",v->refresh());
            return;
        }
        String needle=query.toLowerCase(Locale.ROOT);
        java.util.List<ProjectStore.Summary> matches=new ArrayList<>();
        for(ProjectStore.Summary e:entries)if(e.searchName.contains(needle))matches.add(e);
        if(byName)matches.sort((a,b)->a.name.compareToIgnoreCase(b.name));
        rows.replace(matches);
        if(matches.isEmpty()){
            if(!query.isEmpty())message("No projects match “"+query+"”.","Clear search",v->{
                query="";if(search!=null)search.setText("");else renderList();
            });
            else emptyProjects();
        }
        int target=0,offset=-scrollY;
        if(anchorId!=null)for(int i=0;i<matches.size();i++)if(anchorId.equals(matches.get(i).id)){
            target=1+i/rows.columns;offset=anchorOffset;break;
        }
        feed.setSelectionFromTop(target,offset);
    }

    /** ListView requests only visible rows. A recycled card never accepts a stale thumbnail callback. */
    private final class ProjectRows extends BaseAdapter {
        final boolean grid=wide&&!listMode;
        final int width=getResources().getConfiguration().screenWidthDp;
        final int available=width-(wide?(width<900?164:200):0)-32;
        final int columns=grid?Math.max(1,Math.min(3,(available+12)/252)):1;
        java.util.List<ProjectStore.Summary> data=Collections.emptyList();
        void replace(java.util.List<ProjectStore.Summary> items){data=items;notifyDataSetChanged();}
        public int getCount(){return (data.size()+columns-1)/columns;}
        public ProjectStore.Summary getItem(int position){return data.get(position*columns);}
        public long getItemId(int position){return position;}
        public View getView(int position,View recycled,ViewGroup parent){
            LinearLayout group=(LinearLayout)recycled;
            if(group==null){
                group=row();group.setPadding(dp(16),0,dp(16),dp(12));
                for(int i=0;i<columns;i++){
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                    if(i>0)lp.leftMargin=dp(12);
                    group.addView(new ProjectCard(grid,available/columns),lp);
                }
            }
            group.setTag(getItem(position).id);
            for(int i=0;i<columns;i++){
                int item=position*columns+i;
                ((ProjectCard)group.getChildAt(i)).bind(item<data.size()?data.get(item):null);
            }
            return group;
        }
    }
    private void message(String value,String button,View.OnClickListener listener){LinearLayout box=column();box.setPadding(dp(16),dp(32),dp(16),dp(32));TextView label=text(value,17,MUTED,false);label.setGravity(Gravity.CENTER);box.addView(label);if(button!=null)box.addView(action(button,listener),new LinearLayout.LayoutParams(-1,dp(56)));list.addView(box);}
    private final class ProjectCard extends LinearLayout {
        final ImageView image;
        final TextView badge,name,metadata,date;
        final View more;
        ProjectStore.Summary bound;
        ProjectCard(boolean grid,int width){
            super(HomeActivity.this);
            setOrientation(grid?VERTICAL:HORIZONTAL);setPadding(dp(8),dp(8),dp(8),dp(8));
            setGravity(Gravity.CENTER_VERTICAL);setBackground(panelSurface());
            clickable(this,"",v->{if(bound!=null)open(bound);});
            FrameLayout thumb=new FrameLayout(HomeActivity.this);
            thumb.setBackground(round(0xff071321,12));thumb.setClipToOutline(true);
            image=new ImageView(HomeActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(image,new FrameLayout.LayoutParams(-1,-1));
            badge=text("",12,TEXT,true);badge.setPadding(dp(5),dp(2),dp(5),dp(2));badge.setBackground(round(0xdd020810,6));
            FrameLayout.LayoutParams corner=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
            corner.setMargins(0,0,dp(5),dp(5));thumb.addView(badge,corner);
            addView(thumb,new LinearLayout.LayoutParams(grid?-1:dp(126),dp(grid?Math.min(160,(width-16)*9/16):88)));
            LinearLayout details=column();details.setPadding(dp(grid?4:12),dp(grid?8:0),0,0);
            addView(details,new LinearLayout.LayoutParams(grid?-1:0,-2,grid?0:1));
            LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);
            name=text("",18,TEXT,true);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
            title.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            more=icon("More","",v->{if(bound!=null)projectActions(bound,v);});
            title.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));details.addView(title);
            metadata=text("",12,MUTED,false);details.addView(metadata);
            date=text("",12,MUTED,false);details.addView(date);
        }
        void bind(ProjectStore.Summary entry){
            if(entry==bound&&entry!=null)return;
            bound=entry;setVisibility(entry==null?INVISIBLE:VISIBLE);
            setTag(entry==null?null:"project:"+entry.id);
            image.setImageDrawable(new V1Icon("Media",BORDER));
            if(entry==null){name.setText("");setContentDescription(null);more.setContentDescription(null);return;}
            setContentDescription("Open "+entry.name);name.setText(entry.name);
            more.setContentDescription("Actions for "+entry.name);
            badge.setText(entry.error==null?clock(entry.duration):"!");
            metadata.setTextColor(entry.error==null?MUTED:0xffffbd8a);
            metadata.setText(entry.error==null?entry.ratio+"  •  "+entry.fps+" fps":entry.error);
            date.setVisibility(entry.error==null?VISIBLE:GONE);
            if(entry.error==null)date.setText("Edited "+android.text.format.DateUtils.getRelativeTimeSpanString(entry.edited,System.currentTimeMillis(),60000));
            EditProject.Clip source=entry.thumbnail();
            if(source!=null){
                Bitmap cached=thumbnails.get(source,()->{
                    if(bound!=entry||HomeActivity.this.isDestroyed())return;
                    Bitmap ready=thumbnails.peek(source);if(ready!=null)image.setImageBitmap(ready);
                });
                if(cached!=null)image.setImageBitmap(cached);
            }
        }
    }
    private void projectActions(ProjectStore.Summary e,View anchor){PopupMenu menu=new PopupMenu(this,anchor);for(String a:new String[]{"Open","Rename","Duplicate","Duplicate as Shorts (9:16)","Save as template","Delete"}){android.view.MenuItem item=menu.getMenu().add(a);if(e.error!=null&&!a.equals("Delete")&&!a.equals("Open"))item.setEnabled(false);}
        menu.setOnMenuItemClickListener(item->{if(busy)return true;switch(item.getTitle().toString()){
            case "Open":open(e);break;case "Rename":rename(e);break;case "Duplicate":work("Duplicating project…",()->{store.duplicate(e.id);return null;},false);break;
            case "Save as template":
                ProjectCopyDialog.name(this,true,e.name,name->work("Saving template…",()->{
                    templates.save(ProjectCopies.fresh(store.load(e.id),name));
                    return null;
                },false),null);
                break;
            case "Duplicate as Shorts (9:16)":
                ProjectCopyDialog.framing(this,e.canFrame,mode->work("Creating Shorts copy…",()->{
                    EditProject copy=ProjectCopies.shorts(store.load(e.id),mode,
                            (uri,image)->MediaImporter.measure(this,uri,image));
                    store.save(copy);
                    return copy;
                },true));
                break;
            case "Delete":new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Delete “"+e.name+"”?").setMessage("This deletes the saved project and its recovery records. Your original videos, photos and audio are kept.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->work("Deleting project…",()->{store.delete(e.id);if(e.id.equals(getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).getString("last-project",null)))getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).edit().remove("last-project").apply();return null;},false)).show();break;}return true;});menu.show();}
    private void browseTemplates(){
        if(busy)return;
        work("Loading templates…",()->{
            java.util.List<ProjectStore.BrowserEntry> saved=templates.browser();
            main.post(()->{
                if(isDestroyed()||isFinishing())return;
                AlertDialog.Builder dialog=new TraceDialogBuilder(this).setTitle("Templates")
                        .setNegativeButton("Close",null);
                if(saved.isEmpty())dialog.setMessage("Choose Save as template in a project’s menu or in Project Settings. Each time you use a template you get a fresh project.");
                else {
                    String[] labels=new String[saved.size()];
                    for(int i=0;i<saved.size();i++){
                        ProjectStore.BrowserEntry entry=saved.get(i);
                        labels[i]=entry.project==null?"Unavailable template":entry.name+"  ·  "+entry.project.ratioName()
                                +"  ·  "+clock(entry.project.durationMs());
                    }
                    dialog.setItems(labels,(d,index)->useTemplate(saved.get(index)));
                }
                dialog.show();
            });
            return null;
        },false);
    }

    private void useTemplate(ProjectStore.BrowserEntry entry){
        Runnable remove=()->new TraceDialogBuilder(this).setTitle("Delete template?")
                .setMessage("Remove “"+entry.name+"” from Templates? Your projects and source media are kept.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Delete",(d,w)->work("Deleting template…",()->{
                    templates.delete(entry.id);
                    return null;
                },false)).show();
        if(entry.project==null){
            new TraceDialogBuilder(this).setTitle("Unavailable template")
                    .setMessage("The saved template is damaged or needs a newer version of BLACK ICE.")
                    .setPositiveButton("Close",null)
                    .setNeutralButton("Delete template",(d,w)->remove.run()).show();
            return;
        }
        ProjectCopyDialog.name(this,false,ProjectCopies.suggestedName(entry.project," (copy)"),
                name->work("Creating project…",()->{
                    EditProject copy=ProjectCopies.fresh(templates.load(entry.id),name);
                    store.save(copy);
                    return copy;
                },true),remove);
    }
    private void rename(ProjectStore.Summary e){EditText input=field(e.name);AlertDialog dialog=new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Rename project").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Rename",null).create();dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String name=input.getText().toString().trim();if(!validName(input,name))return;dialog.dismiss();work("Renaming project…",()->{store.rename(e.id,name);return null;},false);}));dialog.show();}
    private String getVersionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException e){return "unknown";}}
    private void newProject(){if(busy)return;NewProjectDialog.show(this,project->work("Creating project…",()->{store.save(project);return project;},true));}
    private void openMotionProject(boolean blank){
        work(blank?"Creating blank motion project…":"Creating editable motion demo…",()->{
            EditProject project=blank?MotionDemoProjects.blank():MotionDemoProjects.example();
            store.save(project);
            return project;
        },true,true);
    }
    private void motionTutorial(){
        BlackIceDialog shell=new BlackIceDialog(this,"Motion Lab tutorial","Help","Try one change, then build your own scene.");
        String[][] steps={
            {"1 · Open the demo","Press Open motion demo. The title, map, route, labels and callout are separate layers in the real BLACK ICE timeline."},
            {"2 · Change the words","Select Headline in the timeline. In Motion Lab, change Text shown on canvas and press Apply text. You can also use Text & Style → Edit Text. Renaming a layer only changes its timeline label."},
            {"3 · Move and resize","Select an object, then drag it in the preview. Use corner handles to resize and the round handle to rotate. Move & Transform gives exact controls."},
            {"4 · Change the motion","Choose a property in Motion Lab, enter a time and press Seek. Enter a value and press Save key. Repeat at a later time with another value, then play. Save key adds or updates a key. In the advanced native controls, pressing a filled diamond removes that key."},
            {"5 · Make it yours","Change a route's points and reveal, add your own text or shapes, or import a picture. Start blank motion project gives you a six-second background to build on."},
            {"6 · Save and export","Save keeps the editable project in this demo. Export creates a finished video. The sample map and distance are illustrative, so replace them with your own story and data."}
        };
        for(String[] step:steps){TextView heading=BlackIceDialog.text(this,step[0],16,true);heading.setTextColor(BlackIceTheme.ACCENT);heading.setPadding(0,shell.content.getChildCount()==0?0:dp(16),0,dp(5));shell.content.addView(heading);TextView body=BlackIceDialog.text(this,step[1],14,false);body.setLineSpacing(dp(2),1);shell.content.addView(body);}
        shell.footer("Close",false,shell.dialog::dismiss);
        shell.footer("Open motion demo",true,()->{shell.dialog.dismiss();openMotionProject(false);});
        shell.show();
    }
    private boolean validName(EditText input,String name){if(name.isBlank()||name.length()>120){input.setError("Use 1–120 characters");return false;}return true;}
    private void pickImport(){Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(intent,IMPORT);}catch(ActivityNotFoundException e){error("No system document picker is installed.");}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==CrashLogs.EXPORT&&result==RESULT_OK&&data!=null&&data.getData()!=null){io.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("Destination unavailable");out.write(CrashLogs.report(this).getBytes(java.nio.charset.StandardCharsets.UTF_8));main.post(()->Toast.makeText(this,"Diagnostic exported",Toast.LENGTH_SHORT).show());}catch(Exception error){main.post(()->Toast.makeText(this,"Could not export diagnostic report",Toast.LENGTH_LONG).show());}});return;}if(request!=IMPORT||result!=RESULT_OK||data==null||data.getData()==null)return;
        importProject(data.getData(),null);
    }
    private void importProject(Uri uri, char[] passphrase) {
        if (busy) {
            if (passphrase != null) Arrays.fill(passphrase, (char)0);
            return;
        }
        work("Validating and importing project…", () -> {
            try {
                return ProjectBundle.read(this, getContentResolver().openInputStream(uri), passphrase);
            } catch (ProjectBundle.NeedsPassphrase challenge) {
                main.post(() -> IceExchange.prompt(this, false, entered -> importProject(uri, entered)));
                return null;
            } finally {
                if (passphrase != null) Arrays.fill(passphrase, (char)0);
            }
        }, true);
    }
    private interface Operation{EditProject run()throws Exception;}
    private void work(String label,Operation operation,boolean open){work(label,operation,open,false);}
    private void work(String label,Operation operation,boolean open,boolean motionDemo){if(busy)return;busy=true;++generation;progress.setVisibility(View.VISIBLE);Toast.makeText(this,label,Toast.LENGTH_SHORT).show();io.execute(()->{try{EditProject result=operation.run();main.post(()->{if(isDestroyed())return;busy=false;progress.setVisibility(View.GONE);refresh();if(open&&result!=null)launch(result.id,false,motionDemo);});}catch(Exception e){main.post(()->{if(isDestroyed())return;busy=false;progress.setVisibility(View.GONE);error(e.getMessage()==null?"The project operation could not be completed.":e.getMessage());refresh();});}});}
    private void open(ProjectStore.Summary entry){if(busy)return;if(entry.error!=null){launch(entry.id,false);return;}
        work("Checking project media…",()->{EditProject p=store.load(entry.id);java.util.Set<String> sources=new HashSet<>();for(EditProject.Clip c:p.library)sources.add(c.uri);for(EditProject.Clip c:p.clips)sources.add(c.uri);for(EditProject.Overlay o:p.overlays)if(o.imageUri!=null)sources.add(o.imageUri);if(p.music!=null)sources.add(p.music.uri);
            int missing=0;for(String source:sources)try(android.content.res.AssetFileDescriptor descriptor=getContentResolver().openAssetFileDescriptor(Uri.parse(source),"r")){if(descriptor==null)missing++;}catch(Exception ex){missing++;}
            final int count=missing;main.post(()->{if(isDestroyed())return;if(count>0)new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Media unavailable").setMessage(count+" source file(s) could not be accessed. Your edits are preserved. You can open the project and replace missing media in the editor.").setNegativeButton("Cancel",null).setPositiveButton("Open anyway",(d,w)->launch(p.id,false)).show();else launch(p.id,false);});return null;},false);}
    private void launch(String id,boolean settings){launch(id,settings,false);}
    private void launch(String id,boolean settings,boolean motionDemo){Intent intent=new Intent(this,EditorActivity.class);if(id!=null)intent.putExtra("project-id",id);intent.putExtra("show-settings",settings);intent.putExtra("motion-demo",motionDemo);startActivity(intent);}
    private void buildSettings(){list=null;content.addView(text("Demo settings",24,TEXT,true));content.addView(text("These preferences apply to this Motion Demo installation. Project preview and export controls are available inside the editor.",16,MUTED,false));
        preferenceToggle("Reduced motion","reduced-motion",false);
        preferenceToggle("Timeline snapping","snapping",true);
        preferenceToggle("Lock editing and layout","ui-locked",false);
        content.addView(action("Keyboard shortcuts",v->Shortcuts.show(this)),new LinearLayout.LayoutParams(-1,dp(56)));
        content.addView(action("Patch notes",v->ReleaseNotes.show(this,false)),new LinearLayout.LayoutParams(-1,dp(56)));
        content.addView(action("Diagnostics and crash logs",v->CrashLogs.show(this)),new LinearLayout.LayoutParams(-1,dp(56)));
        content.addView(action("Open existing settings",v->{String id=getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).getString("last-project",null);if(id==null&&!entries.isEmpty())for(ProjectStore.Summary e:entries)if(e.error==null){id=e.id;break;}
            if(id==null){error("Create or open a project to access the editor’s project-dependent settings.");return;}launch(id,true);}),new LinearLayout.LayoutParams(-1,dp(56)));
        content.addView(action("Workspace layout",v->{String mode=getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).getString("mode","AUTO");int index=mode.equals("PHONE")?1:mode.equals("WIDE")?2:0;
            new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Workspace layout").setSingleChoiceItems(new String[]{"Automatic","Portrait interface","Wide interface"},index,(d,i)->{getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE).edit().putString("mode",new String[]{"AUTO","PHONE","WIDE"}[i]).apply();d.dismiss();build();}).setNegativeButton("Cancel",null).show();}),new LinearLayout.LayoutParams(-1,dp(56)));}
    private void preferenceToggle(String label,String key,boolean fallback){
        android.content.SharedPreferences prefs=getSharedPreferences(EditorActivity.PREFS,MODE_PRIVATE);
        Switch toggle=new Switch(this);toggle.setText(label);toggle.setTextSize(16);toggle.setTextColor(TEXT);
        toggle.setChecked(prefs.getBoolean(key,fallback));toggle.setPadding(dp(8),dp(8),dp(8),dp(8));
        toggle.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean(key,checked).apply());
        content.addView(toggle,new LinearLayout.LayoutParams(-1,dp(56)));
    }
    private void help(){motionTutorial();}
    private void error(String value){new com.blackice.bc1.TraceDialogBuilder(this).setTitle("BLACK ICE").setMessage(value).setPositiveButton("OK",null).show();}
    private Spinner spinner(LinearLayout form,String label,String[] values,int selected){form.addView(text(label,14,MUTED,false));Spinner s=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values);s.setAdapter(adapter);s.setSelection(selected);form.addView(s,new LinearLayout.LayoutParams(-1,dp(48)));return s;}
    private EditText field(String value){EditText t=new EditText(this);t.setText(value);t.setTextColor(TEXT);t.setSingleLine();t.setSelectAllOnFocus(true);return t;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String value,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private TextView action(String label,View.OnClickListener listener){TextView t=text(label,15,TEXT,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),0,dp(8),0);BlackIceTheme.styleControl(t,false);clickable(t,label,listener);return t;}
    private View icon(String glyph,String label,View.OnClickListener listener){ImageView v=new ImageView(this);v.setImageDrawable(new V1Icon(glyph,BlackIceTheme.ICE));v.setImageTintList(BlackIceTheme.controlIconColors());v.setPadding(dp(12),dp(12),dp(12),dp(12));v.setBackground(BlackIceTheme.controlSurface(getResources().getDisplayMetrics().density,getResources().getConfiguration().fontScale,false));clickable(v,label,listener);return v;}
    private void clickable(View v,String label,View.OnClickListener listener){v.setContentDescription(label);v.setFocusable(true);v.setOnClickListener(listener);v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x4040bfff),null,round(0xffffffff,14)));}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(Color.alpha(color)>0)d.setStroke(dp(1),BORDER);return d;}
    private Drawable panelSurface(){return BlackIceTheme.surface(getResources().getDisplayMetrics().density,false);}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private static String clock(long ms){long s=ms/1000;return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    /** Vector waves scale with the card, with native ripple and focus overlays above them. */
    private final class WaveDrawable extends Drawable {
        private final boolean bright;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        WaveDrawable(boolean bright){this.bright=bright;}
        @Override public void draw(Canvas c){Rect b=getBounds();float w=b.width(),h=b.height();c.save();c.translate(b.left,b.top);Path clip=new Path();clip.addRoundRect(new RectF(0,0,w,h),dp(14),dp(14),Path.Direction.CW);c.clipPath(clip);
            p.setShader(new LinearGradient(0,0,w,h,bright?new int[]{0xff007fd4,0xff32caff,0xff00368b}:new int[]{0xff0a2b55,0xff071725},null,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);
            for(int i=0;i<3;i++){Path wave=new Path();float y=h*(.52f+i*.12f);wave.moveTo(0,y);wave.cubicTo(w*.28f,y-h*.5f,w*.48f,y+h*.65f,w,y-h*.43f);wave.lineTo(w,h);wave.lineTo(0,h);wave.close();p.setColor(bright?new int[]{0x5521cfff,0x773c9fff,0x66304dc5}[i]:0x100b6fc1);c.drawPath(wave,p);}c.restore();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(bright?CYAN:BORDER);c.drawRoundRect(new RectF(b.left+1,b.top+1,b.right-1,b.bottom-1),dp(14),dp(14),p);p.setStyle(Paint.Style.FILL);}
        @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
