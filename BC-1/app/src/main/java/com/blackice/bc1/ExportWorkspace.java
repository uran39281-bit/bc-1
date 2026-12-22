package com.blackice.bc1;
import android.app.*;
import android.content.*;
import java.util.concurrent.atomic.AtomicInteger;
import android.widget.*;
import com.blackice.bc1.core.*;
import com.blackice.bc1.editor.*;
/** Native export form backed by the existing foreground exporter and document picker. */
final class ExportWorkspace {
 static void markRange(EditorActivity a, boolean markIn) {
  if (!a.editable()) return;
  a.pausePlayback();
  long duration = a.project.durationMs();
  long time = Math.max(0, Math.min(a.project.playheadMs, duration));
  if (duration < EditProject.MIN_CLIP_MS) { a.tell("Add media before marking a range."); return; }
  long start = markIn ? time : Math.max(0, a.project.loopInMs);
  long end = markIn ? Math.min(duration, a.project.loopOutMs) : time;
  if (markIn && end - start < EditProject.MIN_CLIP_MS) end = duration;
  if (!markIn && end - start < EditProject.MIN_CLIP_MS) start = 0;
  if (!ExportSpan.valid(duration, start, end)) { a.tell("Keep at least 0.10 seconds between In and Out."); return; }
  final long from = start, to = end;
  a.edit("Range " + EditorActivity.clock(from) + " – " + EditorActivity.clock(to), () -> {
   a.project.loopInMs = from; a.project.loopOutMs = to;
  });
 }

