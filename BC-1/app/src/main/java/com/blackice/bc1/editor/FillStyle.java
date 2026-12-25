package com.blackice.bc1.editor;

import java.util.*;
import org.json.*;

/** Non-destructive fill animation in overlay-local milliseconds. Stop membership uses hold keys;
 * scalar/color tracks interpolate only within the same stable stop identity. */
public final class FillStyle {
 public static final int MAX_STOPS=16,MAX_KEYS=200;
 public boolean gradient;
 public final Track solid=new Track(0xFFFFFFFF,true),angle=new Track(0,false);
 // A base of -1 inherits the legacy overlay value. Never author -1 as a key.
 public final Track borderWidth=new Track(-1,false),shadow=new Track(-1,false);
 public final LinkedHashMap<String,Stop> stops=new LinkedHashMap<>();
 public final List<String> active=new ArrayList<>();
 public final TreeMap<Long,List<String>> structures=new TreeMap<>();
 public static final class Track {
  public double base;public final boolean color;public final TreeMap<Long,Double> keys=new TreeMap<>();
  public static final class Interval {public String id;public int easing;public float x1,y1,x2=1,y2=1;Interval(String id,int easing){this.id=id;this.easing=easing;}
   Interval copy(){Interval c=new Interval(id,easing);c.x1=x1;c.y1=y1;c.x2=x2;c.y2=y2;return c;}
   public double progress(double u){if(easing>=0)return Motion.progress(u,easing);Motion.Key k=new Motion.Key(0,0);k.easingToNext=-1;k.x1=x1;k.y1=y1;k.x2=x2;k.y2=y2;return Motion.ease((float)u,k);}}
  public final TreeMap<Long,Interval> intervals=new TreeMap<>();
  public Interval interval(long time){if(!keys.containsKey(time))return null;Interval value=intervals.get(time);return value!=null?value:new Interval("fill-"+time,0);}
  public void ease(long time,int preset){if(preset<0||preset>3||!keys.containsKey(time)||keys.higherKey(time)==null)throw new IllegalArgumentException("Select a starting fill key with a next key.");intervals.computeIfAbsent(time,t->new Interval("fill-"+t,0)).easing=preset;}
  public void curve(long time,float x1,float y1,float x2,float y2){if(!keys.containsKey(time)||keys.higherKey(time)==null)throw new IllegalArgumentException("Select a starting fill key with a next key.");for(float v:new float[]{x1,y1,x2,y2})if(!Float.isFinite(v)||v<0||v>1)throw new IllegalArgumentException("Invalid curve handles");Interval k=intervals.computeIfAbsent(time,t->new Interval("fill-"+t,0));k.easing=-1;k.x1=x1;k.y1=y1;k.x2=x2;k.y2=y2;}
  public void copyFrom(Track source){if(color){brightness.copyFrom(source.brightness);alpha.copyFrom(source.alpha);}base=source.base;keys.clear();intervals.clear();keys.putAll(source.keys);for(long time:keys.keySet()){Interval k=source.interval(time);intervals.put(time,k.copy());}}
  // Optional per-color channels preserve old RGBA interpolation until explicitly edited.
  public final Track brightness,alpha;
  public Track(double value,boolean color){
   base=value;this.color=color;
   brightness=color?new Track(-1,false):null;
   alpha=color?new Track(-1,false):null;
  }
  public boolean assigned(){return color||base>=0||!keys.isEmpty();}
  public double resolved(long time,double fallback){return assigned()?at(time):fallback;}
  public double at(long time){
   double raw=rawAt(time);
   if(!color||(!brightness.assigned()&&!alpha.assigned()))return raw;
   return FillColor.adjust((int)raw,brightness.at(time),alpha.at(time));
  }
  /** Explicit input also updates existing keyed channels at this time only. */
  public void setColor(long time,int value,boolean includeAlpha){
   if(!color)throw new IllegalArgumentException("Expected a fill color.");
   if(!includeAlpha)value=(value&0xffffff)|((int)rawAt(time)&0xff000000);
   set(time,value);
   if(brightness.assigned())brightness.set(time,FillColor.brightness(value));
   if(includeAlpha&&alpha.assigned())alpha.set(time,(value>>>24)/255d);
  }
  public double rawAt(long time){if(keys.isEmpty())return base;Map.Entry<Long,Double> lo=keys.floorEntry(time),hi=keys.ceilingEntry(time);if(lo==null)return keys.firstEntry().getValue();if(hi==null||hi.getKey().equals(lo.getKey()))return lo.getValue();double t=(time-lo.getKey())/(double)(hi.getKey()-lo.getKey());t=interval(lo.getKey()).progress(t);return color?mix((int)(double)lo.getValue(),(int)(double)hi.getValue(),t):lo.getValue()+(hi.getValue()-lo.getValue())*t;}
  public void set(long time,double value){if(!Double.isFinite(value))throw new IllegalArgumentException("Use a finite fill value");if(keys.isEmpty())base=value;else{if(!keys.containsKey(time)&&keys.size()>=MAX_KEYS)throw new IllegalArgumentException("At most 200 fill keys per property");if(!keys.containsKey(time))intervals.put(time,new Interval(UUID.randomUUID().toString(),0));keys.put(time,value);}}
  public void toggle(long time){double value=rawAt(time);if(keys.containsKey(time)){keys.remove(time);intervals.remove(time);if(keys.isEmpty())base=value;}else{if(keys.size()>=MAX_KEYS)throw new IllegalArgumentException("At most 200 fill keys per property");keys.put(time,value);intervals.put(time,new Interval(UUID.randomUUID().toString(),0));}}
  public void split(long time){TreeMap<Long,Double> shifted=new TreeMap<>();TreeMap<Long,Interval> moved=new TreeMap<>();for(Map.Entry<Long,Double> key:keys.entrySet()){shifted.put(key.getKey()-time,key.getValue());Interval k=interval(key.getKey());moved.put(key.getKey()-time,k.copy());}keys.clear();keys.putAll(shifted);intervals.clear();intervals.putAll(moved);}
  JSONObject json()throws JSONException{JSONArray list=new JSONArray();for(Map.Entry<Long,Double> k:keys.entrySet())list.put(new JSONArray().put(k.getKey()).put(k.getValue()).put(interval(k.getKey()).id).put(interval(k.getKey()).easing).put(interval(k.getKey()).x1).put(interval(k.getKey()).y1).put(interval(k.getKey()).x2).put(interval(k.getKey()).y2));JSONObject out=new JSONObject().put("base",base).put("keys",list);
   if(color&&brightness.assigned())out.put("brightness",brightness.json());
   if(color&&alpha.assigned())out.put("alpha",alpha.json());
   return out;}
  void read(JSONObject j)throws JSONException{if(j==null)return;if(color){if(j.has("brightness"))brightness.read(j.getJSONObject("brightness"));if(j.has("alpha"))alpha.read(j.getJSONObject("alpha"));}base=j.getDouble("base");JSONArray array=j.optJSONArray("keys");if(array!=null)for(int i=0;i<array.length();i++){JSONArray k=array.getJSONArray(i);long time=k.getLong(0);if(keys.containsKey(time))throw new JSONException("Duplicate fill key");keys.put(time,k.getDouble(1));Interval meta=new Interval(k.optString(2,"fill-"+time),k.optInt(3,0));meta.x1=(float)k.optDouble(4,0);meta.y1=(float)k.optDouble(5,0);meta.x2=(float)k.optDouble(6,1);meta.y2=(float)k.optDouble(7,1);intervals.put(time,meta);}}
  void validateOptional(){
   if(base!=-1&&!(base>=0&&base<=1))throw new IllegalArgumentException("Invalid style value");
   validate(-1,1);
   for(double v:keys.values())if(v<0)throw new IllegalArgumentException("Invalid style key");
  }
  void validate(double min,double max){if(color){brightness.validateOptional();alpha.validateOptional();}if(!valid(base,min,max)||keys.size()>MAX_KEYS)throw new IllegalArgumentException("Invalid fill track");Set<String> ids=new HashSet<>();for(Map.Entry<Long,Double> k:keys.entrySet()){Interval meta=interval(k.getKey());if(!valid(k.getValue(),min,max)||meta.id==null||meta.id.isEmpty()||!ids.add(meta.id)||meta.easing< -1||meta.easing>3||!unit(meta.x1)||!unit(meta.y1)||!unit(meta.x2)||!unit(meta.y2))throw new IllegalArgumentException("Invalid fill key");}}
  boolean unit(float n){return Float.isFinite(n)&&n>=0&&n<=1;}
  boolean valid(double n,double min,double max){return Double.isFinite(n)&&n>=min&&n<=max&&(!color||n==Math.rint(n));}
 }
 public static final class Stop {
  public final String id;public final Track position,color;
  public Stop(String id,double position,int color){this.id=id;this.position=new Track(position,false);this.color=new Track(color,true);}
 }
 public FillStyle(int color){solid.base=color;Stop a=new Stop(UUID.randomUUID().toString(),0,color),b=new Stop(UUID.randomUUID().toString(),1,0xFF40BFFF);stops.put(a.id,a);stops.put(b.id,b);active.add(a.id);active.add(b.id);}
 private FillStyle(){}
 public List<String> ids(long time){if(structures.isEmpty())return new ArrayList<>(active);Map.Entry<Long,List<String>> e=structures.floorEntry(time);return new ArrayList<>((e==null?structures.firstEntry():e).getValue());}
 public List<Stop> ordered(long time){List<Stop> result=new ArrayList<>();for(String id:ids(time))result.add(stops.get(id));result.sort(Comparator.comparingDouble((Stop s)->s.position.at(time)).thenComparing(s->s.id));return result;}
 public boolean animated(){return !borderWidth.keys.isEmpty()||!shadow.keys.isEmpty()||fillAnimated();}
 private static boolean colorAnimated(Track track){
  return !track.keys.isEmpty()||!track.alpha.keys.isEmpty()||!track.brightness.keys.isEmpty();
 }
 // Only fill animation turns stop membership changes into hold keys.
 private boolean fillAnimated(){
  if(!structures.isEmpty()||!angle.keys.isEmpty()||colorAnimated(solid))return true;
  for(Stop stop:stops.values())if(!stop.position.keys.isEmpty()||colorAnimated(stop.color))return true;
  return false;
 }
 private void membership(long time,List<String> value){if(fillAnimated()){if(structures.isEmpty())structures.put(0L,new ArrayList<>(active));if(!structures.containsKey(time)&&structures.size()>=MAX_KEYS)throw new IllegalArgumentException("At most 200 stop-structure keys");structures.put(time,new ArrayList<>(value));}else{active.clear();active.addAll(value);}}
 public String add(long time,double position,int color){List<String> ids=ids(time);if(ids.size()>=MAX_STOPS||stops.size()>=128)throw new IllegalArgumentException("At most 16 visible stops and 128 retained stop identities");Stop s=new Stop(UUID.randomUUID().toString(),position,color);stops.put(s.id,s);ids.add(s.id);membership(time,ids);return s.id;}
 public void remove(long time,String id){List<String> ids=ids(time);if(ids.size()<=2)throw new IllegalArgumentException("Keep at least two gradient stops");if(!ids.remove(id))return;membership(time,ids);}
 public List<Track> tracks(){List<Track> all=new ArrayList<>();Collections.addAll(all,solid,solid.brightness,solid.alpha,angle,borderWidth,shadow);
  for(Stop s:stops.values())Collections.addAll(all,s.color,s.color.brightness,s.color.alpha,s.position);return all;}
 public long neighbor(long time,boolean next,long tolerance){long best=-1;TreeSet<Long> times=new TreeSet<>(structures.keySet());for(Track t:tracks())times.addAll(t.keys.keySet());for(long k:times)if(Math.abs(k-time)>tolerance&&(next?k>time:k<time)&&(best<0||(next?k<best:k>best)))best=k;return best;}
 public void split(long time){List<String> ids=ids(time);TreeMap<Long,List<String>> shifted=new TreeMap<>();if(!structures.isEmpty()){shifted.put(0L,ids);for(Map.Entry<Long,List<String>> k:structures.tailMap(time,false).entrySet())shifted.put(k.getKey()-time,new ArrayList<>(k.getValue()));}structures.clear();structures.putAll(shifted);for(Track t:tracks())t.split(time);}
 public void validate(){borderWidth.validateOptional();shadow.validateOptional();solid.validate(Integer.MIN_VALUE,Integer.MAX_VALUE);angle.validate(-360000,360000);if(stops.size()<2||stops.size()>128||structures.size()>MAX_KEYS)throw new IllegalArgumentException("Invalid gradient");checkIds(active);for(Map.Entry<Long,List<String>> e:structures.entrySet()){if(e.getKey()<0)throw new IllegalArgumentException("Invalid stop timing");checkIds(e.getValue());}for(Stop s:stops.values()){if(s.id.isEmpty()||s.id.length()>80)throw new IllegalArgumentException("Invalid stop identity");s.color.validate(Integer.MIN_VALUE,Integer.MAX_VALUE);s.position.validate(0,1);}}
 private void checkIds(List<String> ids){if(ids.size()<2||ids.size()>MAX_STOPS||new HashSet<>(ids).size()!=ids.size()||!stops.keySet().containsAll(ids))throw new IllegalArgumentException("Invalid gradient stop membership");}
 public JSONObject json()throws JSONException{JSONArray array=new JSONArray(),structuresJson=new JSONArray();for(Stop s:stops.values())array.put(new JSONObject().put("id",s.id).put("position",s.position.json()).put("color",s.color.json()));for(Map.Entry<Long,List<String>> e:structures.entrySet())structuresJson.put(new JSONObject().put("time",e.getKey()).put("ids",new JSONArray(e.getValue())));JSONObject out=new JSONObject().put("gradient",gradient).put("solid",solid.json()).put("angle",angle.json()).put("stops",array).put("active",new JSONArray(active)).put("structures",structuresJson);
  if(borderWidth.assigned())out.put("borderWidth",borderWidth.json());
  if(shadow.assigned())out.put("shadow",shadow.json());
  return out;
 }
 public static FillStyle read(JSONObject j)throws JSONException{if(j==null)return null;FillStyle f=new FillStyle();f.gradient=j.optBoolean("gradient");if(j.has("borderWidth"))f.borderWidth.read(j.getJSONObject("borderWidth"));if(j.has("shadow"))f.shadow.read(j.getJSONObject("shadow"));f.solid.read(j.getJSONObject("solid"));f.angle.read(j.getJSONObject("angle"));JSONArray stops=j.getJSONArray("stops");if(stops.length()>128)throw new JSONException("Too many fill stops");for(int i=0;i<stops.length();i++){JSONObject v=stops.getJSONObject(i);Stop s=new Stop(v.getString("id"),0,0);s.position.read(v.getJSONObject("position"));s.color.read(v.getJSONObject("color"));if(f.stops.put(s.id,s)!=null)throw new JSONException("Duplicate stop identity");}JSONArray active=j.getJSONArray("active");for(int i=0;i<active.length();i++)f.active.add(active.getString(i));JSONArray structures=j.optJSONArray("structures");if(structures!=null)for(int i=0;i<structures.length();i++){JSONObject v=structures.getJSONObject(i);List<String> ids=new ArrayList<>();JSONArray a=v.getJSONArray("ids");for(int n=0;n<a.length();n++)ids.add(a.getString(n));if(f.structures.put(v.getLong("time"),ids)!=null)throw new JSONException("Duplicate structure key");}f.validate();return f;}
 public FillStyle copy(){FillStyle f=new FillStyle();f.gradient=gradient;f.borderWidth.copyFrom(borderWidth);f.shadow.copyFrom(shadow);f.solid.copyFrom(solid);f.angle.copyFrom(angle);for(Stop s:stops.values()){Stop n=new Stop(s.id,s.position.base,(int)s.color.base);n.position.copyFrom(s.position);n.color.copyFrom(s.color);f.stops.put(n.id,n);}f.active.addAll(active);for(Map.Entry<Long,List<String>> e:structures.entrySet())f.structures.put(e.getKey(),new ArrayList<>(e.getValue()));return f;}
 public static int mix(int a,int b,double t){int result=0;for(int shift:new int[]{0,8,16,24})result|=((int)Math.round(((a>>>shift)&255)*(1-t)+((b>>>shift)&255)*t))<<shift;return result;}
}
