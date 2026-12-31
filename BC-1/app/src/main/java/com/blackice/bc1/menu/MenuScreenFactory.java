package com.blackice.bc1.menu;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import com.blackice.bc1.BlackIceTheme;

/**
 * Native Android Views reference. Copy/adapt to existing ToolPanels/TransformPanel;
 * do not mount a second document model or replace the app with this inspector.
 */
public final class MenuScreenFactory {
 public enum Menu {POSITION,ROTATION,SCALE,BLENDING,EFFECTS}
 public enum Property {X,Y,ROTATION,WIDTH,HEIGHT,OPACITY,EFFECT_STRENGTH}
 public enum KeyVisual {STATIC,ANIMATED,CURRENT_KEY}
 public enum Blend {NORMAL,MULTIPLY,SCREEN,OVERLAY,ADD,DARKEN,LIGHTEN}
 public interface Host {
  default android.graphics.drawable.Drawable eye(boolean enabled){return null;}
  default boolean gestureBack(){return false;}
  double value(Property property);double minimum(Property property);double maximum(Property property);double step(Property property);
  boolean editable(Property property);KeyVisual keyVisual(Property property);
  boolean canPrevious(Property property);boolean canNext(Property property);
  void previousKey(Property property);void nextKey(Property property);void toggleKey(Property property);
  /** begin captures a complete pre-edit snapshot; preview never adds undo entries. */
  void beginEdit(String label);void previewValue(Property property,double value);void commitEdit();void cancelEdit();
  void reset(Property property);void resetPosition();boolean linked();void setLinked(boolean linked);void fitCanvas(boolean fill);
  CubicBezier curve(Property property);boolean hasInterval(Property property);String intervalLabel(Property property);
  /** Override for legacy interpolation: display its real evaluator, preserve until explicit edit. */
  default double curveProgress(Property property,double progress){CubicBezier c=curve(property);return (c==null?CubicBezier.LINEAR:c).valueAt(progress);}
  void previewCurve(Property property,CubicBezier curve);
  Blend blend();void selectBlend(Blend blend);
  boolean hasSelectedEffect();String effectTitle();void addEffects();void removeSelectedEffect();
  default boolean canFrame(boolean fill){return editable(Property.X)&&editable(Property.Y)&&editable(Property.WIDTH)&&editable(Property.HEIGHT);}
  default boolean canSelectBlend(Blend mode){return editable(Property.OPACITY);}
  default boolean canAddEffects(){return editable(Property.OPACITY);}
  /** Effect controls beyond strength: how many, their label, 0..1 value and default, and whether they read as an angle. */
  default int effectCount(){return hasSelectedEffect()?1:0;}
  default String effectId(int index){return "";}
  default String effectName(int index){return effectTitle();}
  default boolean effectSelected(int index){return true;}
  default void selectEffect(String id){}
  default boolean effectEnabled(int i){return true;}
  default void toggleEffect(String id){}
  default void moveEffect(String id,int index){}
  default void compareEffect(boolean start){}
  default void enterMix(){}
  default void duplicateSelectedEffect(){}
  default void replaceSelectedEffect(){}
  default void resetSelectedEffect(){}
  /** The advanced editor can supply its own controls instead of the four legacy parameters. */
  default boolean advancedEffects(LinearLayout into){return false;}
  default int effectParamCount(){return 0;}
  default String effectParamName(int index){return "";}
  default boolean effectParamIsAngle(int index){return false;}
  default double effectParam(int index){return 0;}
  default double effectParamDefault(int index){return 0;}
  default boolean effectParamEditable(){return false;}
  default KeyVisual parameterKeyVisual(int index){return KeyVisual.STATIC;}
  default void toggleParameterKey(int index){}
  default void previewEffectParam(int index,double value){}
  /** Modes of the selected effect's catalog entry (Blur: Gaussian, Box…); 0 when it has one way of working. */
  default int effectModeCount(){return 0;}
  default String effectModeLabel(int index){return "";}
  default boolean effectModeSelected(int index){return false;}
  default void selectEffectMode(int index){}
  /** Named starting points for the selected mode's controls (Warm, Cool; Green, Blue). */
  default int effectPresetCount(){return 0;}
  default String effectPresetLabel(int index){return "";}
  default void applyEffectPreset(int index){}
  void back();void settings();void export();void reportInputError(String message);
  /** Called when the visible menu or its tab changes so the host can keep its own tab state. */
  default void menuChanged(Menu menu){}
  /** Begins a graph edit; the host captures the interval's stable identity here. */
  default void beginCurveEdit(Property property,String label){beginEdit(label);}
  /** Lets the person choose which key's outgoing interval the graph edits. */
  default void selectInterval(Property property){}
  /** Extra compositing modes beyond the seven in the picture (clips keep every existing mode). */
  default boolean hasMoreBlends(){return false;}
  default String[] moreBlendLabels(){return new String[0];}
  default int moreBlendSelected(){return -1;}
  default void selectMoreBlend(int index){}
  /** Approximate width of the panel in dp, so narrow inspectors can use a compact layout. */
  default int panelWidthDp(){return 450;}
  /** Density follows the actual workspace, including its manual layout preference. */
  default boolean compactControls(){return false;}
  default double positionSliderSpan(Property property){return 2000;}
  default String curveScope(Property property){return property.name();}

 }
 /** Narrow panels use smaller type, with flexible rows instead of fixed-width fields. */
 public static final int COMPACT_BELOW_DP=420;
 private final Context context;private final Host host;private int widthDp=450,widthOverride;private boolean compact;private float buttonSp=15;private final ArrayList<Runnable> readers=new ArrayList<>();
 private final ArrayList<Runnable> dialogReaders=new ArrayList<>();
 private PositionTrackpadView positionPad;
 private final Map<String,Boolean> curveExpansion=new HashMap<>();
 private LinearLayout body;private ScrollView scroll;private boolean includeChrome=true;private boolean editActive;private Menu current=Menu.POSITION;private Property curveProperty=Property.X;
 public MenuScreenFactory(Context context,Host host){this.context=context;this.host=host;}
 private int dp(float n){return MenuPalette.dp(context,n);}
 private int controlDp(){return InspectorStyle.controlDp(context,host.compactControls());}
 private int controlHeight(){return dp(controlDp());}
 /** Call after external playhead/selection/model changes. Do not reconstruct during an active drag. */
 public void refresh(){for(Runnable r:new ArrayList<>(readers))r.run();for(Runnable r:new ArrayList<>(dialogReaders))r.run();}
 public View create(Menu menu){return create(menu,true);}
 /** Embedded inspectors should pass false to reuse the app toolbar rather than duplicating it. */
 public View create(Menu menu,boolean includeChrome){this.includeChrome=includeChrome;scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackgroundColor(MenuPalette.BACKGROUND);body=column();body.setPadding(dp(12),dp(8),dp(12),dp(16));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));show(menu);return scroll;}
 /** Embedded in an existing scrolling inspector: returns the content column without its own ScrollView or app chrome. */
 public LinearLayout createEmbedded(Menu menu){includeChrome=false;scroll=null;body=column();body.setBackgroundColor(MenuPalette.BACKGROUND);body.setPadding(dp(6),dp(6),dp(6),dp(10));readers.clear();show(menu);return body;}
 /** Graph selection survives inspector rebuilds that follow every committed edit. */
 /** Test and preview hook: lay the menus out as if the panel were this many dp wide. */
 public void overrideWidthDp(int dp){widthOverride=dp;}
 /** Re-lays the current menu out when the panel width crossed the compact threshold; a no-op otherwise. */
 public void relayoutIfNeeded(){if(body==null||editActive)return;int w=widthOverride>0?widthOverride:host.panelWidthDp();if((w<COMPACT_BELOW_DP)!=compact)show(current);}
 public android.os.Bundle expansionState(){android.os.Bundle b=new android.os.Bundle();for(Map.Entry<String,Boolean> e:curveExpansion.entrySet())b.putBoolean(e.getKey(),e.getValue());return b;}
 public void restoreExpansion(android.os.Bundle b){if(b!=null)for(String k:b.keySet())curveExpansion.put(k,b.getBoolean(k));}
 public int graphSelection(){return curveProperty.ordinal();}
 public void restoreGraphSelection(int ordinal){Property[] all=Property.values();if(ordinal>=0&&ordinal<all.length)curveProperty=all[ordinal];}
 public void show(Menu menu){if(body==null)throw new IllegalStateException("Call create before show");current=menu;host.menuChanged(menu);widthDp=widthOverride>0?widthOverride:host.panelWidthDp();compact=widthDp<COMPACT_BELOW_DP;buttonSp=widthDp<480?12:14;readers.clear();body.removeAllViews();
  if(includeChrome){LinearLayout top=row();Button settings=button("Settings",false,host::settings),export=button("Export",false,host::export);export.setBackground(MenuPalette.export(context));export.setTextColor(MenuPalette.BACKGROUND);leftIcon(settings,MenuIconDrawable.Kind.SETTINGS,MenuPalette.TEXT);weighted(top,settings);weighted(top,export);add(body,top,0);}
  LinearLayout title=row();Button back=button("Back",false,host::back);leftIcon(back,MenuIconDrawable.Kind.BACK,MenuPalette.TEXT);
  int backWidth=dp(compact?64:78);
  if(menu==Menu.EFFECTS){
   back.setSingleLine(true);back.setTag("effects-back");
   // Relative compound padding is unresolved until layout; include the icon explicitly
   // so enlarged system text has its full width on the first measure as well.
   int iconWidth=0;android.graphics.drawable.Drawable[] icons=back.getCompoundDrawablesRelative();
   for(int index:new int[]{0,2})if(icons[index]!=null)iconWidth+=Math.max(icons[index].getBounds().width(),icons[index].getIntrinsicWidth())+back.getCompoundDrawablePadding();
   backWidth=Math.max(backWidth,(int)Math.ceil(android.text.Layout.getDesiredWidth(back.getText(),back.getPaint()))+back.getPaddingLeft()+back.getPaddingRight()+iconWidth+dp(2));
  }
  if(!host.gestureBack())title.addView(back,new LinearLayout.LayoutParams(backWidth,controlHeight()));TextView heading=text(menu==Menu.BLENDING?"Blending & Opacity":menu==Menu.EFFECTS?"Effects":"Move & Transform",compact?16:18,com.blackice.bc1.BlackIceTheme.TAB_TITLE,true);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,-2,1);hp.leftMargin=dp(compact?8:12);title.addView(heading,hp);add(body,title,8);
  if(menu==Menu.POSITION||menu==Menu.ROTATION||menu==Menu.SCALE){LinearLayout tabs=row();for(Menu m:new Menu[]{Menu.POSITION,Menu.ROTATION,Menu.SCALE}){Button b=button(title(m),m==menu,()->{curveProperty=m==Menu.ROTATION?Property.ROTATION:m==Menu.SCALE?Property.WIDTH:Property.X;show(m);});LinearLayout column=column();column.addView(b,new LinearLayout.LayoutParams(-1,controlHeight()));LinearLayout.LayoutParams tab=new LinearLayout.LayoutParams(0,-2,1);if(tabs.getChildCount()>0)tab.leftMargin=dp(8);tabs.addView(column,tab);}add(body,tabs,8);}
  switch(menu){
   case POSITION:curveProperty=keyedChannel(Property.X,Property.Y);keyNav(body,curveProperty,true);positionControls();curveCard(body,curveProperty,false);break;
   case ROTATION:curveProperty=Property.ROTATION;keyNav(body,curveProperty,false);dial();numericCard(Property.ROTATION,"Rotation","°",false,false);presets();curveCard(body,curveProperty,false);break;
   case SCALE:curveProperty=keyedChannel(Property.WIDTH,Property.HEIGHT);keyNav(body,curveProperty,false);LinearLayout fits=row();Button fit=button("Fit Canvas",false,()->commandSafe(()->host.fitCanvas(false))),fill=button("Fill Canvas",false,()->commandSafe(()->host.fitCanvas(true)));weighted(fits,fit);weighted(fits,fill);readers.add(()->{fit.setEnabled(host.canFrame(false));fill.setEnabled(host.canFrame(true));});add(body,fits,8);numericCard(Property.WIDTH,"Width","%",true,false);Button link=button("Lock W and H",host.linked(),()->{commandSafe(()->host.setLinked(!host.linked()));show(current);});leftIcon(link,MenuIconDrawable.Kind.TOGGLE,host.linked()?MenuPalette.ACCENT:MenuPalette.MUTED);add(body,link,10);numericCard(Property.HEIGHT,"Height","%",true,false);curveCard(body,curveProperty,true);break;
   case BLENDING:curveProperty=Property.OPACITY;keyNav(body,curveProperty,false);numericCard(Property.OPACITY,"Opacity","%",true,false,true);blendModes();curveCard(body,curveProperty,false);break;
   case EFFECTS:curveProperty=Property.EFFECT_STRENGTH;effects();break;
  }refresh();
 }
 public enum PositionControl {RULER,SLIDER,TRACKPAD}
 public static final String CONTROL_PREFS="black-ice-menu-controls",POSITION_CONTROL="position-control";
 private PositionControl positionControl(){try{PositionControl p=PositionControl.valueOf(context.getSharedPreferences(CONTROL_PREFS,Context.MODE_PRIVATE).getString(POSITION_CONTROL,"RULER"));return p==PositionControl.SLIDER?PositionControl.RULER:p;}catch(IllegalArgumentException ex){return PositionControl.RULER;}}
 private void positionControls(){
  PositionControl selected=positionControl();LinearLayout choices=row();
  for(PositionControl choice:new PositionControl[]{PositionControl.RULER,PositionControl.TRACKPAD}){
   String label=choice==PositionControl.RULER?"Ruler":choice==PositionControl.SLIDER?"Slider":"Trackpad";
   Button b=button(label,choice==selected,()->{body.clearFocus();context.getSharedPreferences(CONTROL_PREFS,Context.MODE_PRIVATE).edit().putString(POSITION_CONTROL,choice.name()).apply();show(current);});
   b.setSelected(choice==selected);b.setContentDescription("Position control: "+label);weighted(choices,b);
  }
  add(body,choices,8);
  numericCard(Property.X,"X"," px",selected!=PositionControl.TRACKPAD,true);
  numericCard(Property.Y,"Y"," px",selected!=PositionControl.TRACKPAD,true);
  if(selected==PositionControl.TRACKPAD){
   PositionTrackpadView pad=new PositionTrackpadView(context,new PositionTrackpadView.Binding(){
    public double x(){return host.value(Property.X);}public double y(){return host.value(Property.Y);}
    public void begin(){body.clearFocus();beginEditSafe("Position updated");}
    public void preview(double x,double y){previewValueSafe(Property.X,Math.max(host.minimum(Property.X),Math.min(host.maximum(Property.X),x)));previewValueSafe(Property.Y,Math.max(host.minimum(Property.Y),Math.min(host.maximum(Property.Y),y)));refresh();}
    public void commit(){finishEditSafe(true);restoreTrackpadFocus();refresh();}public void cancel(){finishEditSafe(false);restoreTrackpadFocus();refresh();}
   });
   positionPad=pad;add(body,pad,8);readers.add(()->{pad.setEnabled(host.editable(Property.X)&&host.editable(Property.Y));pad.invalidate();});
   add(body,text("Drag to move · Arrow keys: 1 px · Shift: 10 px",12,MenuPalette.MUTED,false),6);
  }
 }
 private void restoreTrackpadFocus(){if(current==Menu.POSITION&&positionControl()==PositionControl.TRACKPAD&&positionPad!=null&&positionPad.isAttachedToWindow())positionPad.requestFocus();}
 private static String unitWord(String unit){String u=unit.trim();return u.equals("px")?"pixels":u.equals("°")?"degrees":u.equals("%")?"percent":u;}
 private String title(Menu m){return m==Menu.POSITION?"Position":m==Menu.ROTATION?"Rotation":"Scale";}
 private LinearLayout column(){LinearLayout v=new LinearLayout(context);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(context);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private TextView text(String label,int sp,int color,boolean bold){TextView t=new TextView(context);t.setText(label);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);return t;}
 private Button button(String label,boolean selected,Runnable action){Button b=new Button(context);b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setText(label);b.setTextSize(buttonSp);b.setMaxLines(2);b.setTypeface(Typeface.DEFAULT_BOLD);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(controlHeight());b.setMinimumHeight(controlHeight());b.setPadding(dp(compact?4:8),dp(3),dp(compact?4:8),dp(3));BlackIceTheme.styleControl(b,selected);b.setForeground(MenuPalette.interaction(context));b.setContentDescription(label);b.setOnClickListener(v->action.run());return b;}
 /** Protect owned live transactions against host validation/storage/model exceptions. */
 private void beginEditSafe(String label){if(editActive)finishEditSafe(false);editActive=true;try{host.beginEdit(label);}catch(RuntimeException ex){abortEdit("Edit could not be started.");}}
 private void beginCurveEditSafe(Property p,String label){if(editActive)finishEditSafe(false);editActive=true;try{host.beginCurveEdit(p,label);}catch(RuntimeException ex){abortEdit("Edit could not be started.");}}
 private void previewValueSafe(Property property,double value){if(!editActive)return;try{host.previewValue(property,value);}catch(RuntimeException ex){abortEdit("Edit could not be applied.");}}
 private void previewCurveSafe(Property property,CubicBezier curve){if(!editActive)return;try{host.previewCurve(property,curve);}catch(RuntimeException ex){abortEdit("Curve edit could not be applied.");}}
 private void finishEditSafe(boolean commit){if(!editActive)return;editActive=false;try{if(commit)host.commitEdit();else host.cancelEdit();}catch(RuntimeException ex){boolean restored=rollbackHost();host.reportInputError(restored?"Edit failed; the previous state was restored.":"Edit failed and rollback failed. Keep the project open and inspect its state.");}}
 private boolean rollbackHost(){try{host.cancelEdit();return true;}catch(RuntimeException ex){return false;}}
 private void abortEdit(String message){editActive=false;boolean restored=rollbackHost();host.reportInputError(restored?message:message+" Rollback failed; keep the project open.");refresh();}
 /** Existing atomic host commands own their snapshots/undo and must roll back if they throw. */
 private void commandSafe(Runnable action){try{action.run();}catch(RuntimeException ex){host.reportInputError("Action could not be completed.");}refresh();}
 private void leftIcon(Button button,MenuIconDrawable.Kind kind,int color){button.setCompoundDrawablesRelativeWithIntrinsicBounds(new MenuIconDrawable(context,kind,color),null,null,null);button.setCompoundDrawablePadding(dp(3));}
 private void rightIcon(Button button,MenuIconDrawable.Kind kind,int color){button.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,new MenuIconDrawable(context,kind,color),null);button.setCompoundDrawablePadding(dp(3));}
 private void weighted(LinearLayout row,View child){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,controlHeight(),1);if(row.getChildCount()>0)lp.leftMargin=dp(8);row.addView(child,lp);}
 private void add(LinearLayout parent,View view,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);parent.addView(view,lp);}
 private LinearLayout card(){LinearLayout c=column();c.setPadding(dp(8),dp(8),dp(8),dp(8));c.setBackground(MenuPalette.surface(context,false));return c;}
 // The inspector is mounted again after key edits, undo, redo and selection changes.
 // A group can have keys in Y or Height alone. Prefer a keyed channel over an empty one.
 private Property keyedChannel(Property first,Property second){
  Property preferred=curveProperty==second?second:first;
  Property other=preferred==first?second:first;
  return host.keyVisual(preferred)==KeyVisual.STATIC && host.keyVisual(other)!=KeyVisual.STATIC
          ? other : preferred;
 }
 private void keyNav(LinearLayout parent,Property p,boolean resetPosition){keyNav(parent,p,resetPosition,false);}
 private void keyNav(LinearLayout parent,Property p,boolean resetPosition,boolean doubleChevrons){
  if(host.keyVisual(p)!=KeyVisual.STATIC){
   KeyNavigation nav=new KeyNavigation(context,controlDp(),()->{host.previousKey(p);refresh();},()->{host.nextKey(p);refresh();});
   readers.add(()->nav.available(host.canPrevious(p),host.canNext(p)));add(parent,nav,12);
  }
  if(resetPosition)add(parent,button("Reset all",false,()->{body.clearFocus();commandSafe(host::resetPosition);}),12);
 }
 private LinearLayout numericCard(Property property,String label,String unit,boolean ruler,boolean selectable){return numericCard(property,label,unit,ruler,selectable,false);}
 private LinearLayout numericCard(Property property,String label,String unit,boolean ruler,boolean selectable,boolean applyRow){
  LinearLayout c=card(),line=row();KeyframeButton diamond=new KeyframeButton(context,label+" keyframe",()->commandSafe(()->host.toggleKey(property)));line.addView(diamond,new LinearLayout.LayoutParams(controlHeight(),controlHeight()));
  TextView name=text(label,compact?14:16,MenuPalette.TEXT,true);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1);np.leftMargin=dp(8);line.addView(name,np);if(selectable && host.keyVisual(property)!=KeyVisual.STATIC){name.setMinHeight(controlHeight());name.setGravity(Gravity.CENTER_VERTICAL);name.setFocusable(true);name.setContentDescription("Select "+label+" easing interval");name.setOnClickListener(v->{curveProperty=property;show(current);});}
  EditText input=new EditText(context);input.setSingleLine(true);input.setTextSize(compact?15:18);input.setPadding(dp(4),0,dp(4),0);input.setTypeface(Typeface.DEFAULT_BOLD);input.setTextColor(MenuPalette.TEXT);input.setSelectAllOnFocus(true);input.setGravity(Gravity.CENTER);input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL);input.setImeOptions(EditorInfo.IME_ACTION_DONE);input.setBackgroundTintList(null);input.setBackground(MenuPalette.surface(context,false));input.setContentDescription(label+" exact value in "+unitWord(unit));line.addView(input,new LinearLayout.LayoutParams(dp(90),controlHeight()));
  TextView units=text(unit,12,MenuPalette.MUTED,false);units.setPadding(dp(3),0,dp(3),0);line.addView(units);
  Runnable submit=()->{try{double n=Double.parseDouble(input.getText().toString().trim());if(!Double.isFinite(n)||n<host.minimum(property)||n>host.maximum(property))throw new NumberFormatException();if(n!=host.value(property)){beginEditSafe(label+" updated");previewValueSafe(property,n);finishEditSafe(true);}input.clearFocus();refresh();}catch(NumberFormatException ex){input.setError("Enter "+host.minimum(property)+" to "+host.maximum(property));host.reportInputError("Invalid "+label+" value");}};
  input.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_DONE||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_DOWN)){submit.run();return true;}return false;});
  Button resetButton=null;if(!applyRow){Button reset=button("Reset",false,()->{input.clearFocus();commandSafe(()->host.reset(property));});LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(56),controlHeight());rp.leftMargin=dp(8);line.addView(reset,rp);readers.add(()->reset.setEnabled(host.editable(property)));resetButton=reset;}
  line.removeAllViews();add(c,new AdaptiveValueRow(context,diamond,name,input,units,resetButton,controlDp()),0);
  if(ruler){RulerView v=new RulerView(context,label,host.minimum(property),host.maximum(property),host.step(property),new RulerView.Binding(){public double value(){return host.value(property);}public void begin(){input.clearFocus();beginEditSafe(label+" updated");}public void preview(double n){previewValueSafe(property,n);refresh();}public void commit(){finishEditSafe(true);refresh();}public void cancel(){finishEditSafe(false);refresh();}});add(c,v,6);readers.add(()->{v.setEnabled(host.editable(property));v.invalidate();});}
  if(applyRow){LinearLayout actions=row();Button apply=button("Apply",false,submit),reset=button("Reset",false,()->{input.clearFocus();commandSafe(()->host.reset(property));});weighted(actions,apply);weighted(actions,reset);readers.add(()->{apply.setEnabled(host.editable(property));reset.setEnabled(host.editable(property));});add(c,actions,8);if(property==Property.OPACITY){TextView note=text("0% transparent · 100% visible",12,MenuPalette.MUTED,false);note.setGravity(Gravity.CENTER);add(c,note,8);}}
  readers.add(()->{boolean enabled=host.editable(property);input.setEnabled(enabled);diamond.setEnabled(enabled);KeyVisual k=host.keyVisual(property);diamond.state(k!=KeyVisual.STATIC,k==KeyVisual.CURRENT_KEY);diamond.setContentDescription(label+" keyframe: "+(k==KeyVisual.CURRENT_KEY?"keyframe at playhead • tap to remove":k==KeyVisual.ANIMATED?"animated • tap to add a keyframe here":"not animated • tap to animate"));if(!input.hasFocus())input.setText(String.format(Locale.US,"%.2f",host.value(property)));});add(body,c,12);return c;
 }

 /** One named effect control: label, value, 0..1 slider and a reset to the effect's default. */
 /** A labelled, horizontally scrolling row of mode or preset buttons; nothing when there are none. */
 private void effectChoiceRow(LinearLayout parent,String title,int count,java.util.function.IntFunction<String> label,java.util.function.IntPredicate selected,java.util.function.IntConsumer choose){
  if(count<=0)return;TextView heading=text(title,14,MenuPalette.TEXT,true);add(parent,heading,10);
  android.widget.HorizontalScrollView scroller=new android.widget.HorizontalScrollView(context);scroller.setHorizontalScrollBarEnabled(false);LinearLayout row=row();scroller.addView(row);
  for(int i=0;i<count;i++){final int index=i;boolean on=selected.test(i);Button b=button(label.apply(i),on,()->{commandSafe(()->choose.accept(index));show(current);});b.setEnabled(host.effectParamEditable());b.setContentDescription(title+" "+label.apply(i)+(on?", selected":""));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,controlHeight());if(i>0)lp.leftMargin=dp(6);row.addView(b,lp);}
  add(parent,scroller,4);
  // Keep the selected mode visible across inspector rebuilds and narrow phone layouts.
  for(int i=0;i<count;i++)if(selected.test(i)){
   View selectedButton=row.getChildAt(i);
   scroller.post(()->scroller.scrollTo(Math.max(0,selectedButton.getLeft()-(scroller.getWidth()-selectedButton.getWidth())/2),0));
   break;
  }
 }
 private void effectParamRow(LinearLayout parent,int index){
  String name=host.effectParamName(index);boolean angle=host.effectParamIsAngle(index);
  TextView label=text(name,14,MenuPalette.TEXT,true);
  TextView value=text("",13,MenuPalette.MUTED,false);value.setGravity(Gravity.END);
  if(index==-1){
   value.setContentDescription("Enter exact Mix percentage");
   value.setTooltipText("Enter exact Mix percentage");
   value.setTextColor(MenuPalette.ACCENT);
   value.setMinHeight(controlHeight());value.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
   value.setFocusable(true);value.setOnClickListener(v->commandSafe(host::enterMix));
   readers.add(()->value.setEnabled(host.effectParamEditable()));
  }
  Button reset=button("Reset",false,()->{if(!host.effectParamEditable())return;beginEditSafe(name+" reset");previewEffectParamSafe(index,host.effectParamDefault(index));finishEditSafe(true);refresh();});
  reset.setTextSize(12);reset.setMinHeight(dp(36));reset.setMinimumHeight(dp(36));reset.setContentDescription(name+" reset");
  add(parent,new EffectParameterRow(label,value,reset),8);
  RulerView ruler=new RulerView(context,name+(angle?" degrees":" percent"),0,angle?360:100,index==-1?2:angle?1:.5,new RulerView.Binding(){
   public double value(){return host.effectParam(index)*(angle?360:100);}
   public void begin(){beginEditSafe(name+" updated");}
   public void preview(double n){previewEffectParamSafe(index,n/(angle?360:100));refresh();}
   public void commit(){finishEditSafe(true);refresh();}public void cancel(){finishEditSafe(false);refresh();}
  });ruler.setContentDescription(name);
  if(index<0)add(parent,ruler,8);
  else{
   LinearLayout line=row();
   KeyframeButton diamond=new KeyframeButton(context,name+" keyframe",()->commandSafe(()->host.toggleParameterKey(index)));
   line.addView(diamond,new LinearLayout.LayoutParams(controlHeight(),controlHeight()));
   LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);
   rp.leftMargin=dp(8);line.addView(ruler,rp);add(parent,line,8);
   readers.add(()->{
    KeyVisual k=host.parameterKeyVisual(index);
    diamond.setEnabled(host.effectParamEditable());
    diamond.state(k!=KeyVisual.STATIC,k==KeyVisual.CURRENT_KEY);
    diamond.setContentDescription(name+" keyframe: "+(k==KeyVisual.CURRENT_KEY?"keyframe at playhead • tap to remove":k==KeyVisual.ANIMATED?"animated • tap to add a keyframe here":"not animated • tap to animate"));
   });
  }
  readers.add(()->{boolean enabled=host.effectParamEditable();ruler.setEnabled(enabled);reset.setEnabled(enabled);ruler.invalidate();double v=host.effectParam(index);value.setText(angle?String.format(Locale.US,"%.0f°",v*360):String.format(Locale.US,"%.1f%%",v*100));});
 }
 /** Keep the original row when it fits, then wrap the same controls as the inspector narrows. */
 private final class EffectParameterRow extends LinearLayout {
  private final TextView label,value;private final Button reset;private int arrangement=-1;
  EffectParameterRow(TextView label,TextView value,Button reset){super(context);this.label=label;this.value=value;this.reset=reset;setOrientation(VERTICAL);}
  private void detach(View child){if(child.getParent() instanceof ViewGroup)((ViewGroup)child.getParent()).removeView(child);}
  @Override protected void onMeasure(int widthSpec,int heightSpec){
   int available=Math.max(1,MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight());
   int resetWidth=Math.max(dp(compact?64:72),(int)Math.ceil(reset.getPaint().measureText("Reset"))+dp(12));
   int valueWidth=Math.max(dp(58),(int)Math.ceil(value.getPaint().measureText("100.0%"))+dp(4));
   int labelWidth=(int)Math.ceil(label.getPaint().measureText(label.getText().toString()));
   int next=available>=labelWidth+valueWidth+resetWidth?0:available>=valueWidth+resetWidth?1:2;
   if(arrangement!=next){
    arrangement=next;detach(label);detach(value);detach(reset);removeAllViews();
    if(next==0){
     LinearLayout line=row();line.addView(label,new LinearLayout.LayoutParams(0,-2,1));line.addView(value,new LinearLayout.LayoutParams(valueWidth,-2));line.addView(reset,new LinearLayout.LayoutParams(resetWidth,-2));addView(line,new LinearLayout.LayoutParams(-1,-2));
    }else{
     addView(label,new LinearLayout.LayoutParams(-1,-2));
     if(next==1){LinearLayout line=row();line.addView(value,new LinearLayout.LayoutParams(0,-2,1));line.addView(reset,new LinearLayout.LayoutParams(resetWidth,-2));add(this,line,4);}
     else{add(this,value,4);add(this,reset,4);}
    }
   }
   super.onMeasure(widthSpec,heightSpec);
  }
 }
 private void previewEffectParamSafe(int index,double value){if(!editActive)return;try{host.previewEffectParam(index,value);}catch(RuntimeException ex){abortEdit("Effect control could not be applied.");}}
 private void dial(){RotationDialView v=new RotationDialView(context,new RotationDialView.Binding(){public double value(){return host.value(Property.ROTATION);}public void begin(){body.clearFocus();beginEditSafe("Rotation updated");}public void preview(double n){previewValueSafe(Property.ROTATION,n);refresh();}public void commit(){finishEditSafe(true);refresh();}public void cancel(){finishEditSafe(false);refresh();}});add(body,v,4);readers.add(()->{v.setEnabled(host.editable(Property.ROTATION));v.invalidate();});}
 private void presets(){LinearLayout c=card();add(c,text("Angle presets",17,MenuPalette.TEXT,true),0);LinearLayout columns=row();for(int angle:new int[]{45,90,180,360}){LinearLayout col=column();Button plus=button("+",false,()->nudgeAngle(angle)),minus=button("−",false,()->nudgeAngle(-angle));plus.setTextSize(26);minus.setTextSize(26);plus.setContentDescription("Add "+angle+" degrees");minus.setContentDescription("Subtract "+angle+" degrees");add(col,plus,0);TextView value=text(angle+"°",16,MenuPalette.TEXT,true);value.setGravity(Gravity.CENTER);add(col,value,6);add(col,minus,6);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(columns.getChildCount()>0)lp.leftMargin=dp(8);columns.addView(col,lp);readers.add(()->{plus.setEnabled(host.editable(Property.ROTATION));minus.setEnabled(host.editable(Property.ROTATION));});}add(c,columns,8);add(body,c,12);}
 private void nudgeAngle(double delta){double n=host.value(Property.ROTATION)+delta;if(n<host.minimum(Property.ROTATION)||n>host.maximum(Property.ROTATION)){host.reportInputError("Rotation exceeds the engine's supported range");return;}beginEditSafe("Rotation preset");previewValueSafe(Property.ROTATION,n);finishEditSafe(true);refresh();}
 private void blendModes(){LinearLayout c=card();add(c,text("Blend Mode",17,MenuPalette.TEXT,true),0);Blend[] modes=Blend.values();for(int i=0;i<modes.length;i+=3){LinearLayout r=row();for(int j=i;j<Math.min(i+3,modes.length);j++){Blend m=modes[j];String label=m==Blend.NORMAL?"Normal":m.name().substring(0,1)+m.name().substring(1).toLowerCase(Locale.US);boolean chosen=host.blend()==m;Button b=button(label,chosen,()->{commandSafe(()->host.selectBlend(m));show(current);});if(chosen){b.setText("●  "+label);b.setContentDescription(label+", selected");}weighted(r,b);readers.add(()->b.setEnabled(host.canSelectBlend(m)));}if(i+3>=modes.length&&host.hasMoreBlends()&&r.getChildCount()<3){boolean other=host.moreBlendSelected()>=0;Button more=button(other?"Other ✓":"More…",other,()->moreBlends());weighted(r,more);readers.add(()->more.setEnabled(host.editable(Property.OPACITY)));}for(int j=r.getChildCount();j<3;j++)weighted(r,new Space(context));add(c,r,8);}add(body,c,12);}
 private void moreBlends(){String[] labels=host.moreBlendLabels();if(labels.length==0)return;new com.blackice.bc1.TraceDialogBuilder(context).setTitle("More blend modes").setSingleChoiceItems(labels,host.moreBlendSelected(),(d,which)->{d.dismiss();commandSafe(()->host.selectMoreBlend(which));if(body!=null)show(current);}).setNegativeButton("Cancel",null).show();}
 private void stackButton(LinearLayout line,View item){
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
  if(line.getChildCount()>0)lp.leftMargin=dp(6);
  line.addView(item,lp);
 }
 private Button stackAction(String label,Runnable action){
  Button b=button(label,false,()->commandSafe(action));
  b.setMaxLines(Integer.MAX_VALUE);
  b.setEnabled(host.effectParamEditable());
  return b;
 }
 private Button compareButton(){
  final boolean[] comparing={false};
  Button b=button("Compare",false,()->{
   comparing[0]=!comparing[0];
   commandSafe(()->host.compareEffect(comparing[0]));
  });
  b.setEnabled(host.effectParamEditable());
  b.setContentDescription("Hold to compare without selected effect");
  b.setTooltipText("Hold to see this layer without the selected effect");
  b.setOnTouchListener((v,e)->{
   if(!v.isEnabled())return false;
   int action=e.getActionMasked();
   if(action==MotionEvent.ACTION_DOWN){
    comparing[0]=true;
    v.setPressed(true);v.getParent().requestDisallowInterceptTouchEvent(true);
    commandSafe(()->host.compareEffect(true));
   }else if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
    comparing[0]=false;
    v.setPressed(false);v.getParent().requestDisallowInterceptTouchEvent(false);
    commandSafe(()->host.compareEffect(false));
   }
   return true;
  });
  b.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   public void onViewAttachedToWindow(View v){}
   public void onViewDetachedFromWindow(View v){if(comparing[0])host.compareEffect(false);}
  });
  return b;
 }
 private String collapsedEffect,optionsEffect;
 public void revealEffect(){collapsedEffect=optionsEffect=null;}
 private final class EffectHeader extends LinearLayout {
  final RightSwipe swipe=new RightSwipe();
  final String id;
  EffectHeader(String identity){
   super(MenuScreenFactory.this.context);id=identity;setGravity(Gravity.CENTER_VERTICAL);
  }
  @Override public boolean onInterceptTouchEvent(MotionEvent event){
   int action=event.getActionMasked();
   if(action==MotionEvent.ACTION_DOWN){
    swipe.cancel();
    if(host.effectParamEditable()&&(!host.gestureBack()||event.getRawX()>=dp(20)))
     swipe.start(event.getX(),event.getY(),ViewConfiguration.get(getContext()).getScaledTouchSlop());
   }else if(event.getPointerCount()>1||action==MotionEvent.ACTION_CANCEL)swipe.cancel();
   else if(action==MotionEvent.ACTION_MOVE&&swipe.move(event.getX(),event.getY())){
    requestDisallowInterceptTouchEvent(true);return true;
   }
   return false;
  }
  @Override public boolean onTouchEvent(MotionEvent event){
   if(event.getPointerCount()>1||event.getActionMasked()==MotionEvent.ACTION_CANCEL)swipe.cancel();
   if(event.getActionMasked()==MotionEvent.ACTION_UP&&swipe.finish(event.getX(),event.getY(),dp(72))){
    for(int i=0;i<host.effectCount();i++)if(id.equals(host.effectId(i))&&host.effectParamEditable()){
     finishEditSafe(false);host.selectEffect(id);
     if(host.effectSelected(i))commandSafe(host::removeSelectedEffect);
     break;
    }
   }
   return true;
  }
 }
 private void stack(){
  LinearLayout rows=column();
  int count=host.effectCount();
  for(int i=0;i<count;i++){
   String identity=host.effectId(i),name=host.effectName(i);
   boolean isCurrent=host.effectSelected(i),enabled=host.effectEnabled(i);
   boolean expanded=isCurrent&&!identity.equals(collapsedEffect);
   LinearLayout card=card(),line=new EffectHeader(identity);
   card.setTag("applied-effect-"+identity);
   Runnable select=()->{
    finishEditSafe(false);host.selectEffect(identity);optionsEffect=null;
    collapsedEffect=expanded?identity:null;show(current);
   };
   Button visible=stackAction("",()->host.toggleEffect(identity));
   android.graphics.drawable.Drawable eye=host.eye(enabled);
   if(eye==null)visible.setText(enabled?"On":"Off");else visible.setCompoundDrawables(eye,null,null,null);
   visible.setPadding(dp(13),0,dp(13),0);visible.setSelected(enabled);
   visible.setTooltipText(enabled?"Disable effect":"Enable effect");
   visible.setContentDescription((enabled?"Disable":"Enable")+" effect "+(i+1));
   line.addView(visible,new LinearLayout.LayoutParams(dp(48),dp(48)));
   Button item=button(name,isCurrent,select);
   item.setMaxLines(Integer.MAX_VALUE);item.setSelected(isCurrent);item.setMinHeight(dp(48));
   item.setContentDescription((i+1)+". "+name);
   stackButton(line,item);
   Button more=button("⋯",identity.equals(optionsEffect),()->{
    finishEditSafe(false);host.selectEffect(identity);
    optionsEffect=identity.equals(optionsEffect)?null:identity;show(current);
   });
   more.setSelected(identity.equals(optionsEffect));more.setContentDescription("Effect options "+(i+1));more.setTextSize(20);
   line.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
   Button arrow=button(expanded?"⌃":"⌄",false,select);
   arrow.setContentDescription((expanded?"Collapse":"Expand")+" effect "+(i+1));
   line.addView(arrow,new LinearLayout.LayoutParams(dp(48),dp(48)));
   add(card,line,0);
   if(isCurrent&&identity.equals(optionsEffect))stackOptions(rows,card,i,count);
   if(expanded)effectSettings(card);
   add(rows,card,i==0?0:6);
  }
  add(body,rows,8);
 }
 private void stackOptions(LinearLayout rows,LinearLayout heading,int selected,int count){
  LinearLayout tools=row();
  if(count>1){
   String identity=host.effectId(selected);
   final int index=selected;
   Button drag=stackAction("≡",()->host.selectEffect(identity));
   drag.setTextSize(19);drag.setContentDescription("Drag effect "+(index+1)+" to reorder");
   drag.setOnTouchListener(new StackDrag(rows,index,destination->commandSafe(()->host.moveEffect(identity,destination))));
   tools.addView(drag,new LinearLayout.LayoutParams(dp(48),dp(48)));
   Button up=stackAction("↑",()->host.moveEffect(identity,index-1));
   Button down=stackAction("↓",()->host.moveEffect(identity,index+1));
   up.setContentDescription("Move effect up");down.setContentDescription("Move effect down");
   up.setTooltipText("Move effect up");down.setTooltipText("Move effect down");
   up.setEnabled(host.effectParamEditable()&&index>0);down.setEnabled(host.effectParamEditable()&&index<count-1);
   up.setTextSize(18);down.setTextSize(18);
   tools.addView(up,new LinearLayout.LayoutParams(dp(48),-2));
   LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(dp(48),-2);right.leftMargin=dp(6);
   tools.addView(down,right);
  }
  stackButton(tools,compareButton());add(heading,tools,6);
  LinearLayout edit=row();
  Button duplicate=stackAction("Duplicate",host::duplicateSelectedEffect);
  duplicate.setEnabled(host.canAddEffects());
  stackButton(edit,duplicate);
  stackButton(edit,stackAction("Replace",host::replaceSelectedEffect));
  add(heading,edit,6);
  add(heading,stackAction("Reset mode",host::resetSelectedEffect),8);
  Button remove=stackAction("Remove Effect",host::removeSelectedEffect);
  android.content.res.ColorStateList dangerColors=new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{BlackIceTheme.DISABLED,MenuPalette.DANGER});
  remove.setTextColor(dangerColors);remove.setCompoundDrawableTintList(dangerColors);
  leftIcon(remove,MenuIconDrawable.Kind.TRASH,MenuPalette.DANGER);
  android.graphics.drawable.GradientDrawable danger=MenuPalette.controlSurface(context,false);
  danger.setStroke(dp(1),MenuPalette.DANGER);remove.setBackground(danger);add(heading,remove,12);
 }
 private void effects(){
  if(host.hasSelectedEffect())stack();
  LinearLayout footer=row();footer.setGravity(Gravity.END);
  Button addEffect=button(host.gestureBack()?"":"Add Effects",false,()->commandSafe(host::addEffects));
  addEffect.setContentDescription("Add Effects");
  // A delayed UP in the phone drawer can become a native tooltip long press.
  // Preserve the accessibility name and the one release action on the whole target.
  if(!host.gestureBack())addEffect.setTooltipText("Add Effects");
  leftIcon(addEffect,MenuIconDrawable.Kind.ADD,MenuPalette.CYAN);
  if(host.gestureBack()){
   int pad=(dp(56)-addEffect.getCompoundDrawablesRelative()[0].getBounds().width())/2;
   addEffect.setCompoundDrawablePadding(0);addEffect.setPadding(pad,0,pad,0);
  }
  readers.add(()->addEffect.setEnabled(host.canAddEffects()));
  footer.addView(addEffect,new LinearLayout.LayoutParams(host.gestureBack()?dp(56):-2,dp(56)));
  add(body,footer,8);
 }
 private void effectSettings(LinearLayout heading){
  View rule=new View(context);rule.setBackgroundColor(MenuPalette.BORDER);
  LinearLayout.LayoutParams ruleLp=new LinearLayout.LayoutParams(-1,dp(1));ruleLp.topMargin=dp(10);
  heading.addView(rule,ruleLp);
  effectChoiceRow(heading,"Mode",host.effectModeCount(),host::effectModeLabel,host::effectModeSelected,host::selectEffectMode);
  boolean ownControls=host.advancedEffects(heading);
  View wheel=heading.findViewWithTag("balance-wheel");
  if(wheel!=null)readers.add(wheel::invalidate);
  if(!ownControls)effectChoiceRow(heading,"Presets",host.effectPresetCount(),host::effectPresetLabel,x->false,host::applyEffectPreset);
  LinearLayout controls=numericCard(Property.EFFECT_STRENGTH,"Effect strength","%",true,false,true);
  body.removeView(controls);controls.setBackground(null);controls.setPadding(0,dp(10),0,0);
  add(heading,controls,8);
  keyNav(heading,Property.EFFECT_STRENGTH,false,true);
  effectParamRow(heading,-1);
  if(!ownControls)for(int i=0;i<host.effectParamCount();i++)effectParamRow(heading,i);
  curveCard(heading,Property.EFFECT_STRENGTH,false);
 }
 private void curveCard(LinearLayout parent,Property property,boolean scaleChannels){
  if(host.keyVisual(property)==KeyVisual.STATIC)return;
  boolean showDimensions=scaleChannels && host.keyVisual(Property.WIDTH)!=KeyVisual.STATIC && host.keyVisual(Property.HEIGHT)!=KeyVisual.STATIC;
  LinearLayout c=column();
  TextView interval=text(host.intervalLabel(property),compact?13:14,MenuPalette.MUTED,false);interval.setMinHeight(controlHeight());interval.setGravity(Gravity.CENTER_VERTICAL);interval.setFocusable(true);interval.setClickable(true);interval.setOnClickListener(v->commandSafe(()->host.selectInterval(property)));
  LinearLayout heading=row();ImageView curveIcon=new ImageView(context);curveIcon.setImageDrawable(new MenuIconDrawable(context,MenuIconDrawable.Kind.CURVE,MenuPalette.ACCENT));curveIcon.setPadding(dp(6),dp(6),dp(6),dp(6));curveIcon.setBackground(MenuPalette.surface(context,false));curveIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);heading.addView(curveIcon,new LinearLayout.LayoutParams(controlHeight(),controlHeight()));
  LinearLayout names=column();names.addView(text("Easing Curve Editor",compact?15:18,MenuPalette.TEXT,true),new LinearLayout.LayoutParams(-2,-2));LinearLayout.LayoutParams namePart=new LinearLayout.LayoutParams(0,-2,1);namePart.leftMargin=dp(10);heading.addView(names,namePart);
  Button expand=button("",false,()->expandCurve(property));leftIcon(expand,MenuIconDrawable.Kind.EXPAND,MenuPalette.MUTED);expand.setContentDescription("Expand easing curve editor");heading.addView(expand,new LinearLayout.LayoutParams(controlHeight(),controlHeight()));add(c,heading,0);if(!showDimensions)add(c,interval,2);
  if(showDimensions){LinearLayout channels=row();weighted(channels,button("Width",property==Property.WIDTH,()->{curveProperty=Property.WIDTH;show(current);}));weighted(channels,button("Height",property==Property.HEIGHT,()->{curveProperty=Property.HEIGHT;show(current);}));LinearLayout.LayoutParams intervalLp=new LinearLayout.LayoutParams(-1,-2);add(c,channels,6);c.addView(interval,intervalLp);}
  CurveEditorView graph=graph(property);add(c,graph,2);readers.add(()->{String label=host.intervalLabel(property);interval.setText(label);interval.setContentDescription("Easing keyframe: "+label+". Tap to choose a keyframe.");graph.setEnabled(host.hasInterval(property)&&host.editable(property));graph.invalidate();});
  LinearLayout footer=row();ImageView info=new ImageView(context);info.setImageDrawable(new MenuIconDrawable(context,MenuIconDrawable.Kind.INFO,MenuPalette.MUTED));info.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);footer.addView(info,new LinearLayout.LayoutParams(dp(20),dp(20)));TextView help=text("Drag handles to adjust easing",12,MenuPalette.MUTED,false);LinearLayout.LayoutParams helpLp=new LinearLayout.LayoutParams(0,-2,1);helpLp.leftMargin=dp(8);footer.addView(help,helpLp);Button reset=button("Reset curve",false,()->resetCurve(property));footer.addView(reset,new LinearLayout.LayoutParams(dp(compact?90:104),controlHeight()));readers.add(()->reset.setEnabled(host.hasInterval(property)&&host.editable(property)));add(c,footer,12);CollapsibleSection section=new CollapsibleSection(context,current+":"+host.curveScope(property),curveExpansion,"Easing Curve Editor",c,()->finishEditSafe(false));
  readers.add(()->section.context(host.intervalLabel(property)));add(parent,section,12);
 }
 private CurveEditorView graph(Property property){return new CurveEditorView(context,new CurveEditorView.Model(){public CubicBezier curve(){return host.curve(property);}public boolean editable(){return host.hasInterval(property)&&host.editable(property);}public String intervalLabel(){return host.intervalLabel(property);}public double progressAt(double u){return host.curveProgress(property,u);}},new CurveEditorView.Edits(){public void begin(){beginCurveEditSafe(property,"Easing curve updated");}public void preview(CubicBezier c){previewCurveSafe(property,c);refresh();}public void commit(){finishEditSafe(true);refresh();}public void cancel(){finishEditSafe(false);refresh();}});}
 private void resetCurve(Property p){if(!host.hasInterval(p)||!host.editable(p))return;beginCurveEditSafe(p,"Easing curve reset");previewCurveSafe(p,CubicBezier.LINEAR);finishEditSafe(true);refresh();}
 private void expandCurve(Property property){if(host.keyVisual(property)==KeyVisual.STATIC)return;Dialog dialog=new Dialog(context);LinearLayout expanded=column();expanded.setPadding(dp(16),dp(16),dp(16),dp(16));expanded.setBackgroundColor(MenuPalette.BACKGROUND);Button close=button("Back",false,dialog::dismiss);leftIcon(close,MenuIconDrawable.Kind.BACK,MenuPalette.TEXT);add(expanded,close,0);TextView title=text("Easing Curve Editor",22,MenuPalette.TEXT,true),interval=text(host.intervalLabel(property),14,MenuPalette.MUTED,false);add(expanded,title,10);add(expanded,interval,6);CurveEditorView graph=graph(property);expanded.addView(graph,new LinearLayout.LayoutParams(-1,0,1));Button reset=button("Reset curve",false,()->resetCurve(property));add(expanded,reset,8);
  Runnable reader=()->{if(host.keyVisual(property)==KeyVisual.STATIC){dialog.dismiss();return;}interval.setText(host.intervalLabel(property));graph.setEnabled(host.hasInterval(property)&&host.editable(property));graph.invalidate();reset.setEnabled(host.hasInterval(property)&&host.editable(property));};dialogReaders.add(reader);dialog.setContentView(expanded);dialog.setOnDismissListener(d->{dialogReaders.remove(reader);refresh();});dialog.show();Window window=dialog.getWindow();if(window!=null){com.blackice.bc1.ActionTrace.install(window);window.setLayout(-1,-1);window.setBackgroundDrawableResource(android.R.color.transparent);}reader.run();
 }
}
