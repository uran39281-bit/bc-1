package com.blackice.bc1;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.menu.*;
import java.util.*;

/** Fill controls use the same project snapshot/undo transaction as transform gestures. */
final class FillPanel {
 final EditorActivity a;String owner,stopId,activeEasing="Fill color and alpha";FillStyle draft;boolean dragging;
 final List<Runnable> easingGroups=new ArrayList<>(),readers=new ArrayList<>();
 boolean borderMode;
 String renderedStop;
 void save(android.os.Bundle state){state.putString("fill-stop",stopId);state.putString("fill-easing-property",activeEasing);}
 void restore(android.os.Bundle state){if(state!=null){stopId=state.getString("fill-stop");activeEasing=state.getString("fill-easing-property","Fill color and alpha");}}
 Wheel wheel;Ramp ramp;View swatch;EditText hex,rgba;TextView activeLabel,colorKey,positionKey,angleKey;KeyNavigation navigation;
 FillRuler position,angle;TextView positionLabel,angleLabel;
 FillPanel(EditorActivity a){this.a=a;}
 long time(){return a.panels.motionTime();}
 FillStyle style(){return a.overlay().fill==null?draft:a.overlay().fill;}
 FillStyle.Track color(){return style().gradient?style().stops.get(stopId).color:style().solid;}
 void ensure(){if(a.overlay().fill==null)a.overlay().fill=draft;}
 boolean visible(){return a.overlay()!=null&&a.overlay().id.equals(owner)&&a.panels.showing()&&(borderMode?"Border & Shadow":"Color & Fill").equals(a.panels.title());}
 void commit(String message,Runnable change){if(!visible()||!a.layerEditable())return;a.pausePlayback();a.edit(message,()->{ensure();change.run();});}
 void begin(){if(!visible()||!a.layerEditable())return;a.pausePlayback();a.beginLiveAdjust();dragging=true;}
 void live(Runnable change){if(!dragging||!visible())return;a.liveAdjust(()->{ensure();change.run();});refresh();}
 void end(boolean cancel){if(!dragging)return;dragging=false;if(cancel)a.cancelLiveAdjust();else a.endLiveAdjust("Fill updated",()->{});refresh();}
 TextView button(String title,Runnable action){return a.button(title,v->action.run());}
 void prepare(boolean border){
  borderMode=border;
  easingGroups.clear();readers.clear();wheel=null;swatch=null;hex=null;rgba=null;colorKey=null;
  ramp=null;position=null;positionKey=null;angle=null;angleKey=null;activeLabel=null;
  navigation=new KeyNavigation(a,48,()->jump(false),()->jump(true));
  owner=a.overlay().id;draft=a.overlay().fill==null?new FillStyle(a.overlay().color):a.overlay().fill;List<String> ids=style().ids(time());if(!ids.contains(stopId))stopId=ids.get(0);renderedStop=stopId;
 }
 void build(LinearLayout into){
  prepare(false);
  LinearLayout modes=a.row();for(boolean gradient:new boolean[]{false,true}){TextView b=button(gradient?"Linear gradient":"Solid color",()->{if(style().gradient!=gradient)commit("Fill mode updated",()->style().gradient=gradient);});BlackIceTheme.styleControl(b,style().gradient==gradient);modes.addView(b,new LinearLayout.LayoutParams(0,a.dp(48),1));}into.addView(modes);
  into.addView(navigation);
  if(style().gradient){
   activeLabel=a.note("");into.addView(activeLabel);ramp=new Ramp();into.addView(ramp,new LinearLayout.LayoutParams(-1,a.dp(72)));
   LinearLayout actions=a.row();actions.addView(button("+ Stop",()->commit("Gradient stop added",()->stopId=style().add(time(),.5,(int)color().at(time())))),new LinearLayout.LayoutParams(0,a.dp(48),1));actions.addView(button("Remove stop",()->{if(style().ids(time()).size()<=2){a.tell("Keep at least two gradient stops.");return;}commit("Gradient stop removed",()->{style().remove(time(),stopId);stopId=style().ids(time()).get(0);});}),new LinearLayout.LayoutParams(0,a.dp(48),1));into.addView(actions);
  }
  LinearLayout body=a.row();
  body.setGravity(Gravity.CENTER_VERTICAL);body.setBaselineAligned(false);
  wheel=new Wheel();body.addView(wheel,new LinearLayout.LayoutParams(0,-2,3));
  LinearLayout fields=a.column();
  LinearLayout tools=a.row();tools.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
  tools.addView(a.headerIcon("Eyedropper","Fill eyedropper",v->pickColor()),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
  colorKey=diamond("Fill color and alpha",this::color);
  tools.addView(colorKey,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
  fields.addView(tools);
  swatch=new View(a);swatch.setContentDescription("Current fill color swatch");
  fields.addView(swatch,new LinearLayout.LayoutParams(-1,a.dp(32)));
  hex=codeField(fields,"HEX","Fill HEX RRGGBBAA",true);
  rgba=codeField(fields,"RGBA","Fill RGBA values",false);
  body.addView(fields,new LinearLayout.LayoutParams(0,-2,2));
  into.addView(body);
  easing(into,"Fill color and alpha",this::color);
  StylePercentCard.add(this,into,"Brightness",()->color().brightness,
          ()->FillColor.brightness((int)color().rawAt(time())),1);
  StylePercentCard.add(this,into,"Fill alpha",()->color().alpha,
          ()->((int)color().rawAt(time())>>>24)/255d,1);
  if(style().gradient){
   LinearLayout pos=a.row();positionLabel=a.note("Stop position");pos.addView(positionLabel,new LinearLayout.LayoutParams(0,a.dp(48),1));positionKey=diamond("Stop position",()->style().stops.get(stopId).position);pos.addView(positionKey,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));pos.addView(button("Set",()->number("Stop position (%)",style().stops.get(stopId).position,100,0,100)),new LinearLayout.LayoutParams(a.dp(52),a.dp(48)));into.addView(pos);easing(into,"Stop position",()->style().stops.get(stopId).position);position=slider(into,"Gradient stop position",1000,p->style().stops.get(stopId).position.set(time(),p/1000d));
   LinearLayout dir=a.row();angleLabel=a.note("Direction");dir.addView(angleLabel,new LinearLayout.LayoutParams(0,a.dp(48),1));angleKey=diamond("Gradient direction",()->style().angle);dir.addView(angleKey,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));dir.addView(button("Set",()->number("Gradient angle (degrees)",style().angle,1,-360000,360000)),new LinearLayout.LayoutParams(a.dp(52),a.dp(48)));into.addView(dir);easing(into,"Gradient direction",()->style().angle);angle=slider(into,"Gradient direction",3600,p->style().angle.set(time(),p/10d));
  }
  refresh();
 }
 EditText codeField(LinearLayout parent,String title,String description,boolean isHex){
  parent.addView(a.label(title,11,EditorActivity.MUTED,true));
  EditText field=new EditText(a);
  field.setSingleLine(true);
  field.setSelectAllOnFocus(true);
  field.setContentDescription(description);
  field.setBackgroundTintList(null);
  field.setBackground(MenuPalette.surface(a,false));
  field.setPadding(a.dp(4),0,a.dp(4),0);
  field.setTextColor(EditorActivity.TEXT);field.setTextSize(12);
  field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
  field.setOnEditorActionListener((v,action,event)->{
   if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE&&
           (event==null||event.getKeyCode()!=KeyEvent.KEYCODE_ENTER||event.getAction()!=KeyEvent.ACTION_DOWN))return false;
   try{
    if(!visible()||borderMode||field!=(isHex?hex:rgba))return true;
    int c=isHex?FillColor.parseHex(field.getText().toString()):FillColor.parseRgba(field.getText().toString());
    field.clearFocus();
    if(c!=(int)color().at(time()))commit("Fill color updated",()->color().setColor(time(),c,true));
    else refresh();
   }catch(IllegalArgumentException invalid){field.setError(invalid.getMessage());}
   return true;
  });
  parent.addView(field,new LinearLayout.LayoutParams(-1,a.dp(48)));
  return field;
 }
 void buildBorder(LinearLayout into,int[] palette){
  prepare(true);
  into.addView(navigation);
  StylePercentCard.add(this,into,"Border width",()->style().borderWidth,()->a.overlay().borderWidth,0);
  EditProject.Overlay overlay=a.overlay();
  LinearLayout card=a.column();
  card.setBackground(MenuPalette.surface(a,false));
  card.setPadding(a.dp(8),a.dp(4),a.dp(8),a.dp(6));
  LinearLayout row=a.row();row.setGravity(Gravity.CENTER_VERTICAL);
  row.addView(a.label("Border color",13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
  View current=new View(a);
  current.setContentDescription("Current border color");
  android.graphics.drawable.GradientDrawable sample=new android.graphics.drawable.GradientDrawable();
  sample.setColor(overlay.borderColor);sample.setCornerRadius(a.dp(4));
  sample.setStroke(a.dp(1),BlackIceTheme.CONTROL_BORDER);
  current.setBackground(sample);
  row.addView(current,new LinearLayout.LayoutParams(a.dp(22),a.dp(22)));
  String original=FillColor.hex(overlay.borderColor).substring(0,7);
  TextView code=button(original,()->a.numberDialog("Border color #RRGGBB",original,text->{
   int rgb=FillColor.parseHex(text);
   if(!text.trim().matches("#?[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Use #RRGGBB");
   setBorderColor(overlay,rgb);
  }));
  code.setContentDescription("Edit border color "+original);
  row.addView(code);
  row.addView(a.headerIcon("Eyedropper","Border eyedropper",v->
      UniversalColorPicker.choose(a,overlay.borderColor,rgb->setBorderColor(overlay,rgb))),
      new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
  card.addView(row);
  HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setFillViewport(true);
  LinearLayout colors=a.row();
  for(int rgb:palette){
   View v=new View(a);
   v.setFocusable(true);
   v.setContentDescription("Border color "+FillColor.hex(rgb).substring(0,7));
   android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
   bg.setColor(rgb);bg.setCornerRadius(a.dp(6));
   bg.setStroke(a.dp(overlay.borderColor==rgb?2:1),overlay.borderColor==rgb?BlackIceTheme.ACCENT:BlackIceTheme.CONTROL_BORDER);
   v.setSelected(overlay.borderColor==rgb);
   v.setBackground(new android.graphics.drawable.InsetDrawable(bg,a.dp(2),a.dp(6),a.dp(2),a.dp(6)));
   v.setForeground(MenuPalette.interaction(a));
   v.setOnClickListener(button->setBorderColor(overlay,rgb));
   colors.addView(v,new LinearLayout.LayoutParams(a.dp(40),a.dp(48),1));
  }
  scroll.addView(colors,new FrameLayout.LayoutParams(-1,-2));
  card.addView(scroll);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(8);
  into.addView(card,lp);
  StylePercentCard.add(this,into,"Shadow",()->style().shadow,()->a.overlay().shadow,0);
  refresh();
 }
 void setBorderColor(EditProject.Overlay target,int color){
  if(visible()&&borderMode&&a.overlay()==target&&a.layerEditable())
   a.edit("Border color updated",()->target.borderColor=0xff000000|color);
 }
 /** Sample only RGB. Retain the selected stop or solid color's keyed alpha. */
 void pickColor(){
  final String layer=owner;
  final boolean gradient=style().gradient;
  final String target=gradient?stopId:null;
  final long at=time();
  final int original=(int)color().at(at);
  UniversalColorPicker.choose(a,original,rgb->{
   if(!visible()||borderMode||!layer.equals(owner)||gradient!=style().gradient||gradient&&!style().ids(at).contains(target)){
    a.tell("Select the original fill again.");return;
   }
   commit("Fill color sampled",()->{
    FillStyle.Track track=gradient?style().stops.get(target).color:style().solid;
    track.setColor(at,rgb,false);
   });
  });
 }
 interface TrackSource{FillStyle.Track get();}
 TextView diamond(String name,TrackSource source){KeyframeButton button=new KeyframeButton(a,name+" keyframe",()->commit(name+" keyframe",()->{source.get().toggle(time());activeEasing=name;a.easingControls.selectFill(easingScope(name),source.get(),time());}));return button;}
 String easingScope(String title){return title+(borderMode||title.equals("Gradient direction")||!style().gradient?"":":"+stopId);}
 void easing(LinearLayout into,String title,TrackSource source){LinearLayout group=a.column();into.addView(group);Runnable render=()->{group.removeAllViews();a.easingControls.buildFill(group,title,easingScope(title),source::get,()->activeEasing=title);};easingGroups.add(render);render.run();}
 FillStyle.Track activeTrack(){
  if(borderMode)return activeEasing.equals("Shadow")?style().shadow:style().borderWidth;
  if(activeEasing.equals("Brightness"))return color().brightness;
  if(activeEasing.equals("Fill alpha"))return color().alpha;
  if(style().gradient&&activeEasing.equals("Gradient direction"))return style().angle;
  if(style().gradient&&activeEasing.equals("Stop position"))return style().stops.get(stopId).position;
  return color();
 }
 interface SliderAction{void set(int value);}
 static final class RulerState{double value;}
 final class FillRuler extends RulerView{
  final RulerState state;
  FillRuler(String name,int max,SliderAction action){this(name,max,action,new RulerState());}
  FillRuler(String name,int max,SliderAction action,RulerState state){super(a,name+(name.contains("direction")?" degrees":" percent"),name.contains("direction")?-360000:0,name.contains("direction")?360000:100,name.contains("direction")?1:.5,new RulerView.Binding(){
   public double value(){return state.value*(name.contains("direction")?.1:100d/max);}
   public void begin(){FillPanel.this.begin();}
   public void preview(double n){state.value=n/(name.contains("direction")?.1:100d/max);if(dragging)live(()->action.set((int)Math.round(state.value)));}
   public void commit(){end(false);}public void cancel(){end(true);}
  });this.state=state;}
  void setProgress(int n){state.value=n;invalidate();}
 }
 FillRuler slider(LinearLayout into,String name,int max,SliderAction action){FillRuler ruler=new FillRuler(name,max,action);into.addView(ruler,new LinearLayout.LayoutParams(-1,a.dp(64)));return ruler;}
 void number(String title,FillStyle.Track track,double multiplier,double min,double max){a.numberDialog(title,String.format(Locale.ROOT,"%.2f",track.at(time())*multiplier),text->{double v=Double.parseDouble(text);if(!Double.isFinite(v)||v<min||v>max)throw new IllegalArgumentException("Use "+min+" to "+max);commit(title+" updated",()->track.set(time(),v/multiplier));});}
 // When switching gradient stops, choose a keyed property on the visible stop.
 void refreshNavigation(){
  String[] choices=borderMode?new String[]{"Border width","Shadow"}:
       style().gradient?new String[]{"Fill color and alpha","Brightness","Fill alpha","Stop position","Gradient direction"}:
       new String[]{"Fill color and alpha","Brightness","Fill alpha"};
  if(!Arrays.asList(choices).contains(activeEasing)||activeTrack().keys.isEmpty()){
   for(String name:choices){
    activeEasing=name;
    if(!activeTrack().keys.isEmpty())break;
   }
  }
  boolean keyed=!activeTrack().keys.isEmpty();
  navigation.setVisibility(keyed?View.VISIBLE:View.GONE);
  if(keyed)navigation.available(neighbor(false)>=0,neighbor(true)>=0);
 }
 long neighbor(boolean next){Long t=next?activeTrack().keys.higherKey(time()):activeTrack().keys.lowerKey(time());return t==null?-1:t;}
 void jump(boolean next){long key=neighbor(next);if(key>=0){a.pausePlayback();a.seek(a.overlay().startMs+key);a.easingControls.selectFill(easingScope(activeEasing),activeTrack(),key);a.renderInspector();}}
 void key(TextView view,FillStyle.Track track){if(view==null)return;((KeyframeButton)view).state(!track.keys.isEmpty(),track.keys.containsKey(time()));}
 void refresh(){
  if(!visible()||navigation==null)return;
  FillStyle f=style();
  if(!borderMode){
   if(wheel==null)return;
   List<String> ids=f.ids(time());
   if(!ids.contains(stopId))stopId=ids.get(0);
   if(!Objects.equals(renderedStop,stopId)){
    renderedStop=stopId;
    for(Runnable render:easingGroups)render.run();
   }
   int c=(int)color().at(time());
   swatch.setBackgroundColor(c);
   String packed=FillColor.hex(c),channels=FillColor.rgba(c);
   if(!hex.hasFocus()&&!packed.contentEquals(hex.getText()))hex.setText(packed);
   if(!rgba.hasFocus()&&!channels.contentEquals(rgba.getText()))rgba.setText(channels);
   key(colorKey,color());
   if(position!=null){
    FillStyle.Stop stop=f.stops.get(stopId);
    position.setProgress((int)Math.round(stop.position.at(time())*1000));
    positionLabel.setText(String.format(Locale.ROOT,"Position · %.1f%%",stop.position.at(time())*100));
    angle.setProgress((int)Math.round(f.angle.at(time())*10));
    angleLabel.setText(String.format(Locale.ROOT,"Direction · %.1f°",f.angle.at(time())));
    activeLabel.setText("Selected stop "+(ids.indexOf(stopId)+1)+" of "+ids.size());
    key(positionKey,stop.position);key(angleKey,f.angle);ramp.invalidate();
   }
   wheel.invalidate();
  }
  for(Runnable update:readers)update.run();
  refreshNavigation();
 }
 void setHsv(float hue,float saturation,float brightness){
  int c=(int)color().rawAt(time());
  float[] hsv=new float[3];Color.colorToHSV(c,hsv);
  if(hue>=0)hsv[0]=hue;
  if(saturation>=0)hsv[1]=saturation;
  if(brightness>=0)hsv[2]=brightness;
  else if(hsv[2]==0)hsv[2]=1;
  color().set(time(),Color.HSVToColor(Color.alpha(c),hsv));
 }
 final class Wheel extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Wheel(){super(a);setFocusable(true);setContentDescription("Hue and saturation wheel. Arrow keys change hue and saturation; use HEX or RGBA for exact input.");}
  @Override protected void onMeasure(int widthSpec,int heightSpec){
   int w=resolveSize(a.dp(190),widthSpec);
   setMeasuredDimension(w,resolveSize(w,heightSpec));
  }
  float radius(){return Math.max(1,Math.min(getWidth(),getHeight())/2f-a.dp(10));}
  private Shader hues,whites;
  private final float[] cursor=new float[3];
  @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
   super.onSizeChanged(w,h,oldW,oldH);
   float x=w/2f,y=h/2f;
   hues=new SweepGradient(x,y,new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED},null);
   whites=new RadialGradient(x,y,radius(),Color.WHITE,0x00ffffff,Shader.TileMode.CLAMP);
  }
  @Override protected void onDraw(Canvas c){
   if(!visible()||borderMode||wheel!=this)return;
   float x=getWidth()/2f,y=getHeight()/2f,r=radius();
   p.setShader(hues);c.drawCircle(x,y,r,p);
   p.setShader(whites);c.drawCircle(x,y,r,p);p.setShader(null);
   Color.colorToHSV((int)color().rawAt(time()),cursor);
   double angle=Math.toRadians(cursor[0]);
   float px=x+(float)Math.cos(angle)*r*cursor[1],py=y+(float)Math.sin(angle)*r*cursor[1];
   p.setStyle(Paint.Style.STROKE);
   p.setStrokeWidth(a.dp(4));p.setColor(Color.BLACK);c.drawCircle(px,py,a.dp(7),p);
   p.setStrokeWidth(a.dp(2));p.setColor(Color.WHITE);c.drawCircle(px,py,a.dp(7),p);
   p.setStyle(Paint.Style.FILL);
  }
  void point(float x,float y){float dx=x-getWidth()/2f,dy=y-getHeight()/2f;float hue=(float)((Math.toDegrees(Math.atan2(dy,dx))+360)%360),sat=Math.min(1,(float)Math.hypot(dx,dy)/radius());live(()->setHsv(hue,sat,-1));}
  @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){if(!visible()||borderMode||Math.hypot(e.getX()-getWidth()/2f,e.getY()-getHeight()/2f)>radius()+a.dp(8)||!a.layerEditable())return false;hex.clearFocus();rgba.clearFocus();begin();getParent().requestDisallowInterceptTouchEvent(true);point(e.getX(),e.getY());return true;}if(e.getActionMasked()==MotionEvent.ACTION_MOVE){point(e.getX(),e.getY());return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL){getParent().requestDisallowInterceptTouchEvent(false);end(e.getActionMasked()==MotionEvent.ACTION_CANCEL);performClick();return true;}return false;}
  @Override public boolean onKeyDown(int key,KeyEvent e){float[] hsv=new float[3];Color.colorToHSV((int)color().rawAt(time()),hsv);if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){commit("Fill hue updated",()->setHsv((hsv[0]+(key==KeyEvent.KEYCODE_DPAD_LEFT?359:1))%360,-1,-1));return true;}if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){commit("Fill saturation updated",()->setHsv(-1,Math.max(0,Math.min(1,hsv[1]+(key==KeyEvent.KEYCODE_DPAD_UP?.01f:-.01f))),-1));return true;}return super.onKeyDown(key,e);}
  @Override public boolean performClick(){super.performClick();return true;}
 }
 final class Ramp extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);boolean moving,scrolling;float down,downY;String target;Ramp(){super(a);setFocusable(true);setContentDescription("Gradient ramp: select and drag a stop. Use Stop position for exact values.");}
  float x(double pos){return a.dp(14)+(getWidth()-a.dp(28))*(float)pos;}
  @Override protected void onDraw(Canvas c){if(!visible()||borderMode)return;List<FillStyle.Stop> stops=style().ordered(time());int[] colors=new int[stops.size()];float[] positions=new float[stops.size()];for(int i=0;i<stops.size();i++){colors[i]=(int)stops.get(i).color.at(time());positions[i]=(float)stops.get(i).position.at(time());}p.setShader(new LinearGradient(x(0),0,x(1),0,colors,positions,Shader.TileMode.CLAMP));c.drawRoundRect(x(0),a.dp(8),x(1),a.dp(36),a.dp(5),a.dp(5),p);p.setShader(null);for(FillStyle.Stop s:stops){p.setColor(s.id.equals(stopId)?EditorActivity.CYAN:EditorActivity.MUTED);c.drawCircle(x(s.position.at(time())),a.dp(48),a.dp(10),p);p.setColor((int)s.color.at(time()));c.drawCircle(x(s.position.at(time())),a.dp(48),a.dp(6),p);}}
  @Override public boolean onTouchEvent(MotionEvent e){
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:{
     if(!visible()||borderMode||ramp!=this||!a.layerEditable())return false;
     List<FillStyle.Stop> stops=style().ordered(time());
     FillStyle.Stop best=stops.get(0);
     down=e.getX();downY=e.getY();moving=false;scrolling=false;
     for(FillStyle.Stop stop:stops)if(Math.abs(x(stop.position.at(time()))-down)<Math.abs(x(best.position.at(time()))-down))best=stop;
     target=best.id;
     return true;
    }
    case MotionEvent.ACTION_MOVE:{
     if(!visible()||borderMode||ramp!=this||scrolling)return true;
     if(!moving){
      float dx=Math.abs(e.getX()-down),dy=Math.abs(e.getY()-downY);
      int slop=ViewConfiguration.get(a).getScaledTouchSlop();
      if(dy>slop&&dx<=1.5f*dy){scrolling=true;return true;}
      if(dx<=slop||dx<=1.5f*dy||!style().ids(time()).contains(target))return true;
      getParent().requestDisallowInterceptTouchEvent(true);
      stopId=target;begin();moving=true;
     }
     double pos=Math.max(0,Math.min(1,(e.getX()-a.dp(14))/Math.max(1f,getWidth()-a.dp(28))));
     live(()->style().stops.get(stopId).position.set(time(),pos));
     return true;
    }
    case MotionEvent.ACTION_UP:
    case MotionEvent.ACTION_CANCEL:{
     boolean accept=e.getActionMasked()==MotionEvent.ACTION_UP&&!scrolling&&visible()&&ramp==this;
     if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
     if(moving)end(!accept);
     else if(accept&&style().ids(time()).contains(target)){
      hex.clearFocus();rgba.clearFocus();stopId=target;refresh();performClick();
     }
     moving=false;target=null;
     return true;
    }
    default:return false;
   }
  }
  @Override public boolean performClick(){super.performClick();return true;}
 }
}