 static void show(EditorActivity a){
  if(a.exportFormDialog!=null&&a.exportFormDialog.isShowing())return;
  SharedPreferences prefs=a.getSharedPreferences(ExportService.PREFS,0);
  BlackIceDialog shell=new BlackIceDialog(a,"Export video","Export",a.project.name+" · "+a.project.ratioName()+" · "+EditorActivity.clock(a.project.durationMs()));
  a.exportFormDialog=shell.dialog;
  shell.content.addView(BlackIceDialog.action(a,"Export project (.ice)",false,()->IceExchange.choose(a)));
  add(a,shell.content,a.label("Video file name",14,EditorActivity.TEXT,true),12);
  EditText filename=BlackIceDialog.field(a,"Export filename",a.exportDraftName==null?a.project.name.replaceAll("[^a-zA-Z0-9 ._-]","_")+".mp4":a.exportDraftName);
  add(a,shell.content,filename,8);filename.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){a.exportDraftName=s.toString();}public void afterTextChanged(android.text.Editable e){}});
  LinearLayout columns=a.column();columns.setOrientation(shell.wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);add(a,shell.content,columns,20);
  LinearLayout settings=a.column(),summary=a.column();summary.setPadding(a.dp(16),a.dp(16),a.dp(16),a.dp(16));summary.setBackground(com.blackice.bc1.menu.MenuPalette.surface(a,false));
  settings.addView(a.label("Video settings",18,EditorActivity.TEXT,true));summary.addView(a.label("Output summary",18,EditorActivity.TEXT,true));
  String[] labels={"Dimensions","Video codec","Audio","Estimated size","Staging space","Frame rate","Duration","Engine"};TextView[] values=new TextView[labels.length];
  for(int i=0;i<labels.length;i++){LinearLayout row=a.row();row.setPadding(0,a.dp(12),0,a.dp(12));row.addView(a.label(labels[i],13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));values[i]=a.label("",13,EditorActivity.TEXT,false);values[i].setGravity(android.view.Gravity.END);row.addView(values[i],new LinearLayout.LayoutParams(0,-2,1));summary.addView(row);if(i<labels.length-1){android.view.View rule=new android.view.View(a);rule.setBackgroundColor(com.blackice.bc1.menu.MenuPalette.BORDER);summary.addView(rule,new LinearLayout.LayoutParams(-1,a.dp(1)));}}
  TextView error=a.note("");final Runnable[] refresh={null};EditText bitrate=BlackIceDialog.field(a,"Video bitrate in megabits per second","");bitrate.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
  final boolean[] rendering={false};java.util.List<Runnable> fields=new java.util.ArrayList<>();
  AtomicInteger generation = new AtomicInteger();
  ExportPreflight[] checked = {null};
  boolean hasRange = ExportSpan.valid(a.project.durationMs(), a.project.loopInMs, a.project.loopOutMs);
  if (!hasRange) a.exportRange = false;
  refresh[0] = () -> {
   int ticket = generation.incrementAndGet();
   checked[0] = null;
   for (Runnable field : fields) field.run();
   try {
    ExportPlanner.Plan plan = ExportOptions.plan(a.project,prefs);
    ExportSpan span = ExportSpan.of(a.project.durationMs(),a.exportRange?a.project.loopInMs:-1,a.exportRange?a.project.loopOutMs:-1);
    values[0].setText(plan.width+" × "+plan.height);
    values[1].setText(plan.codec.label);
    values[2].setText("AAC · "+OutputSpec.AUDIO_BITRATE/1000+" kb/s");
    values[3].setText(String.format(java.util.Locale.US,"≈ %.1f MB",plan.estimatedBytes(span.durationMs())/1e6));
    values[4].setText("Checking…");
    values[5].setText(plan.frameRate+" fps");
    values[6].setText(EditorActivity.clock(span.durationMs()));
    values[7].setText("Checking…");
    if (!bitrate.hasFocus()) {
     rendering[0]=true;
     bitrate.setText(String.format(java.util.Locale.US,"%.2f",plan.bitrate/1e6));
     rendering[0]=false;
    }
    error.setText("Checking video and storage…");
    ExportEngine engine = ExportEngine.resolve(prefs.getString(ExportEngine.PREF_KEY,null),a.getPackageName());
    EditProject snapshot = a.project.copy();
    a.io.execute(() -> {
     if (generation.get() != ticket) return;
     try {
      ExportPreflight check = ExportPreflight.inspect(a,snapshot,plan,engine,span);
      long free = ExportPreflight.free(a);
      a.main.post(() -> {
       if (generation.get() != ticket || a.isDestroyed() || !shell.dialog.isShowing()) return;
       checked[0] = check;
       values[4].setText(String.format(java.util.Locale.US,"%.1f MB needed · %.1f MB free",check.required/1e6,free/1e6));
       values[7].setText(check.ice?"ICE Lite":"Media3");
       String message = plan.reduced?plan.describe()+"\n":"";
       if (check.note != null) message += check.note+"\n";
       if (free < check.required) message += String.format(java.util.Locale.US,"Free up %.1f MB before export.",(check.required-free)/1e6);
       else message += "File size is an estimate. Destination space depends on the provider.";
       error.setText(message);
      });
     } catch (Exception ex) {
      a.main.post(() -> {
       if (generation.get() != ticket || a.isDestroyed() || !shell.dialog.isShowing()) return;
       values[4].setText("Unavailable");values[7].setText("Unavailable");
       error.setText(ex.getMessage() == null ? "Unable to prepare video." : ex.getMessage());
      });
     }
    });
   } catch (RuntimeException ex) {
    for (TextView value : values) value.setText("Unavailable");
    error.setText("Encoder settings unavailable: "+ex.getMessage());
   }
  };
  if (hasRange) {
   String marks = "Selected range  "+EditorActivity.clock(a.project.loopInMs)+" – "+EditorActivity.clock(a.project.loopOutMs);
   formChoice(a,settings,"Range",new String[]{"Whole project",marks},()->a.exportRange?1:0,
     i->a.exportRange=i==1,refresh[0],fields);
  } else add(a,settings,a.note("Whole project · To export a section, set a loop range or use I and O."),8);
  formChoice(a,settings,"Quality",new String[]{"Low","Medium","High","Maximum","Custom"},()->prefs.getInt("export-quality",2),i->prefs.edit().putInt("export-quality",i).apply(),refresh[0],fields);
  formChoice(a,settings,"Resolution",ExportPlanner.RESOLUTION_LABELS,()->ExportPlanner.resolutionIndex(prefs.getInt(ExportPlanner.PREF_RESOLUTION,1080)),i->prefs.edit().putInt(ExportPlanner.PREF_RESOLUTION,ExportPlanner.SHORT_EDGES[i]).apply(),refresh[0],fields);
  String[] fps=new String[ExportPlanner.FRAME_RATES.length];for(int i=0;i<fps.length;i++)fps[i]=ExportPlanner.FRAME_RATES[i]+" fps";
  formChoice(a,settings,"Frame rate",fps,()->{for(int i=0;i<fps.length;i++)if(ExportPlanner.FRAME_RATES[i]==prefs.getInt("export-fps",a.project.frameRate))return i;return 0;},i->prefs.edit().putInt("export-fps",ExportPlanner.FRAME_RATES[i]).apply(),refresh[0],fields);
  formChoice(a,settings,"Codec",VideoCodec.Choice.labels(),()->VideoCodec.Choice.parse(prefs.getString(VideoCodec.Choice.PREF_KEY,null)).ordinal(),i->prefs.edit().putString(VideoCodec.Choice.PREF_KEY,VideoCodec.Choice.values()[i].name()).apply(),refresh[0],fields);
  add(a,settings,a.label("Video bitrate",14,EditorActivity.TEXT,true),12);LinearLayout rate=a.row();rate.addView(bitrate,new LinearLayout.LayoutParams(0,a.dp(48),1));TextView suffix=a.note("  Mb/s");rate.addView(suffix);add(a,settings,rate,8);add(a,settings,error,12);
  bitrate.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(rendering[0])return;try{double n=Double.parseDouble(s.toString());if(!Double.isFinite(n)||n<.5||n>150)throw new NumberFormatException();prefs.edit().putInt("export-quality",4).putInt("export-bitrate",(int)Math.round(n*1000000)).apply();refresh[0].run();}catch(NumberFormatException ex){bitrate.setError("Use 0.5–150 Mb/s");}}public void afterTextChanged(android.text.Editable e){}});
  LinearLayout advanced=a.column();
  advanced.setVisibility(android.view.View.GONE);
  TextView more=BlackIceDialog.action(a,"Advanced  ▾",false,()->{});
  more.setOnClickListener(v->{
   boolean open=advanced.getVisibility()!=android.view.View.VISIBLE;
   advanced.setVisibility(open?android.view.View.VISIBLE:android.view.View.GONE);
   more.setText(open?"Advanced  ▴":"Advanced  ▾");
  });
  add(a,settings,more,12);
  add(a,settings,advanced,0);
  formChoice(a,advanced,"Engine",ExportEngine.labels(),
    ()->ExportEngine.resolve(prefs.getString(ExportEngine.PREF_KEY,null),a.getPackageName()).ordinal(),
    i->prefs.edit().putString(ExportEngine.PREF_KEY,ExportEngine.values()[i].name()).apply(),refresh[0],fields);
  add(a,advanced,a.note("The output summary shows the engine that can render this project. Compatible full-project HDR exports use Media3 for SDR conversion."),8);
  columns.addView(settings,shell.wide?new LinearLayout.LayoutParams(0,-2,1.35f):new LinearLayout.LayoutParams(-1,-2));LinearLayout.LayoutParams summaryLp=shell.wide?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);if(shell.wide)summaryLp.leftMargin=a.dp(24);else summaryLp.topMargin=a.dp(16);columns.addView(summary,summaryLp);
  shell.footer("Back",false,shell.dialog::dismiss);TextView choose=shell.footer("Choose destination",true,()->{
   if(a.exportPickerPending||a.exporting())return;String name=filename.getText().toString().trim();if(name.isEmpty()||name.contains("/")||name.contains("\\")||name.chars().anyMatch(n->n<32)){filename.setError("Enter a valid filename");return;}
   try{
    double rateValue=Double.parseDouble(bitrate.getText().toString());
    if(!Double.isFinite(rateValue)||rateValue<.5||rateValue>150){bitrate.setError("Use 0.5–150 Mb/s");return;}
    ExportPreflight check = checked[0];
    if (check == null) { a.tell(error.getText().toString()); return; }
    check.checkSpace(a);
    a.pendingRangeStart = check.span.selected ? check.span.startMs : -1;
    a.pendingRangeEnd = check.span.selected ? check.span.endMs : -1;
    if(!name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4"))name+=".mp4";a.exportDraftName=name;a.exportPickerPending=true;a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("video/mp4").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),EditorActivity.EXPORT);shell.dialog.dismiss();
   }catch(Exception ex){a.exportPickerPending=false;a.tell(ex.getMessage());}
  });choose.setCompoundDrawablesRelativeWithIntrinsicBounds(new V1Icon("Folder",com.blackice.bc1.menu.MenuPalette.BACKGROUND),null,null,null);refresh[0].run();shell.show();
 }
 private static void add(EditorActivity a,LinearLayout parent,android.view.View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(gap);parent.addView(v,lp);}
 private static void formChoice(EditorActivity a,LinearLayout parent,String title,String[] names,java.util.function.IntSupplier read,Choice pick,Runnable refresh,java.util.List<Runnable> fields){LinearLayout row=a.row();row.addView(a.label(title,13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(a.dp(100),-2));TextView button=BlackIceDialog.action(a,names[Math.max(0,Math.min(names.length-1,read.getAsInt()))]+"  ▾",false,()->{});fields.add(()->button.setText(names[Math.max(0,Math.min(names.length-1,read.getAsInt()))]+"  ▾"));button.setContentDescription(title);button.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);button.setOnClickListener(v->BlackIceDialog.choices(a,title,names,read.getAsInt(),i->{pick.pick(i);button.setText(names[i]+"  ▾");refresh.run();}));row.addView(button,new LinearLayout.LayoutParams(0,-2,1));add(a,parent,row,12);}
 static void progress(EditorActivity a){
  SharedPreferences prefs=a.getSharedPreferences(ExportService.PREFS,0);LinearLayout content=a.column();content.setPadding(a.dp(16),a.dp(16),a.dp(16),a.dp(16));TextView status=a.note("");ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);content.addView(status);content.addView(bar);
  LinearLayout actions=a.row();TextView play=a.button("Play Video",v->openResult(a,prefs,false));TextView share=a.button("Share",v->openResult(a,prefs,true));play.setEnabled(false);share.setEnabled(false);actions.addView(play);actions.addView(share);content.addView(actions);
  ScrollView scroll=new ScrollView(a);scroll.addView(content);
  AlertDialog dialog=new com.blackice.bc1.TraceDialogBuilder(a).setTitle("Export progress").setView(scroll).setNegativeButton("Close",null).setPositiveButton("Cancel Export",null).create();android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
  Runnable poll=new Runnable(){public void run(){if(!dialog.isShowing())return;boolean running=prefs.getBoolean("running",false);int percent=prefs.getInt("percent",-1);long elapsed=Math.max(0,((running?System.currentTimeMillis():prefs.getLong("finishedAt",System.currentTimeMillis()))-prefs.getLong("startedAt",System.currentTimeMillis()))/1000);String eta=running&&percent>=5&&percent<99&&elapsed>=20?" • About "+(elapsed*(100-percent)/percent)+" s remaining":"";
   status.setText(prefs.getString("status","Preparing export…")+"\n"+(percent>=0?percent+"% • ":"")+"Elapsed: "+elapsed+" s"+eta+"\nOutput written: "+String.format(java.util.Locale.US,"%.1f MB",prefs.getLong("outputBytes",0)/1e6));bar.setIndeterminate(running&&percent<0);bar.setProgress(Math.max(0,percent));boolean success=!running&&prefs.getBoolean("success",false);play.setEnabled(success);share.setEnabled(success);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(running);
   if(running)handler.postDelayed(this,500);
   else if(success)showSyncResult(a,content,status,prefs);
  }};
  dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->a.startService(new Intent(a,ExportService.class).setAction(ExportService.ACTION_CANCEL)));handler.postDelayed(poll,500);});dialog.setOnDismissListener(d->handler.removeCallbacksAndMessages(null));dialog.show();
 }

 private static void showSyncResult(EditorActivity a,LinearLayout content,TextView status,SharedPreferences prefs){
  String message=prefs.getString("syncStatus","");
  if(!message.isEmpty()&&!status.getText().toString().contains(message))status.append("\n"+message);
  // Bind the marker and the saved document together. Range markers already use the MP4 clock.
  long at=prefs.getLong("syncReviewMs",-1);
  String uri=prefs.getString("uri","");
  if(at<0||uri.isEmpty())return;
  String time=String.format(java.util.Locale.US,"%02d:%02d.%03d",at/60000,(at/1000)%60,at%1000);
  add(a,content,a.button("Review audio at "+time,v->reviewSync(a,uri,at,time)),8);
 }

 private static void reviewSync(EditorActivity a,String uri,long at,String time){
  a.pausePlayback();
  FrameLayout frame=new FrameLayout(a);
  frame.setBackgroundColor(android.graphics.Color.BLACK);
  VideoView video=new VideoView(a);
  video.setContentDescription("Saved video near "+time);
  frame.addView(video,new FrameLayout.LayoutParams(-2,-2,android.view.Gravity.CENTER));
  TextView error=a.note("Cannot preview this file here. Try Play Video.");
  error.setGravity(android.view.Gravity.CENTER);
  error.setVisibility(android.view.View.GONE);
  frame.addView(error,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.CENTER));
  LinearLayout body=a.column();
  int height=Math.max(100,Math.min(440,a.getResources().getConfiguration().screenHeightDp/2));
  body.addView(frame,new LinearLayout.LayoutParams(-1,a.dp(height)));
  AlertDialog dialog=new TraceDialogBuilder(a).setTitle("Audio sync • "+time).setView(body)
    .setNegativeButton("Close",null).setPositiveButton("Replay",null).create();
  Runnable unavailable=()->{
   if(!dialog.isShowing())return;
   video.setVisibility(android.view.View.GONE);
   error.setVisibility(android.view.View.VISIBLE);
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
  };
  MediaController controls=new MediaController(a);
  video.setMediaController(controls);
  video.setOnErrorListener((player,what,extra)->{unavailable.run();return true;});
  video.setOnPreparedListener(player->{
   if(!dialog.isShowing())return;
   Runnable replay=()->{
    try{
     player.seekTo(Math.max(0L,at-1000L),android.media.MediaPlayer.SEEK_CLOSEST);
     video.start();
    }catch(IllegalStateException ex){unavailable.run();}
   };
   Button button=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
   button.setOnClickListener(v->replay.run());
   button.setEnabled(true);
   replay.run();
  });
  dialog.setOnDismissListener(d->{controls.hide();video.suspend();});
  dialog.show();
  dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
  try{video.setVideoURI(android.net.Uri.parse(uri));}
  catch(SecurityException|IllegalArgumentException ex){unavailable.run();}
 }
 private static void openResult(EditorActivity a,SharedPreferences prefs,boolean share){String uri=prefs.getString("uri","");if(uri.isEmpty())return;android.net.Uri file=android.net.Uri.parse(uri);Intent intent=share?new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,file):new Intent(Intent.ACTION_VIEW).setDataAndType(file,"video/mp4");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{a.startActivity(share?Intent.createChooser(intent,"Share exported video"):intent);}catch(ActivityNotFoundException e){a.tell("No application can open this video.");}}
 interface Choice{void pick(int i);}
 static void choice(EditorActivity a,LinearLayout parent,String title,String[] names,int index,Choice action){TextView button=a.button(title+": "+names[Math.max(0,Math.min(index,names.length-1))],v->{});button.setOnClickListener(v->new com.blackice.bc1.TraceDialogBuilder(a).setTitle(title).setItems(names,(d,i)->{action.pick(i);button.setText(title+": "+names[i]);}).show());parent.addView(button);}
}
