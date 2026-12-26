package com.blackice.bc1;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import com.blackice.bc1.menu.MenuPalette;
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
  if(a.exportFormDialog!=null && a.exportFormDialog.isShowing())return;
  SharedPreferences prefs=a.getSharedPreferences(ExportService.PREFS,0);
  BlackIceDialog shell=new BlackIceDialog(a,"Export","Export",a.project.name+" · "+a.project.ratioName()+" · "+EditorActivity.clock(a.project.durationMs()));
  a.exportFormDialog=shell.dialog;
  shell.footer.setOrientation(LinearLayout.VERTICAL);
  shell.footer.setPadding(0,a.dp(6),0,0);
  LinearLayout sizeRow=BlackIceDialog.row(a);
  TextView estimate=a.label("Checking…",14,EditorActivity.TEXT,true);
  estimate.setGravity(Gravity.END);
  sizeRow.addView(a.label("Estimated size",14,EditorActivity.TEXT,true));
  sizeRow.addView(estimate,new LinearLayout.LayoutParams(0,-2,1));
  add(a,shell.footer,sizeRow,0);

  LinearLayout tabs=BlackIceDialog.row(a);
  TextView videoTab=BlackIceDialog.action(a,"Video",false,()->{});
  TextView projectTab=BlackIceDialog.action(a,"Project (.ice)",false,()->{});
  tabs.addView(videoTab,new LinearLayout.LayoutParams(0,-2,1));
  tabs.addView(projectTab,new LinearLayout.LayoutParams(0,-2,1));
  add(a,shell.content,tabs,0);

  EditText filename=BlackIceDialog.field(a,"Export filename",a.exportDraftName==null?
      ExportNames.initial(a.project.name,false):a.exportDraftName);
  EditText archive=BlackIceDialog.field(a,"Project filename",a.iceDraftName==null?
      ExportNames.initial(a.project.name,true):a.iceDraftName);
  filename.addTextChangedListener(watcher(value->a.exportDraftName=value));
  archive.addTextChangedListener(watcher(value->a.iceDraftName=value));
  LinearLayout nameRow=BlackIceDialog.row(a);
  nameRow.addView(a.label("File name",13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(a.dp(96),-2));
  nameRow.addView(filename,new LinearLayout.LayoutParams(0,-2,1));
  nameRow.addView(archive,new LinearLayout.LayoutParams(0,-2,1));
  add(a,shell.content,nameRow,8);

  Uri folder=ExportDestination.saved(a);
  LinearLayout destination=BlackIceDialog.row(a);
  destination.addView(a.label("Destination",13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(a.dp(96),-2));
  TextView location=a.label(folder==null?"Ask each time":"Selected folder",13,EditorActivity.TEXT,false);
  location.setMaxLines(2);
  location.setEllipsize(android.text.TextUtils.TruncateAt.END);
  destination.addView(location,new LinearLayout.LayoutParams(0,-2,1));
  TextView change=BlackIceDialog.action(a,folder==null?"Choose":"Change",false,()->ExportDestination.pick(a,folder));
  change.setContentDescription("Change destination");
  destination.addView(change);
  add(a,shell.content,destination,8);
  if(folder!=null)a.io.execute(()->{
   String name=ExportDestination.label(a,folder);
   a.main.post(()->{if(shell.dialog.isShowing())location.setText(name);});
  });

  LinearLayout video=a.column(),project=a.column(),advanced=a.column();
  add(a,shell.content,video,0);
  add(a,shell.content,project,0);
  add(a,project,a.note("Includes all Project Media, even unused files. Shared exports open for anyone. Choose Private export for confidential work. Size is shown before compression."),12);
  LinearLayout columns=a.column();
  columns.setOrientation(shell.wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
  LinearLayout settings=a.column(),summary=a.column();
  summary.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));
  summary.setBackground(MenuPalette.surface(a,false));
  summary.addView(a.label("Output summary",15,EditorActivity.TEXT,true));
  String[] labels={"Dimensions","Video codec","Audio","Estimated size","Staging space","Frame rate","Duration","Engine"};TextView[] values=new TextView[labels.length];
  for(int i=0;i<labels.length;i++){LinearLayout row=a.row();row.setPadding(0,a.dp(6),0,a.dp(6));row.addView(a.label(labels[i],13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));values[i]=a.label("",13,EditorActivity.TEXT,false);values[i].setGravity(android.view.Gravity.END);row.addView(values[i],new LinearLayout.LayoutParams(0,-2,1));summary.addView(row);if(i<labels.length-1){android.view.View rule=new android.view.View(a);rule.setBackgroundColor(com.blackice.bc1.menu.MenuPalette.BORDER);summary.addView(rule,new LinearLayout.LayoutParams(-1,a.dp(1)));}}
  TextView error=a.note("");final Runnable[] refresh={null};EditText bitrate=BlackIceDialog.field(a,"Video bitrate in megabits per second","");bitrate.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
  final boolean[] rendering={false};java.util.List<Runnable> fields=new java.util.ArrayList<>();
  AtomicInteger generation = new AtomicInteger();
  ExportPreflight[] checked = {null};
  boolean hasRange = ExportSpan.valid(a.project.durationMs(), a.project.loopInMs, a.project.loopOutMs);
  if (!hasRange) a.exportRange = false;
  TextView export=BlackIceDialog.action(a,"Export",true,()->{});
  add(a,shell.footer,export,8);
  TextView more=BlackIceDialog.action(a,"Advanced  ▾",false,()->{});
  Runnable expand=()->{
   advanced.setVisibility(a.exportAdvanced?View.VISIBLE:View.GONE);
   more.setText(a.exportAdvanced?"Advanced  ▴":"Advanced  ▾");
   more.setContentDescription(a.exportAdvanced?"Collapse advanced settings":"Expand advanced settings");
  };
  more.setOnClickListener(v->{a.exportAdvanced=!a.exportAdvanced;expand.run();});
  expand.run();
  refresh[0] = () -> {
   int ticket = generation.incrementAndGet();
   checked[0] = null;
   boolean ice=a.exportProjectTab;
   videoTab.setSelected(!ice);projectTab.setSelected(ice);
   video.setVisibility(ice?View.GONE:View.VISIBLE);
   project.setVisibility(ice?View.VISIBLE:View.GONE);
   filename.setVisibility(ice?View.GONE:View.VISIBLE);
   archive.setVisibility(ice?View.VISIBLE:View.GONE);
   export.setContentDescription(ice?"Export project":"Export video");
   if(ice){
    estimate.setText("Checking…");
    EditProject snapshot=a.project.copy();
    a.io.execute(()->{
     if(generation.get()!=ticket)return;
     long size;
     try {size=ProjectBundle.estimateBytes(a,snapshot);} catch(Exception ignored){size=-1;}
     String text=size<0?"Unknown":formatSize(size);
     a.main.post(()->{if(generation.get()==ticket && shell.dialog.isShowing())estimate.setText(text);});
    });
    return;
   }
   for (Runnable field : fields) field.run();
   try {
    ExportPlanner.Plan plan = ExportOptions.plan(a.project,prefs);
    ExportSpan span = ExportSpan.of(a.project.durationMs(),a.exportRange?a.project.loopInMs:-1,a.exportRange?a.project.loopOutMs:-1);
    values[0].setText(plan.width+" × "+plan.height);
    values[1].setText(plan.codec.label);
    values[2].setText("AAC · "+OutputSpec.AUDIO_BITRATE/1000+" kb/s");
    estimate.setText(formatSize(plan.estimatedBytes(span.durationMs())));
    values[3].setText(estimate.getText());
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
       else if (message.isEmpty()) message = "Destination space depends on the provider.";
       message=message.trim();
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
    estimate.setText("Unavailable");
    for (TextView value : values) value.setText("Unavailable");
    error.setText("Encoder settings unavailable: "+ex.getMessage());
   }
  };
  videoTab.setOnClickListener(v->{if(a.exportProjectTab && !a.exportCreating){a.exportProjectTab=false;refresh[0].run();}});
  projectTab.setOnClickListener(v->{if(!a.exportProjectTab && !a.exportCreating){a.exportProjectTab=true;refresh[0].run();}});
  if (hasRange) {
   String marks = "Selected range  "+EditorActivity.clock(a.project.loopInMs)+" – "+EditorActivity.clock(a.project.loopOutMs);
   formChoice(a,settings,"Range",new String[]{"Whole project",marks},()->a.exportRange?1:0,
     i->a.exportRange=i==1,refresh[0],fields);
  } else {
   add(a,settings,a.label("Whole project",13,EditorActivity.TEXT,true),8);
   add(a,advanced,a.note("To export a section, set a loop range or use I and O."),8);
  }
  formChoice(a,settings,"Resolution",ExportPlanner.RESOLUTION_LABELS,()->ExportPlanner.resolutionIndex(prefs.getInt(ExportPlanner.PREF_RESOLUTION,1080)),i->prefs.edit().putInt(ExportPlanner.PREF_RESOLUTION,ExportPlanner.SHORT_EDGES[i]).apply(),refresh[0],fields);
  String[] fps=new String[ExportPlanner.FRAME_RATES.length];for(int i=0;i<fps.length;i++)fps[i]=ExportPlanner.FRAME_RATES[i]+" fps";
  formChoice(a,settings,"Frame rate",fps,()->{for(int i=0;i<fps.length;i++)if(ExportPlanner.FRAME_RATES[i]==prefs.getInt("export-fps",a.project.frameRate))return i;return 0;},i->prefs.edit().putInt("export-fps",ExportPlanner.FRAME_RATES[i]).apply(),refresh[0],fields);
  formChoice(a,settings,"Quality",new String[]{"Low","Medium","High","Maximum","Custom"},()->prefs.getInt("export-quality",2),i->prefs.edit().putInt("export-quality",i).apply(),refresh[0],fields);
  add(a,settings,more,8);
  add(a,video,settings,0);
  add(a,video,error,8);
  add(a,video,advanced,0);
  LinearLayout details=a.column();
  formChoice(a,details,"Codec",VideoCodec.Choice.labels(),()->VideoCodec.Choice.parse(prefs.getString(VideoCodec.Choice.PREF_KEY,null)).ordinal(),i->prefs.edit().putString(VideoCodec.Choice.PREF_KEY,VideoCodec.Choice.values()[i].name()).apply(),refresh[0],fields);
  add(a,details,a.label("Video bitrate",14,EditorActivity.TEXT,true),8);LinearLayout rate=a.row();rate.addView(bitrate,new LinearLayout.LayoutParams(0,a.dp(48),1));TextView suffix=a.note("  Mb/s");rate.addView(suffix);add(a,details,rate,8);
  bitrate.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(rendering[0])return;try{double n=Double.parseDouble(s.toString());if(!Double.isFinite(n)||n<.5||n>150)throw new NumberFormatException();bitrate.setError(null);prefs.edit().putInt("export-quality",4).putInt("export-bitrate",(int)Math.round(n*1000000)).apply();refresh[0].run();}catch(NumberFormatException ex){bitrate.setError("Use 0.5–150 Mb/s");}}public void afterTextChanged(android.text.Editable e){}});
  formChoice(a,details,"Engine",ExportEngine.labels(),
    ()->ExportEngine.resolve(prefs.getString(ExportEngine.PREF_KEY,null),a.getPackageName()).ordinal(),
    i->prefs.edit().putString(ExportEngine.PREF_KEY,ExportEngine.values()[i].name()).apply(),refresh[0],fields);
  add(a,details,a.note("The output summary shows the engine that can render this project. Compatible full-project HDR exports use Media3 for SDR conversion."),8);
  columns.addView(details,shell.wide?new LinearLayout.LayoutParams(0,-2,1.35f):new LinearLayout.LayoutParams(-1,-2));LinearLayout.LayoutParams summaryLp=shell.wide?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);if(shell.wide)summaryLp.leftMargin=a.dp(24);else summaryLp.topMargin=a.dp(16);columns.addView(summary,summaryLp);
  add(a,advanced,columns,0);
  if(folder!=null){
   Runnable ask=()->{
    if(a.exportCreating)return;
    ExportDestination.askEachTime(a);
    shell.dialog.dismiss();
    show(a);
   };
   add(a,advanced,BlackIceDialog.action(a,"Choose a file each time",false,ask),8);
   add(a,project,BlackIceDialog.action(a,"Choose a file each time",false,ask),8);
  }
  export.setOnClickListener(v->{
   if(a.exportPickerPending||a.exportCreating||a.exporting())return;
   boolean ice=a.exportProjectTab;
   EditText input=ice?archive:filename;
   String name;
   try { name=ExportNames.complete(input.getText().toString(),ice); }
   catch(IllegalArgumentException ex){input.setError(ex.getMessage());input.requestFocus();return;}
   if(ice){a.iceDraftName=name;IceExchange.choose(a,name,folder);return;}
   try{
    double rateValue=Double.parseDouble(bitrate.getText().toString());
    if(!Double.isFinite(rateValue)||rateValue<.5||rateValue>150)throw new NumberFormatException();
   }catch(NumberFormatException invalid){
    a.exportAdvanced=true;expand.run();bitrate.requestFocus();bitrate.setError("Use 0.5–150 Mb/s");return;
   }
   ExportPreflight check = checked[0];
   if (check == null) { a.tell(error.getText().toString()); return; }
   try{
    check.checkSpace(a);
    a.pendingRangeStart = check.span.selected ? check.span.startMs : -1;
    a.pendingRangeEnd = check.span.selected ? check.span.endMs : -1;
    a.exportDraftName=name;
    ExportDestination.create(a,name,folder,false);
   }catch(Exception ex){error.setText(ex.getMessage());}
  });
  refresh[0].run();shell.show();
 }

 private static String formatSize(long bytes){
  if(bytes < 1_000_000)return String.format(java.util.Locale.US,"≈ %.1f KB",bytes/1e3);
  return String.format(java.util.Locale.US,"≈ %.1f MB",bytes/1e6);
 }
 private static android.text.TextWatcher watcher(java.util.function.Consumer<String> edit){
  return new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void onTextChanged(CharSequence s,int start,int before,int count){edit.accept(s.toString());}
   public void afterTextChanged(android.text.Editable e){}
  };
 }
 private static void add(EditorActivity a,LinearLayout parent,android.view.View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(gap);parent.addView(v,lp);}
 private static void formChoice(EditorActivity a,LinearLayout parent,String title,String[] names,java.util.function.IntSupplier read,Choice pick,Runnable refresh,java.util.List<Runnable> fields){LinearLayout row=BlackIceDialog.row(a);row.addView(a.label(title,13,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(a.dp(96),-2));TextView button=BlackIceDialog.action(a,names[Math.max(0,Math.min(names.length-1,read.getAsInt()))]+"  ▾",false,()->{});fields.add(()->button.setText(names[Math.max(0,Math.min(names.length-1,read.getAsInt()))]+"  ▾"));button.setContentDescription(title);button.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);button.setOnClickListener(v->BlackIceDialog.choices(a,title,names,read.getAsInt(),i->{pick.pick(i);button.setText(names[i]+"  ▾");refresh.run();}));row.addView(button,new LinearLayout.LayoutParams(0,-2,1));add(a,parent,row,8);}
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
