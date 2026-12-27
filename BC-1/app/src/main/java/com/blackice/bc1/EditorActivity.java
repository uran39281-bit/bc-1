package com.blackice.bc1;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.effect.SingleInputVideoGraph;
import androidx.media3.transformer.CompositionPlayer;
import androidx.media3.exoplayer.ExoPlayer;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.EngineSettings;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Black Ice V1 workspace, now backed by a persistent, non-destructive video timeline. */
@androidx.annotation.OptIn(markerClass = {androidx.media3.common.util.UnstableApi.class, androidx.media3.common.util.ExperimentalApi.class})
public final class EditorActivity extends Activity {
    static final int BG=BlackIceTheme.BACKGROUND,PANEL=BlackIceTheme.PRIMARY,CARD=BlackIceTheme.SECONDARY,CYAN=BlackIceTheme.ACCENT,TEXT=BlackIceTheme.TEXT,MUTED=BlackIceTheme.MUTED;
    ProjectSession projectSession;TextView saveState;boolean leavingAfterSave;String shownSaveFailure,shownRecoveryWarning,lastSaveLabel;
    boolean safeGuides,frameCounter;
    boolean dirty,reducedMotion,favoritesOnly,mediaList,fullscreenPreview; float monitorVolume=1f; LinearLayout timelineTools; int mediaSort,customTimelineHeight; long editRevision;
    final java.util.Set<String> favoriteMedia=new java.util.HashSet<>();
    public static final String PREFS="bc1-editor";
    static final int IMPORT=701,MUSIC=702,OVERLAY=703,EXPORT=704,REPLACE=705,MEDIA_ACCESS=113,SUBTITLE_EXPORT=706;
    private String pendingSubtitleExport;
    String restoredPoolImport;
    boolean captionApplying;
    static final String[] NAV={"Add","Edit","Effects","Layers"};
    AlertDialog audioAnalysis;
    final VoiceOver voiceOver=new VoiceOver(this);
    final ProjectClock workClock=new ProjectClock(this);
    final FillPanel fillPanel=new FillPanel(this);
    final ToolPanels panels=new ToolPanels(this);
    final TransformPanel transformPanel=new TransformPanel(this);
    AddDrawer addDrawer;
    MediaImportWindow mediaImportWindow;
    PresetStore presets;
    /** Multi-selection (includes the primary selection when non-empty). */
    final java.util.TreeSet<Integer> multiClips=new java.util.TreeSet<>(),multiOverlays=new java.util.TreeSet<>();
    boolean wideLayout;
    final MappedInputDispatcher mappedInput=new MappedInputDispatcher();
    final PhoneDrawerDismiss phoneDrawerDismiss=new PhoneDrawerDismiss(this);
    LinearLayout header,gridRow;
    String headerKey="";
    int gridCount;
    Attributes copiedAttributes;
    final LayerToolsPanel layerTools=new LayerToolsPanel(this);
    final ScreenshotTool screenshotTool=new ScreenshotTool(this);
    final ReverseTool reverseTool=new ReverseTool(this);
    Keyframes.Clip copiedKeys;
    float previewMoveX=Float.NaN,previewMoveY=Float.NaN,previewZoom=1,previewPanX,previewPanY;
    String compareSnapshot;
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newSingleThreadExecutor();
    ProjectStore store;
    EditProject project=new EditProject();
    Player player;
    // Activity-local instrumentation hook for measuring decoded PCM during normal proxy playback.
    androidx.media3.exoplayer.RenderersFactory proxyRenderersForTest;
    private ExoPlayer createProxyPlayer() {
        ExoPlayer.Builder builder = new ExoPlayer.Builder(this);
        if (proxyRenderersForTest != null) builder.setRenderersFactory(proxyRenderersForTest);
        return builder.build();
    }
    /** Scrubbing sends a seek per touch event. The preview player gets one seek at a time: while it is still
     * buffering a seek, newer positions only update the target, which is sent once it reports ready (and at
     * most one per SEEK_INTERVAL_MS). Overlapping seeks made Media3 flush frames still in flight, failing with
     * "Error processing video frames". SEEK_STALL_MS is a fallback if ready never arrives. */
    static final long SEEK_INTERVAL_MS=90,SEEK_STALL_MS=3000;
    long lastSeekAt;boolean seekQueued,seekInFlight;
    /** Logcat tag for preview player lifecycle, seeks and errors; CI keeps these lines in the job log. */
    static final String PREVIEW_LOG="BC1Preview";
    int previewSeeks;
    final Runnable flushSeek=new Runnable(){@Override public void run(){
        main.removeCallbacks(this);seekQueued=false;if(player==null)return;long now=android.os.SystemClock.uptimeMillis();
        if(seekInFlight&&now-lastSeekAt<SEEK_STALL_MS){seekQueued=true;main.postDelayed(this,SEEK_STALL_MS-(now-lastSeekAt));return;}
        if(seekInFlight){recoverPreview(player,"seek stalled",false);return;}
        long target=seekTarget();if(!seekInFlight&&player.getCurrentPosition()==target&&player.getPlaybackState()==Player.STATE_READY)return;
        lastSeekAt=now;seekInFlight=true;previewSeeks++;android.util.Log.d(PREVIEW_LOG,"seek "+target+" state="+player.getPlaybackState());player.seekTo(target);main.postDelayed(checkSeek,SEEK_STALL_MS);}};
    // A seek can stall without onPlayerError. Watch every seek, including the final one after touch-up.
    final Runnable checkSeek=()->{if(player!=null&&seekInFlight){
        if(player.getPlaybackState()==Player.STATE_READY)seekSettled();
        else recoverPreview(player,"seek watchdog",false);
    }};
    private final LivePlaybackWatchdog liveBuffering = new LivePlaybackWatchdog(SEEK_STALL_MS);

    // A CompositionPlayer can stop advancing without a seek or onPlayerError.
    // Sample on the existing editor pulse. Never restart paused or suppressed playback.
    private void checkLiveBuffering() {
        Player current = player;
        if (!(current instanceof CompositionPlayer)) return;
        boolean eligible = current.getPlaybackState() == Player.STATE_BUFFERING
                && current.getPlayWhenReady() && current.getPlayerError() == null
                && current.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE
                && active && !loading && !importing && !previewPending && !seekQueued && !seekInFlight
                && hasWindowFocus() && surface != null && surface.isShown()
                && surface.getHolder().getSurface().isValid() && !exporting();
        long position = eligible ? current.getCurrentPosition() : -1;
        if (liveBuffering.stalled(current, eligible, position, SystemClock.uptimeMillis())) {
            project.playheadMs = Math.min(position, project.durationMs());
            recoverPreview(current, "live playback stopped advancing", true);
        }
    }

    void recoverPreview(Player failed,String reason,boolean autoplay){
        if(player!=failed||!active)return;
        main.removeCallbacks(flushSeek);main.removeCallbacks(checkSeek);seekQueued=false;seekInFlight=false;
        long now=android.os.SystemClock.uptimeMillis();
        if(now-previewRecoveryWindow>30_000){previewRecoveryWindow=now;previewRecoveries=0;}
        if(previewRecoveries>=3){failed.pause();previewHint("Preview unavailable • tap to retry");tell("Preview recovery limit reached: "+reason);return;}
        previewRecoveries++;
        android.util.Log.w(PREVIEW_LOG,"rebuilding preview: "+reason+" target="+project.playheadMs+" attempt="+previewRecoveries);
        if(autoplay)preparePreview(true);else showLive();
    }
    /** The player finished the seek in flight: send the newest target, if any, respecting the interval. */
    void seekSettled(){main.removeCallbacks(checkSeek);seekInFlight=false;if(!seekQueued)return;main.removeCallbacks(flushSeek);long wait=lastSeekAt+SEEK_INTERVAL_MS-android.os.SystemClock.uptimeMillis();if(wait<=0)flushSeek.run();else main.postDelayed(flushSeek,wait);}
    /** One-line preview state for test failure messages and bug reports. */
    String previewDebug(){return "player="+(player==null?"none":player.getClass().getSimpleName()+" state="+player.getPlaybackState()+" pos="+player.getCurrentPosition()+" playWhenReady="+player.getPlayWhenReady()+" error="+(player.getPlayerError()==null?"none":player.getPlayerError().getMessage()))
        +" playhead="+project.playheadMs+" seeksSent="+previewSeeks+" seekQueued="+seekQueued+" inFlight="+seekInFlight+" recoveries="+previewRecoveries+" pending="+previewPending
        +" "+(live==null?"live=none":live.debug())+" liveView="+(liveView==null?"none":liveView.getVisibility()==View.VISIBLE?(liveView.isAvailable()?"visible":"visible-no-surface"):"hidden")+" hint="+(emptyPreview!=null&&emptyPreview.getVisibility()==View.VISIBLE?"'"+emptyPreview.getText().toString().replace('\n',' ')+"'":"hidden")+" status='"+message+"'";}
    /** Automatic preview rebuilds after a player error (e.g. a decoder that failed mid-seek), limited per window. */
    int previewRecoveries;long previewRecoveryWindow;
    PreviewProxy previewProxy;
    SurfaceView surface;
    /** ICE Lite live preview: draws the playhead frame while paused, so edits show at once (no preview preparation). */
    com.blackice.bc1.engine.bc.LivePreview live;
    TextureView liveView;
    /** Project before the current slider drag (one undo entry per drag); null when not dragging. */
    String liveBefore;
    FrameLayout monitor;
    LinearLayout inspector,mediaBrowser,mediaGrid,contextualRow;
    int contextualCount;
    TextView mediaCount;
    int mediaColumns=1;
    String mediaQuery="";
    MediaFilter.Kind mediaKind=MediaFilter.Kind.ALL;
    final ArrayList<TextView> mediaFilterButtons=new ArrayList<>();
    ThumbnailCache thumbnails;
    // Stable observers do not retain obsolete cards/canvases or exhaust the bounded listener list.
    final Runnable mediaThumbnailsReady=this::refreshMediaThumbnails;
    boolean uiLocked,previewPending,previewAutoplay;
    TextView lockButton;
    SeekBar previewScrubber;
    boolean scrubbing;
    static final int AUDIO_LAYER=110,BACKUP=111,RESTORE=112;
    char[] icePassphrase;
    boolean exportRange;
    long pendingRangeStart = -1, pendingRangeEnd = -1;
    final java.util.Map<String,float[]> waveforms=new java.util.HashMap<>();
    int inspectorWidth=300;
    TextView markerCount;
    TextView status,time,projectLabel,exportButton,emptyPreview,monitorInfo;
    PlaybackButton play;
    AdaptiveTransportLayout transportControls;
    MobileChrome mobile;
    final PhoneWorkspaceState phoneState=new PhoneWorkspaceState();
    final DynamicWorkspace workspace=new DynamicWorkspace(this);
    boolean portraitPhone(){return mobile!=null&&mobile.portrait!=null;}
    View phonePreview,phoneTransport,phoneTimelineTools,phoneTimelineArea; ScrollView phoneDrawer;
    TimelineView timeline;
    final Runnable timelineThumbnailsReady=()->{if(!isDestroyed()&&timeline!=null)timeline.invalidate();};
    HorizontalScrollView timelineScroll;
    LayoutPolicy.Preference mode=LayoutPolicy.Preference.AUTO;
    int selected=-1,selectedOverlay=-1,tab=0,workspaceFocus=0,portraitWorkspaceFocus=0;
    View previewControls;
    boolean comparing;
    TextView jumpStart,jumpEnd;
    float pixelsPerSecond=48;
    boolean active,importing,loading=true,snapping=true,exportLaunching,wasExporting;
    long lastExportSeen;
    String message="Opening workspace…";
    final ArrayList<TextView> navTabs=new ArrayList<>();
    final ArrayDeque<String> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    final Runnable autosave=()->saveNow();
    final Runnable pulse=new Runnable(){@Override public void run(){
        if(!active)return;
        if(player!=null && player.isPlaying()) {project.playheadMs=Math.min(project.durationMs(),Math.max(0,player.getCurrentPosition()));
            // Preview-only loop range.
            if(project.loopInMs>=0&&project.playheadMs>=project.loopOutMs){player.seekTo(project.loopInMs);project.playheadMs=project.loopInMs;}
            syncPosition();}
        else checkLiveBuffering();
        syncPlayButton();
        if(mediaImportWindow!=null)mediaImportWindow.updateStatus();
        android.content.SharedPreferences export=getSharedPreferences(ExportService.PREFS,MODE_PRIVATE);
        boolean running=export.getBoolean("running",false);
        long completed=export.getLong("finishedAt",0);
        if(!running&&!exportLaunching&&!loading&&(wasExporting||completed>lastExportSeen)){lastExportSeen=completed;tell(export.getString("status","Export ended"));if(wasExporting)showLive();}
        wasExporting=running;
        if(exportButton!=null){String label=running?"Cancel":"Export";if(!label.contentEquals(exportButton.getText()))exportButton.setText(label);}
        android.content.SharedPreferences captions=getSharedPreferences(com.blackice.bc1.captions.CaptionService.PREFS,MODE_PRIVATE);
        boolean captioning=captions.getBoolean("running",false)&&com.blackice.bc1.captions.CaptionService.isRunning();
        if(status!=null){String label=running?export.getString("status","Exporting…"):captioning?captions.getString("status","Captioning…"):message;if(!label.contentEquals(status.getText()))status.setText(label);}
        if(++captionPolls%10==0)collectCaptions(captions);
        main.postDelayed(this,EditorPulseSchedule.nextDelayMs(player!=null&&player.isPlaying()));
    }};
    void schedulePulseStart(){
        main.removeCallbacks(pulse);
        if(active&&!loading)main.postDelayed(pulse,EditorPulseSchedule.START_DELAY_MS);
    }
    // Retain the requested identity through configuration changes while disk loading is in flight.
    private String openingProjectId,restoredPanel;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            exportRange = state.getBoolean("export-range");
            exportProjectTab = state.getBoolean("export-project-tab");
            exportAdvanced = state.getBoolean("export-advanced");
            iceDraftName = state.getString("export-ice-name");
            pendingRangeStart = state.getLong("export-in-ms", -1);
            pendingRangeEnd = state.getLong("export-out-ms", -1);
        }
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        thumbnails=new ThumbnailCache(this);previewProxy=new PreviewProxy(this);live=new com.blackice.bc1.engine.bc.LivePreview(this);addDrawer=new AddDrawer(this);mediaImportWindow=new MediaImportWindow(this);mediaImportWindow.restore(state);presets=new PresetStore(this);uiLocked=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("ui-locked",false);
        frameCounter=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("frame-counter",false);
        safeGuides=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("safe-guides",false);store=new ProjectStore(this);inspectorWidth=getSharedPreferences(PREFS,MODE_PRIVATE).getInt("panel-width",300);
        android.content.SharedPreferences exportState=getSharedPreferences(ExportService.PREFS,MODE_PRIVATE);
        if(exportState.getBoolean("running",false)&&!ExportService.isRunning())exportState.edit().putBoolean("running",false)
                .putBoolean("success",false).putString("status","Previous export was interrupted. Export again to create a complete MP4.").putLong("finishedAt",System.currentTimeMillis()).apply();
        android.content.SharedPreferences speechState=getSharedPreferences(com.blackice.bc1.captions.CaptionService.PREFS,MODE_PRIVATE);
        if(speechState.getBoolean("running",false)&&!com.blackice.bc1.captions.CaptionService.isRunning())speechState.edit().putBoolean("running",false)
                .putString("status","Transcription was interrupted. Resume saved progress in Speech & captions.").putLong("finishedAt",System.currentTimeMillis()).apply();
        try {mode=LayoutPolicy.Preference.valueOf(getSharedPreferences(PREFS,MODE_PRIVATE).getString("mode","AUTO"));}catch(Exception ignored){}
        snapping=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("snapping",true);
        workspaceFocus=getSharedPreferences(PREFS,MODE_PRIVATE).getInt("workspace-focus",0);
        // The new portrait reference has its own space choice. Keep the legacy wide/landscape
        // preference intact instead of inheriting its 40% preview reduction on first upgrade.
        portraitWorkspaceFocus=getSharedPreferences(PREFS,MODE_PRIVATE).getInt("portrait-workspace-focus",0);
        if(state!=null){exportDraftName=state.getString("export-draft-name");restoreExportForm=state.getBoolean("export-form-open");restoreSettingsForm=state.getBoolean("settings-form-open");restoredNewProjectDraft=state.getBundle("new-project-form");exportPickerPending=state.getBoolean("export-picker-pending");transformPanel.menus.selectedEffectId=state.getString("selected-effect-id");transformPanel.menus.restore(state);}phoneState.restore(state);restoredPoolImport=state==null?null:state.getString("confirmed-pool-import");effectCatalog.restore(state);easingControls.restore(state);fillPanel.restore(state);if(state!=null){restoredPanel=state.getString("focused-panel");selectedMediaUri=state.getString("selected-media-uri");pendingSubtitleExport=state.getString("subtitle-export");transformPanel.linked=state.getBoolean("transform-linked",true);transformPanel.menus.restoreGraphSelection(state.getInt("graph-selection",0));transformPanel.tab=state.getInt("transform-tab",0);mediaSort=state.getInt("media-sort",0);mediaList=state.getBoolean("media-list",false);favoritesOnly=false;customTimelineHeight=state.getInt("timeline-height",0);selected=state.getInt("selected",-1);selectedOverlay=state.getInt("selected-overlay",-1);pixelsPerSecond=state.getFloat("timeline-zoom",48);tab=state.getInt("tab",0);mediaQuery=state.getString("media-query","");try{mediaKind=MediaFilter.Kind.valueOf(state.getString("media-kind","ALL"));}catch(IllegalArgumentException ignored){}}
        if(state==null)tab=1;
        buildWorkspace();
        String id=state==null?getIntent().getStringExtra("project-id"):state.getString("project-id",getIntent().getStringExtra("project-id"));
        if(id==null)id=getSharedPreferences(PREFS,MODE_PRIVATE).getString("last-project",null);
        openingProjectId=id;
        final String initialId=id;
        loadSession(initialId);
    }
    ActionTrace.Span pendingOpenTrace;
    void loadSession(String id){ActionTrace.Span openTrace=ActionTrace.begin("project_open");pendingOpenTrace=openTrace;loading=true;io.execute(()->{openTrace.started();EditProject saved=null;String hash="",failure=null;RecoveryStore.Candidate candidate=null;
        try{if(id!=null){saved=store.load(id);hash=DocumentIdentity.fingerprint(saved);}else{saved=new EditProject();saved.name="";store.save(saved);hash=DocumentIdentity.fingerprint(saved);}}catch(Exception e){failure=e.getMessage();}
        if(id!=null)try{candidate=new RecoveryStore(this).read(id);}catch(Exception e){failure=e.getMessage();}
        EditProject ordinary=saved;String ordinaryHash=hash,error=failure;RecoveryStore.Candidate recovery=candidate;
        main.post(()->{if(isDestroyed()){openTrace.end("cancelled");return;}openTrace.phase("storage_read","outcome",error==null?"success":"failure");
            ProjectSession retained=id==null?null:ProjectSession.ACTIVE.get(id);
            if(retained!=null){useSession(retained.model,retained.savedHash);return;}
            if(recovery!=null&&!recovery.fingerprint.equals(ordinaryHash)){offerRecovery(ordinary,ordinaryHash,recovery);return;}
            if(ordinary!=null){useSession(ordinary,ordinaryHash);if(error!=null)tell(error);}
            else{openTrace.end("failure");loading=false;schedulePulseStart();new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Could not open project").setMessage(error==null?"Project storage is unavailable.":error).setPositiveButton("Back to Projects",(d,w)->returnHome()).setCancelable(false).show();}
        });});}
    void useSession(EditProject loaded,String ordinaryHash){if(projectSession!=null)projectSession.listener=null;projectSession=ProjectSession.attach(this,loaded,ordinaryHash);project=projectSession.model;loading=false;schedulePulseStart();projectSession.listener=this::saveStateChanged;saveStateChanged();refreshProject();if(restoredPanel!=null){String panel=restoredPanel;restoredPanel=null;panels.category(panel);}showLive();if(mediaImportWindow.restoreOpen)openMediaBrowser();if(restoreExportForm&&!exportPickerPending){restoreExportForm=false;ExportWorkspace.show(this);}if(restoreSettingsForm){restoreSettingsForm=false;showSettingsWindow();}if(restoredNewProjectDraft!=null){Bundle draft=restoredNewProjectDraft;restoredNewProjectDraft=null;NewProjectDialog.show(this,this::createFromDialog,draft);}if(getIntent().getBooleanExtra("show-settings",false))showSettingsWindow();if(pendingOpenTrace!=null){pendingOpenTrace.end("success");pendingOpenTrace=null;}MediaPoolImport.attach(this);}
    void offerRecovery(EditProject ordinary,String ordinaryHash,RecoveryStore.Candidate candidate){
        String text=candidate.project.name+"\n"+java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(candidate.captured))+"\n\nYour previous editing session ended unexpectedly.\nRestore the last recovery checkpoint? Edits made after this checkpoint may be unavailable.";
        if(!candidate.base.equals(ordinaryHash))text+="\n\nThe saved project also changed. Both versions will remain intact until you explicitly save or discard the recovered edits.";
        if(ordinary==null)text+="\n\nThe ordinary saved version cannot be read. Keep saved version is unavailable.";
        text+="\n\nKeep saved version discards these recovered edits and opens the saved project.";
        AlertDialog dialog=new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Recover project?").setMessage(text).setCancelable(false)
            .setPositiveButton("Restore",(d,w)->{useSession(candidate.project,ordinaryHash);projectSession.restoredIdentity=candidate.identity;projectSession.edited(project,false);})
            .setNeutralButton("Later",(d,w)->{HomeActivity.deferRecovery();returnHome();})
            .setNegativeButton("Keep saved version",(d,w)->new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Discard recovered edits?").setMessage("Discard these recovered edits and open the saved project.").setNegativeButton("Cancel",(x,y)->offerRecovery(ordinary,ordinaryHash,candidate)).setPositiveButton("Discard recovered edits",(x,y)->{io.execute(()->{try{EditProject validated=store.load(candidate.project.id);String current=DocumentIdentity.fingerprint(validated);new RecoveryStore(this).discard(candidate.project.id,candidate.identity);main.post(()->{if(!isDestroyed())useSession(validated,current);});}catch(Exception e){main.post(()->{tell("Recovery was retained: "+e.getMessage());offerRecovery(ordinary,ordinaryHash,candidate);});}});}).setCancelable(false).show()).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(ordinary!=null));dialog.show();
    }
    void returnHome(){startActivity(new Intent(this,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();}
    void saveStateChanged(){if(projectSession==null||isDestroyed())return;boolean previous=dirty;dirty=projectSession.dirty();editRevision=projectSession.revision;String label=projectSession.status();if(previous!=dirty||!label.equals(lastSaveLabel)){lastSaveLabel=label;renderHeader();}if(saveState!=null&&!label.contentEquals(saveState.getText()))saveState.setText(label);
        if(projectSession.saveFailure!=null&&!projectSession.saveFailure.equals(shownSaveFailure)){shownSaveFailure=projectSession.saveFailure;tell("Save failed: "+shownSaveFailure);if(leavingAfterSave){leavingAfterSave=false;new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Could not save project").setMessage(shownSaveFailure+"\nYour edits remain open.").setPositiveButton("Retry",(d,w)->saveAndProjects()).setNegativeButton("Keep editing",null).show();}}
        if(projectSession.saveFailure==null)shownSaveFailure=null;
        if(projectSession.recoveryWarning!=null&&!projectSession.recoveryWarning.equals(shownRecoveryWarning)){shownRecoveryWarning=projectSession.recoveryWarning;tell(shownRecoveryWarning);}if(projectSession.recoveryWarning==null)shownRecoveryWarning=null;
    }
    TextView saveStatusView(){saveState=label(projectSession==null?"Loading…":projectSession.status(),11,MUTED,false);saveState.setGravity(Gravity.CENTER_VERTICAL);saveState.setMaxLines(2);saveState.setPadding(dp(8),0,dp(8),0);saveState.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);saveState.setLayoutParams(new LinearLayout.LayoutParams(dp(112),dp(48)));return saveState;}

    @Override protected void onResume(){super.onResume();workClock.resume();mediaImportWindow.resume();effectCatalog.setForeground(true);}
    @Override protected void onPause(){voiceOver.discard();mappedInput.reset();phoneDrawerDismiss.reset();effectCatalog.setForeground(false);workClock.pause();super.onPause();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused){liveBuffering.interrupt();phoneDrawerDismiss.reset();edgeBack.cancel();}else if(active)effectCatalog.refreshPreviews();}
    @Override protected void onStart(){super.onStart();active=true;schedulePulseStart();if(!loading)showLive();}
    @Override protected void onStop(){if(audioAnalysis!=null)audioAnalysis.dismiss();cancelLiveAdjust();active=false;main.removeCallbacks(pulse);main.removeCallbacks(warmPreview);if(projectSession!=null)projectSession.checkpoint();releasePreview();if(previewProxy!=null)previewProxy.cancel();if(live!=null)live.releaseDecoders();super.onStop();}
    @Override protected void onDestroy(){IceExchange.clear(this);ReleaseNotes.dismiss(this);effectCatalog.destroy();NewProjectDialog.dismiss(this);if(exportFormDialog!=null)exportFormDialog.dismiss();if(settingsDialog!=null)settingsDialog.dismiss();MediaPoolImport.detach(this,isChangingConfigurations());if(mediaImportWindow!=null)mediaImportWindow.destroy(isChangingConfigurations());main.removeCallbacks(autosave);if(projectSession!=null){projectSession.model=project;projectSession.listener=null;}if(live!=null)live.release();io.shutdown();if(thumbnails!=null)thumbnails.close();super.onDestroy();}
    @Override public void onTrimMemory(int level){if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)effectCatalog.trimMemory();super.onTrimMemory(level);}
    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("export-range", exportRange);
        state.putBoolean("export-project-tab", exportProjectTab);
        state.putBoolean("export-advanced", exportAdvanced);
        state.putString("export-ice-name", iceDraftName);
        state.putLong("export-in-ms", pendingRangeStart);
        state.putLong("export-out-ms", pendingRangeEnd);
        if(portraitPhone())mobile.portrait.capture();phoneState.save(state);NewProjectDialog.save(this,state);state.putBoolean("export-form-open",exportFormDialog!=null&&exportFormDialog.isShowing());state.putBoolean("settings-form-open",settingsDialog!=null&&settingsDialog.isShowing());state.putString("export-draft-name",exportDraftName);state.putBoolean("export-picker-pending",exportPickerPending);state.putString("selected-effect-id",transformPanel.menus.selectedEffectId);transformPanel.menus.save(state);if(panels.showing())state.putString("focused-panel",panels.title());easingControls.save(state);fillPanel.save(state);effectCatalog.save(state);mediaImportWindow.save(state);MediaPoolImport.save(this,state);state.putString("selected-media-uri",selectedMediaUri);state.putString("subtitle-export",pendingSubtitleExport);state.putString("project-id",loading?openingProjectId:project.id);cancelLiveAdjust();state.putBoolean("transform-linked",transformPanel.linked);state.putInt("graph-selection",transformPanel.menus.graphSelection());state.putInt("transform-tab",transformPanel.tab);state.putInt("media-sort",mediaSort);state.putBoolean("media-list",mediaList);state.putBoolean("media-favorites",favoritesOnly);state.putInt("timeline-height",customTimelineHeight);state.putInt("selected",selected);state.putInt("selected-overlay",selectedOverlay);state.putFloat("timeline-zoom",pixelsPerSecond);state.putInt("tab",tab);state.putString("media-query",mediaQuery);state.putString("media-kind",mediaKind.name());if(projectSession!=null)projectSession.checkpoint();super.onSaveInstanceState(state);}
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);boolean exportOpen=exportFormDialog!=null&&exportFormDialog.isShowing(),settingsOpen=settingsDialog!=null&&settingsDialog.isShowing();if(exportOpen)exportFormDialog.dismiss();if(settingsOpen)settingsDialog.dismiss();cancelLiveAdjust();buildWorkspace();if(exportOpen)ExportWorkspace.show(this);if(settingsOpen)showSettingsWindow();NewProjectDialog.reflow(this);ReleaseNotes.reflow(this);}
    boolean exporting(){return getSharedPreferences(ExportService.PREFS,MODE_PRIVATE).getBoolean("running",false)||exportLaunching;}
    boolean editable(){if(captionApplying){tell("Saving captions…");return false;}if(uiLocked){tell("UI locked • unlock editing in Settings");return false;}if(loading||importing){tell("Wait for the current import to finish.");return false;}if(exporting()){tell("Wait for export to finish, or cancel it to continue editing.");return false;}return true;}
    void releasePreview(){
        liveBuffering.reset();
        main.removeCallbacks(flushSeek);main.removeCallbacks(checkSeek);seekQueued=false;seekInFlight=false;
        // Only a render the user is waiting for is cancelled; a background one (warmPreview) keeps going.
        boolean waiting=previewPending;previewPending=false;previewAutoplay=false;if(previewProxy!=null&&waiting)previewProxy.cancel();
        if(player!=null){project.playheadMs=Math.min(project.durationMs(),Math.max(0,player.getCurrentPosition()));player.release();player=null;}
    }
    void previewHint(String text){if(emptyPreview!=null){emptyPreview.setText(text);emptyPreview.setBackgroundColor(liveView!=null&&liveView.getVisibility()==View.VISIBLE?0x99000000:Color.BLACK);emptyPreview.setVisibility(View.VISIBLE);}}
    void attachPreview(Player prepared){
        player=prepared;surface.setVisibility(View.VISIBLE);prepared.setVolume(monitorVolume);prepared.setVideoSurfaceView(surface);
        prepared.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean running){
                if (player == prepared && prepared instanceof CompositionPlayer && running)
                    liveBuffering.running(prepared);
            }
            @Override public void onPlayWhenReadyChanged(boolean play, int reason){
                if (player == prepared && !play) liveBuffering.interrupt();
            }
            // The player's first frame replaces the live frame; the live decoders are closed to free the hardware.
            @Override public void onRenderedFirstFrame(){if(player!=prepared)return;if(emptyPreview!=null){emptyPreview.setVisibility(View.GONE);emptyPreview.setBackgroundColor(Color.BLACK);}if(liveView!=null)liveView.setVisibility(View.GONE);if(live!=null)live.releaseDecoders();}
            @Override public void onPlayerError(PlaybackException error){android.util.Log.w(PREVIEW_LOG,"player error ("+(player==prepared?"current":"stale")+" player, recoveries="+previewRecoveries+")",error);if(player!=prepared)return;prepared.pause();main.removeCallbacks(flushSeek);seekInFlight=false;
                main.post(()->recoverPreview(prepared,"player error: "+error.getErrorCodeName(),false));}

            @Override public void onPlaybackStateChanged(int state){if(player==prepared){android.util.Log.d(PREVIEW_LOG,"state "+state+" pos="+prepared.getCurrentPosition()+" playhead="+project.playheadMs);
                if(seekInFlight&&state!=Player.STATE_BUFFERING&&prepared.getPlaybackState()!=Player.STATE_BUFFERING)seekSettled();}if(state==Player.STATE_ENDED&&player==prepared){project.playheadMs=project.durationMs();syncPosition();}}
        });
    }
    /**
     * Shows the frame at the playhead through ICE Lite at once. Edits, slider drags and paused scrubbing never
     * wait for a player: the playback player (and, for layered projects, its rendered proxy) is only prepared
     * when Play is pressed.
     */
    void renderLive(){
        if(live==null||liveView==null||!active||loading||exporting())return;
        try{
            EditProject snapshot=comparing&&compareSnapshot!=null?ProjectStore.decode(compareSnapshot):ProjectStore.snapshot(project);
            snapshot.playheadMs=project.playheadMs;
            if(!comparing)panels.previewText(snapshot);
            if(snapshot.clips.isEmpty()&&snapshot.overlays.isEmpty()){
                liveView.setVisibility(View.GONE);
                if(emptyPreview!=null)emptyPreview.setVisibility(View.VISIBLE);
                return;
            }
            // Only the live TextureView owns paused frames. Do not leave the inactive
            // SurfaceView's separate surface/hole covering it on device compositors.
            surface.setVisibility(View.INVISIBLE);
            liveView.setVisibility(View.VISIBLE);if(emptyPreview!=null)emptyPreview.setVisibility(View.GONE);
            live.request(snapshot,snapshot.playheadMs);
        }catch(Exception e){tell("Live preview: "+e.getMessage());}
    }
    /** Live preview after an edit or reload: drop the playback player (Play prepares it again). */
    void showLive(){if(player!=null||previewPending)releasePreview();renderLive();scheduleWarm();}
    /**
     * Layered projects play from a rendered proxy. It is prepared quietly once edits settle, so Play rarely
     * waits; Play joins matching work already in flight. Effect browsing prioritizes the live preview.
     */
    static final long WARM_MS=1200;
    final Runnable warmPreview=()->{
        if(!active||loading||player!=null||previewPending||liveBefore!=null||comparing||exporting()
                ||this.effectCatalog.showing||(project.clips.isEmpty()&&project.overlays.isEmpty()))return;
        EditProject snapshot=ProjectStore.snapshot(project);if(!PreviewProxy.required(snapshot))return;
        previewProxy.prepare(snapshot,new PreviewProxy.Listener(){
            @Override public void onProgress(int percent){}
            @Override public boolean acceptsSections(){return true;}
            @Override public void onSections(File[] files){android.util.Log.d(PREVIEW_LOG,"preview sections ready");}
            @Override public void onReady(File file){android.util.Log.d(PREVIEW_LOG,"playback render ready");}
            @Override public void onError(String error){android.util.Log.w(PREVIEW_LOG,"background playback render failed: "+error);}
        });
    };
    void scheduleWarm(){main.removeCallbacks(warmPreview);main.postDelayed(warmPreview,WARM_MS);}
    void pauseWarmForCatalog(){
        main.removeCallbacks(warmPreview);
        // Keep user-requested Play active, and use the proxy's normal safe retirement path for warm work.
        if(!previewPending&&player==null&&previewProxy.preparing())previewProxy.cancel();
    }
    void preparePreview(boolean playWhenReady) {
        if(!active||loading||exporting())return;
        long position=project.playheadMs;releasePreview();project.playheadMs=position;
        if((project.clips.isEmpty()&&project.overlays.isEmpty())){syncPosition();return;}
        try {
            EditProject snapshot=ProjectStore.snapshot(project);if(comparing&&compareSnapshot!=null){snapshot=ProjectStore.decode(compareSnapshot);snapshot.playheadMs=project.playheadMs;}
            previewHint("Preparing preview…");
            if(PreviewProxy.required(snapshot)){
                previewPending=true;previewAutoplay=playWhenReady;
                previewProxy.prepare(snapshot,new PreviewProxy.Listener(){
                    @Override public void onProgress(int percent){if(!active||!previewPending)return;previewHint((percent<0?"Preparing preview…":"Preparing preview • "+percent+"%")+"\nTap to cancel");}
                    @Override public boolean acceptsSections(){return true;}
                    @Override public void onSections(File[] files){
                        if(!active||!previewPending)return;
                        try{
                            androidx.media3.exoplayer.source.ConcatenatingMediaSource2.Builder queue=
                                new androidx.media3.exoplayer.source.ConcatenatingMediaSource2.Builder().useDefaultMediaSourceFactory(EditorActivity.this);
                            for(int i=0;i<files.length;i++){
                                long span=i==files.length-1?project.durationMs()-i*PreviewIdentity.PART_MS:PreviewIdentity.PART_MS;
                                queue.add(MediaItem.fromUri(Uri.fromFile(files[i])),span);
                            }
                            ExoPlayer prepared=createProxyPlayer();
                            attachPreview(prepared);previewPending=false;
                            prepared.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
                            prepared.setMediaSource(queue.build(),Math.min(project.playheadMs,Math.max(0,project.durationMs()-1)));
                            prepared.prepare();prepared.setPlayWhenReady(previewAutoplay);previewAutoplay=false;
                        }catch(RuntimeException e){releasePreview();onError(e.getMessage());}
                    }
                    @Override public void onReady(File file){
                        if(!active||!previewPending)return;previewPending=false;
                        ExoPlayer prepared=createProxyPlayer();attachPreview(prepared);
                        prepared.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
                        prepared.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)),Math.min(project.playheadMs,Math.max(0,project.durationMs()-1)));
                        prepared.prepare();prepared.setPlayWhenReady(previewAutoplay);previewAutoplay=false;
                    }
                    @Override public void onError(String error){previewPending=false;previewAutoplay=false;tell("Preview preparation failed: "+error);previewHint("Preview unavailable • tap to retry");}
                });
            }else{
                android.util.Log.i(PREVIEW_LOG,"prepare live preview at "+position);
                CompositionPlayer prepared=new CompositionPlayer.Builder(this)
                        // The live preview always has one clip (larger projects use the transcoded proxy). Media3's
                        // MultipleInputVideoGraph only flushes its per-input stages on a seek, not the compositor, so
                        // held output textures failed FinalShaderProgramWrapper's free-texture check; the single-input
                        // graph flushes its whole pipeline.
                        .setVideoGraphFactory(new SingleInputVideoGraph.Factory(CompositionFactory.frameProcessor()))
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true).build();
                attachPreview(prepared);prepared.setComposition(CompositionFactory.buildLive(this,snapshot),Math.min(position,Math.max(0,project.durationMs()-1)));
                prepared.prepare();prepared.setPlayWhenReady(playWhenReady);
            }
        }catch(Exception e){releasePreview();tell("Cannot prepare preview: "+e.getMessage());previewHint("Preview unavailable • tap to retry");}
    }
    java.util.Map<String,Object> rememberedTrace;
    void remember(){rememberedTrace=ActionTrace.values(project);try {undo.addLast(ProjectStore.encode(project));while(undo.size()>30)undo.removeFirst();redo.clear();}catch(Exception e){tell(e.getMessage());}}
    void changed(String text) {
        CrashLogs.project(project);ActionTrace.context(this);if(rememberedTrace!=null){ActionTrace.changes("project_edit",rememberedTrace,project,"");rememberedTrace=null;}ActionTrace.event("project_edit","complete","","category",text==null?"Editing":text.split(" ",2)[0]);
        project.ensureLibrary();project.validate();dirty=true;editRevision++;message=text;if(projectSession!=null)projectSession.edited(project,false);refreshProject();showLive();
    }
    void saveNow() {
        if(loading||captionApplying||liveBefore!=null||projectSession==null)return;
        if(player!=null)project.playheadMs=Math.min(project.durationMs(),Math.max(0,player.getCurrentPosition()));
        projectSession.model=project;projectSession.save(null);
    }
    void undo(boolean forward) {
        if(!editable())return;ArrayDeque<String> from=forward?redo:undo,to=forward?undo:redo;
        if(from.isEmpty()){tell(forward?"Nothing to redo.":"Nothing to undo.");return;}
        try {LayerOrderController.Selection kept=LayerOrderController.capture(this);to.addLast(ProjectStore.encode(project));project=ProjectStore.decode(from.removeLast());kept.restore(this);changed(forward?"Edit restored":"Edit undone");}
        catch(Exception e){tell(e.getMessage());}
    }
    void refreshProject() {
        CrashLogs.project(project);
        if(selected>=project.clips.size())selected=-1;if(selectedOverlay>=project.overlays.size())selectedOverlay=-1;
        if(projectLabel!=null)projectLabel.setText(project.name+(dirty?" •":""));
        if(timeline!=null){timeline.getLayoutParams().height=Math.round(timeline.contentHeight());timeline.requestLayout();timeline.invalidate();}
        for(EditProject.Clip clip:project.clips)if(clip.track>=EditProject.AUDIO_FIRST)loadWaveform(clip,true);
        if(monitor!=null)monitor.requestLayout();if(emptyPreview!=null)emptyPreview.setVisibility((project.clips.isEmpty()&&project.overlays.isEmpty())?View.VISIBLE:View.GONE);renderInspector();renderMediaBrowser();syncPosition();
    }
    String positionLabel(){return positionLabel(project.playheadMs);}
    private String positionLabel(long positionMs){
        // Use the same timecode width during a scrub and after release. Keep the
        // phone clock compact while matching the wide transport's measured label.
        if(!frameCounter)return clock(positionMs)+(wideLayout?"  /  ":" / ")+clock(project.durationMs());
        return "F "+Math.round(positionMs*project.frameRate/1000d)+" / "+project.frameRate+" fps";
    }
    void syncPosition(){String count=project.landmarks.size()+"/5";if(markerCount!=null&&!count.contentEquals(markerCount.getText()))markerCount.setText(count);if(phoneTimelineTools instanceof TextView){String label="⚑ Markers • "+count;if(!label.contentEquals(((TextView)phoneTimelineTools).getText()))((TextView)phoneTimelineTools).setText(label);}if(transformPanel!=null)transformPanel.refresh();if(panels!=null)panels.refresh();if(fillPanel!=null)fillPanel.refresh();updatePlayheadTools();if(mobile!=null)mobile.sync();if(previewControls!=null)previewControls.invalidate();if(time!=null)time.setText(positionLabel());if(timeline!=null)timeline.syncScroll();if(previewScrubber!=null&&!scrubbing)previewScrubber.setProgress((int)(1000*project.playheadMs/Math.max(1,project.durationMs())));}
    long timelineEnd(){long end=project.durationMs();for(EditProject.Landmark m:project.landmarks)end=Math.max(end,m.timeMs);return end;}
    long seekTarget(){return Math.min(project.playheadMs,Math.max(0,project.durationMs()-1));}
    void seek(long ms){
        CrashLogs.operation("Scrubbing");ActionTrace.event("timeline_seek","value","","before_ms",project.playheadMs,"requested_ms",ms);
        if(liveBefore!=null)return;
        project.playheadMs=Math.max(0,Math.min(ms,timelineEnd()));
        // Paused scrubbing goes through the live preview; seeking during playback still uses the player.
        if(player!=null&&!player.getPlayWhenReady()&&live!=null){releasePreview();project.playheadMs=Math.max(0,Math.min(ms,timelineEnd()));}
        if(player==null){renderLive();syncPosition();return;}
        if(player!=null){
            player.pause();main.removeCallbacks(flushSeek);
            long now=android.os.SystemClock.uptimeMillis(),wait=lastSeekAt+SEEK_INTERVAL_MS-now;
            if(wait<=0&&!seekInFlight)flushSeek.run();else{seekQueued=true;if(!seekInFlight)main.postDelayed(flushSeek,wait);else main.postDelayed(flushSeek,Math.max(0,SEEK_STALL_MS-(now-lastSeekAt)));}
        }
        syncPosition();
    }
    void togglePlay(){CrashLogs.project(project);CrashLogs.operation("Playback");if(previewPending){previewAutoplay=!previewAutoplay;tell(previewAutoplay?"Playback will start when the preview is ready.":"Preview will stay paused when ready.");return;}if(player==null){if((project.clips.isEmpty()&&project.overlays.isEmpty()))tell("Import a video or image first.");else preparePreview(true);return;}if(player.getPlayWhenReady())player.pause();else{if(seekQueued){main.removeCallbacks(flushSeek);seekQueued=false;player.seekTo(seekTarget());}if(player.getPlaybackState()==Player.STATE_ENDED||project.playheadMs>=project.durationMs())player.seekTo(0);player.play();}}

    final EffectCatalogPanel effectCatalog=new EffectCatalogPanel(this);
    void buildWorkspace() {
        if(portraitPhone()){mobile.portrait.capture();phoneState.restoreDrawerScroll=true;}
        effectCatalog.prepareLayout();
        mediaImportWindow.prepareForLayout();
        // Layout switches keep selection, playhead and zoom (fields) and the layer list's vertical scroll.
        int timeScroll=timelineScroll!=null?timelineScroll.getScrollX():0;
        int layerScroll=timelineScroll!=null&&timelineScroll.getParent() instanceof ScrollView?((ScrollView)timelineScroll.getParent()).getScrollY():0;
        Configuration c=getResources().getConfiguration();android.view.Display display=getWindowManager().getDefaultDisplay();
        boolean wide=LayoutPolicy.resolve(mode,c.screenWidthDp,c.screenHeightDp,c.smallestScreenWidthDp,display!=null&&display.getDisplayId()!=0)==LayoutPolicy.Workspace.WIDE;
        workspace.begin(wide);
        mobile=null;phonePreview=null;phoneTransport=null;phoneTimelineTools=null;phoneTimelineArea=null;phoneDrawer=null;navTabs.clear();mediaFilterButtons.clear();mediaBrowser=null;mediaGrid=null;mediaCount=null;previewScrubber=null;transportControls=null;scrubbing=false;LinearLayout root=new WorkspaceLayout(this,LinearLayout.VERTICAL);root.setBackground(BlackIceTheme.backdrop());
        wideLayout=wide;reducedMotion=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("reduced-motion",false);favoriteMedia.clear();favoriteMedia.addAll(getSharedPreferences(PREFS,MODE_PRIVATE).getStringSet("favorite-media",java.util.Collections.emptySet()));header=row();header.setPadding(dp(10),0,dp(8),0);header.setGravity(Gravity.CENTER_VERTICAL);header.setBackground(BlackIceTheme.backdrop());headerKey="";
        root.addView(header,new LinearLayout.LayoutParams(-1,wide?ViewGroup.LayoutParams.WRAP_CONTENT:dp(Math.max(64,Math.min(88,64*c.fontScale)))));renderHeader();
        if(fullscreenPreview){root.addView(buildMonitor(),new LinearLayout.LayoutParams(-1,0,1));root.addView(transport(true));root.addView(button("Exit fullscreen",v->{fullscreenPreview=false;buildWorkspace();}));inspector=column();}
        else if(wide) {
            LinearLayout body=new WorkspaceLayout(this,LinearLayout.HORIZONTAL);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
            // Narrower wide windows have no section tabs in the top bar, so the rail carries them instead.
            if(!topTabs()){LinearLayout rail=column();rail.setPadding(dp(4),dp(6),dp(4),0);
                String[] names=NAV;
                int railHeight=c.screenHeightDp<550?52:64;
                for(int i=0;i<names.length;i++){
                    final int index=i;
                    TextView b=iconButton(names[i],v->{
                        tab=index;
                        if(index==1&&workspace.rightCollapsed())workspace.setCollapsed(false,false);
                        else workspace.revealInspector();
                        if(index==2)panels.openEffectsTab();else renderInspector();
                    });
                    // Keep all icons aligned when font scaling makes the narrow rail too small for labels.
                    if(b.getPaint().measureText("Effects")>dp(36)||b.getLineHeight()+dp(31)>dp(railHeight)){
                        b.setText("");b.setPadding(dp(13),0,dp(13),0);b.setCompoundDrawablePadding(0);
                        b.setCompoundDrawables(b.getCompoundDrawables()[1],null,null,null);
                    }
                    navTabs.add(b);rail.addView(b,new LinearLayout.LayoutParams(-1,dp(railHeight)));
                }
                ScrollView railScroll=new ScrollView(this);railScroll.setFillViewport(false);railScroll.addView(rail);body.addView(railScroll,new LinearLayout.LayoutParams(dp(56),-1));}
            int libraryWidth=effectCatalog.showing?LayoutPolicy.effectCatalogWidthDp(c.screenWidthDp):LayoutPolicy.mediaPanelWidthDp(c.screenWidthDp);
            mediaGridColumns=libraryWidth>=240?2:1;mediaColumns=mediaList?1:mediaGridColumns;
            ScrollView library=new ScrollView(this);mediaBrowser=column();mediaBrowser.setPadding(dp(8),dp(6),dp(8),dp(6));library.addView(mediaBrowser);library.setBackground(panelBackground());
            body.addView(library,new LinearLayout.LayoutParams(dp(libraryWidth),-1));renderMediaBrowser();
            // The new draggable boundary occupies the original 3dp gutter; its transparent
            // touch delegate supplies a wider hit target without changing default geometry.
            body.addView(workspace.makeLeftHandle(),new LinearLayout.LayoutParams(dp(3),-1));
            LinearLayout center=column();center.setPadding(0,0,0,0);body.addView(center,new LinearLayout.LayoutParams(0,-1,1));
            center.addView(buildMonitor(),new LinearLayout.LayoutParams(-1,0,1));center.addView(transport(c.screenHeightDp<550));
            ScrollView tools=new ScrollView(this);tools.setFillViewport(false);inspector=column();inspector.setPadding(dp(10),dp(10),dp(10),dp(12));tools.addView(inspector);tools.setBackground(panelBackground());
            View divider=workspace.makeRightHandle();body.addView(divider,new LinearLayout.LayoutParams(dp(8),-1));
            LinearLayout.LayoutParams toolsLp=new LinearLayout.LayoutParams(dp(Math.min(inspectorWidth,c.screenWidthDp<1100?216:360)),-1);toolsLp.setMargins(0,0,0,0);body.addView(tools,toolsLp);
            if(getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("panel-left",false)){body.removeView(tools);body.removeView(divider);body.addView(tools,1);body.addView(divider,2);}
            body.setOnDragListener((v,event)->{if(uiLocked||event.getLocalState()!=tools)return false;if(event.getAction()==android.view.DragEvent.ACTION_DROP){boolean left=event.getX()<body.getWidth()/2f;body.removeView(tools);body.removeView(divider);if(left){body.addView(tools,1);body.addView(divider,2);}else{body.addView(divider);body.addView(tools);}getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("panel-left",left).apply();workspace.inspectorMoved(left);return true;}return true;});
            final View timelineArea=buildTimeline();
            View timelineDivider=workspace.makeTimelineHandle();
            root.addView(timelineDivider,new LinearLayout.LayoutParams(-1,dp(8)));root.addView(buildTimelineTools());
            int requestedTimelineHeight=Math.min(c.screenHeightDp<650?180:240,timelineHeight(c,true));
            // Keep one scrollable track plus ruler while reserving a usable preview in short DeX windows.
            int availableTimelineHeight=c.screenHeightDp<450?Math.min(88,requestedTimelineHeight):requestedTimelineHeight;
            root.addView(timelineArea,new LinearLayout.LayoutParams(-1,dp(availableTimelineHeight)));
            workspace.bindWide(root,body,center,library,tools,timelineArea,availableTimelineHeight);

        } else {
            mobile=new MobileChrome(this);mobile.build(root);workspace.bindMobile(mobile);renderHeader();

        }
        status=label(message,10,MUTED,false);status.setSingleLine(true);status.setPadding(dp(10),0,dp(10),dp(3));status.setOnClickListener(v->new com.blackice.bc1.TraceDialogBuilder(this).setMessage(status.getText()).setPositiveButton("OK",null).show());root.addView(status,new LinearLayout.LayoutParams(-1,dp(wide&&c.screenHeightDp<450?16:24)));
        if(portraitPhone())status.setVisibility(View.GONE);
        // The version remains in Settings, not a touch-obscuring workspace overlay.
        FrameLayout chrome=new FrameLayout(this);chrome.addView(root,new FrameLayout.LayoutParams(-1,-1));
        chrome.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        setContentView(chrome);chrome.requestApplyInsets();if(timelineScroll!=null)timelineScroll.post(()->timeline.syncScroll());if(layerScroll>0&&timelineScroll!=null)timelineScroll.post(()->{if(timelineScroll.getParent() instanceof ScrollView)((ScrollView)timelineScroll.getParent()).scrollTo(0,layerScroll);});if(player!=null)player.setVideoSurfaceView(surface);renderInspector();syncPosition();if(previewPending)previewHint("Preparing preview…\nTap to cancel");mediaImportWindow.reposition();effectCatalog.mount();
    }
    /** Resize only the catalog/library column; the right inspector and timeline keep their sizes. */
    void updateCatalogWidth(){
        workspace.catalogChanged();
    }
    View buildMonitor() {
        if(surface==null){surface=new SurfaceView(this);surface.setContentDescription("Video project preview");}
        if(surface.getParent()!=null)((android.view.ViewGroup)surface.getParent()).removeView(surface);
        if(liveView==null){liveView=new TextureView(this);liveView.setSurfaceTextureListener(live);liveView.setContentDescription("Live project preview");liveView.setVisibility(View.GONE);}
        if(liveView.getParent()!=null)((android.view.ViewGroup)liveView.getParent()).removeView(liveView);
        monitor=new FrameLayout(this){
            int frameX,frameY,frameW,frameH;
            @Override protected void onMeasure(int wSpec,int hSpec){
                int w=View.MeasureSpec.getSize(wSpec),h=View.MeasureSpec.getSize(hSpec);
                Rect frame=PhonePreviewFrame.contentBounds(this,w,h,project.canvasAspect(),previewZoom,previewPanX,previewPanY);
                frameX=frame.left;frameY=frame.top;frameW=frame.width();frameH=frame.height();
                for(View view:new View[]{surface,liveView}){FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)view.getLayoutParams();lp.width=frameW;lp.height=frameH;lp.leftMargin=frameX;lp.topMargin=frameY;lp.rightMargin=lp.bottomMargin=0;lp.gravity=Gravity.TOP|Gravity.LEFT;}
                super.onMeasure(wSpec,hSpec);
            }
            @Override protected void onLayout(boolean changed,int l,int t,int r,int b){super.onLayout(changed,l,t,r,b);if(previewControls!=null)previewControls.invalidate();}
        };
        monitor.setBackgroundColor(0xFF02060C);if(!wideLayout&&fullscreenPreview)PhonePreviewFrame.install(monitor,16);monitor.addView(surface,new FrameLayout.LayoutParams(-1,-1));monitor.addView(liveView,new FrameLayout.LayoutParams(-1,-1));
        emptyPreview=label("START YOUR FIRST CUT\n\n+ Import video or images",14,CYAN,true);emptyPreview.setGravity(Gravity.CENTER);emptyPreview.setContentDescription("Import video or images");emptyPreview.setFocusable(true);emptyPreview.setBackgroundColor(Color.BLACK);emptyPreview.setOnClickListener(v->{if((project.clips.isEmpty()&&project.overlays.isEmpty())){openMediaBrowser();}else if(previewPending){releasePreview();previewHint("Preview cancelled • tap to prepare");}else showLive();});emptyPreview.setVisibility((project.clips.isEmpty()&&project.overlays.isEmpty())?View.VISIBLE:View.GONE);monitor.addView(emptyPreview,new FrameLayout.LayoutParams(-1,-1));
        previewControls=new PreviewEditor(this);monitor.addView(previewControls,new FrameLayout.LayoutParams(-1,-1));
        TextView compare=button("Compare",null);compare.setTextSize(10);compare.setContentDescription("Hold to compare with the layer before the current adjustments");compare.setTooltipText(compare.getContentDescription());
        compare.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)compare(true);else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)compare(false);return true;});
        if(wideLayout)monitor.addView(compare,new FrameLayout.LayoutParams(-2,dp(40),Gravity.BOTTOM|Gravity.END));
        // The metadata is a non-interactive label. Keep it compact so a larger font
        // can use the space above the fitted canvas without encroaching on its edge.
        TextView info=monitorInfo=label(project.name+"  ·  "+project.ratioName()+"  ·  "+project.frameRate+" fps",11,0xFFC9D6E3,false);info.setPadding(dp(10),dp(3),dp(8),0);info.setShadowLayer(dp(3),0,0,0xCC000000);info.setSingleLine(true);info.setEllipsize(android.text.TextUtils.TruncateAt.END);info.setMinHeight(dp(24));if(wideLayout)monitor.addView(info,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START));
        TextView viewOptions=button("Fit ▾",v->previewOptions());viewOptions.setTextSize(11);viewOptions.setContentDescription("Preview scaling, volume and fullscreen");FrameLayout.LayoutParams viewLp=new FrameLayout.LayoutParams(dp(68),dp(34),Gravity.TOP|Gravity.END);viewLp.setMargins(0,dp(8),dp(8),0);if(wideLayout||fullscreenPreview)monitor.addView(viewOptions,viewLp);
        // Bound the single-line metadata before the Fit control. WRAP_CONTENT retains
        // its ordinary wide appearance; constrained centers elide inside this reserved area.
        if(wideLayout){FrameLayout.LayoutParams infoLp=(FrameLayout.LayoutParams)info.getLayoutParams();infoLp.setMarginEnd(viewLp.width+viewLp.getMarginEnd());info.setLayoutParams(infoLp);}

        return monitor;
    }
    void previewOptions(){new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Preview view only").setItems(new String[]{"Fit canvas","Fill viewport (cropped)","100% preview pixels","Preview volume","Fullscreen preview"},(d,i)->{
        if(i<3){resetPreviewView();float ratio=project.canvasAspect();int inset=PhonePreviewFrame.contentInset(monitor),width=Math.max(1,monitor.getWidth()-2*inset),height=Math.max(1,monitor.getHeight()-2*inset);float fit=Math.max(1,Math.min(width,height*ratio));if(i==1)previewZoom=Math.max(width/fit,height*ratio/fit);if(i==2)previewZoom=project.canvasSize(project.previewHeight)[0]/fit;monitor.requestLayout();}
        else if(i==3){LinearLayout f=form();double[] volume={monitorVolume*100},before={monitorVolume*100};com.blackice.bc1.menu.RulerView volumeRuler=new com.blackice.bc1.menu.RulerView(this,"Preview volume percent",0,100,1,new com.blackice.bc1.menu.RulerView.Binding(){public double value(){return volume[0];}public void begin(){before[0]=volume[0];}public void preview(double n){volume[0]=n;}public void commit(){}public void cancel(){volume[0]=before[0];}});f.addView(volumeRuler);new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Preview volume (export unchanged)").setView(f).setPositiveButton("Apply",(x,w)->{monitorVolume=(float)volume[0]/100f;if(player!=null)player.setVolume(monitorVolume);}).setNegativeButton("Cancel",null).show();}
        else {fullscreenPreview=true;buildWorkspace();}
    }).show();}
    final ArrayList<TextView> playheadTools=new ArrayList<>();
    void updatePlayheadTools(){EditProject.Clip c=clip();EditProject.Overlay o=overlay();boolean valid=(c!=null||o!=null)&&!selectionLocked()&&!uiLocked&&(c!=null?LayerOps.canSplitOrTrim(project,selected):project.playheadMs-o.startMs>=EditProject.MIN_CLIP_MS&&o.endMs-project.playheadMs>=EditProject.MIN_CLIP_MS);for(TextView tool:playheadTools)dim(tool,valid);}
    View buildTimelineTools(){HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);scroll.setFillViewport(true);timelineTools=row();timelineTools.setGravity(Gravity.CENTER_VERTICAL);timelineTools.setPadding(dp(8),dp(2),dp(8),dp(2));scroll.addView(timelineTools);scroll.setBackgroundColor(0xFF07101A);renderTimelineTools();return scroll;}
    /** Mouse/DeX layouts use small 32 dp buttons with 18 dp icons; touch layouts keep 48 dp targets. Tests may force either. */
    Boolean forcePointerToolbar;
    boolean pointerToolbar(){
        if(forcePointerToolbar!=null)return forcePointerToolbar;
        if(!wideLayout)return false;
        android.view.Display display=getWindowManager().getDefaultDisplay();if(display!=null&&display.getDisplayId()!=0)return true;
        for(int id:android.view.InputDevice.getDeviceIds()){android.view.InputDevice device=android.view.InputDevice.getDevice(id);if(device!=null&&!device.isVirtual()&&(device.getSources()&(android.view.InputDevice.SOURCE_MOUSE|android.view.InputDevice.SOURCE_TOUCHPAD))!=0)return true;}
        return false;
    }
    /** Shared toolbar tokens (dp). Visible gaps are measured between button containers. */
    static final int TOOLBAR_BUTTON=32,TOOLBAR_ICON=18,TOOLBAR_GAP=8,TOOLBAR_GROUP_GAP=16,TOUCH_TARGET=48;
    /** One toolbar button: artwork unchanged, only its size and padding follow the layout mode. */
    private TextView toolbarButton(String icon,String description,View.OnClickListener l,boolean pointer){
        TextView b=headerIcon(icon,description,l);
        if(pointer){V1Icon art=new V1Icon(icon,TEXT);art.setBounds(0,0,dp(TOOLBAR_ICON),dp(TOOLBAR_ICON));b.setCompoundDrawables(art,null,null,null);b.setPadding(dp((TOOLBAR_BUTTON-TOOLBAR_ICON)/2f),0,dp((TOOLBAR_BUTTON-TOOLBAR_ICON)/2f),0);b.setMinWidth(dp(TOOLBAR_BUTTON));b.setMinHeight(dp(TOOLBAR_BUTTON));b.setTextSize(11);}
        return b;
    }
    private void toolbarAdd(TextView button,boolean pointer,boolean firstInGroup,boolean first){
        int height=pointer?dp(TOOLBAR_BUTTON):dp(TOUCH_TARGET);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(pointer&&button.getText().length()==0?dp(TOOLBAR_BUTTON):-2,height);
        lp.gravity=Gravity.CENTER_VERTICAL;
        if(!first)lp.leftMargin=pointer?dp(firstInGroup?TOOLBAR_GROUP_GAP:TOOLBAR_GAP):dp(firstInGroup?8:0);
        timelineTools.addView(button,lp);
    }
    /** Groups, left to right: Trash/Undo/Redo, Trim Start/Split/Trim End, then snapping/fit/markers. There is no timeline zoom control here. */
    void renderTimelineTools(){if(timelineTools==null)return;timelineTools.removeAllViews();playheadTools.clear();
        if(MarqueeActions.toolbar(this))return;
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();boolean any=c!=null||o!=null;
        boolean pointer=pointerToolbar();timelineTools.setGravity(Gravity.CENTER_VERTICAL);timelineTools.setPadding(dp(8),dp(pointer?2:2),dp(8),dp(2));
        TextView delete=toolbarButton("Delete","Delete selected layer",v->deleteSelection(),pointer);dim(delete,any);toolbarAdd(delete,pointer,false,true);
        // The landscape playback row already keeps both history controls visible.
        if(mobile==null||mobile.portrait!=null){
            TextView undoButton=toolbarButton("Undo","Undo",v->undo(false),pointer),redoButton=toolbarButton("Redo","Redo",v->undo(true),pointer);dim(undoButton,!undo.isEmpty());dim(redoButton,!redo.isEmpty());toolbarAdd(undoButton,pointer,false,false);toolbarAdd(redoButton,pointer,false,false);
        }
        {String[] icons={"TrimStart","Split","TrimEnd"};String[] labels={"Trim Start","Split","Trim End"};int[] operations={0,1,2};
            boolean valid=any&&!selectionLocked()&&!uiLocked&&(c!=null?LayerOps.canSplitOrTrim(project,selected):project.playheadMs-o.startMs>=EditProject.MIN_CLIP_MS&&o.endMs-project.playheadMs>=EditProject.MIN_CLIP_MS);
            for(int i=0;i<3;i++){final int op=operations[i];TextView b=toolbarButton(icons[i],labels[i],v->panels.playheadEdit(op),pointer);dim(b,valid);playheadTools.add(b);toolbarAdd(b,pointer,i==0,false);}}
        TextView snap=toolbarButton("Magnet","Snapping: "+(snapping?"on":"off"),v->{snapping=!snapping;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("snapping",snapping).apply();renderTimelineTools();},pointer);snap.setSelected(snapping);
        {V1Icon art=new V1Icon("Magnet",snapping?CYAN:MUTED);art.setBounds(0,0,dp(pointer?TOOLBAR_ICON:22),dp(pointer?TOOLBAR_ICON:22));snap.setCompoundDrawables(art,null,null,null);}toolbarAdd(snap,pointer,true,false);
        toolbarAdd(toolbarButton("Fit","Fit timeline",v->fitTimeline(),pointer),pointer,false,false);
        TextView markers=toolbarButton("Flag","Timeline markers (maximum five)",v->LandmarkControls.add(this,project.playheadMs),pointer);LandmarkControls.dragSource(this,markers);markers.setOnLongClickListener(v->{LandmarkControls.show(this);return true;});markerCount=markers;markers.setText(project.landmarks.size()+"/5");toolbarAdd(markers,pointer,false,false);
    }
    static void dim(View v,boolean enabled){v.setEnabled(enabled);v.setAlpha(enabled?1f:.38f);}
    View transport(boolean singleRow) {
        // Time on the left, playback in the centre; Undo / Redo only where the top bar has none.
        time=label("",singleRow?11:13,TEXT,false);time.setTypeface(Typeface.MONOSPACE);time.setGravity(Gravity.CENTER_VERTICAL);
        time.setMaxLines(2);time.setAutoSizeTextTypeUniformWithConfiguration(8,singleRow?11:13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        jumpStart=transportIcon("SkipStart","Jump to beginning",v->jump(false));
        TextView previous=transportIcon("StepBack","Previous frame",v->stepFrames(-1));
        play=playbackButton();
        TextView next=transportIcon("StepForward","Next frame",v->stepFrames(1));
        jumpEnd=transportIcon("SkipEnd","Jump to end",v->jump(true));
        TextView fullscreen=transportIcon("Fullscreen","Fullscreen preview",v->{fullscreenPreview=!fullscreenPreview;buildWorkspace();});
        TextView marker=transportIcon("Flag","Add Marker",v->toggleMarker());
        marker.setOnLongClickListener(v->{LandmarkControls.show(this);return true;});
        transportControls=new AdaptiveTransportLayout(this,time,new View[]{jumpStart,previous,play,next,jumpEnd},marker,fullscreen,singleRow?11:13);
        LinearLayout transport=column();transport.setTag("workspace-transport");
        if(getResources().getConfiguration().screenHeightDp>=780){
            previewScrubber=new SeekBar(this);previewScrubber.setMax(1000);previewScrubber.setContentDescription("Preview scrubber");
            previewScrubber.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar slider,int position,boolean user){if(user&&time!=null)time.setText(positionLabel(position*project.durationMs()/1000));}
                public void onStartTrackingTouch(SeekBar slider){scrubbing=true;if(player!=null)player.pause();}
                public void onStopTrackingTouch(SeekBar slider){scrubbing=false;seek(slider.getProgress()*project.durationMs()/1000);}
            });transport.addView(previewScrubber,new LinearLayout.LayoutParams(-1,dp(26)));
        }
        transport.addView(transportControls,new LinearLayout.LayoutParams(-1,-2));return transport;
    }
    int transportMinimumHeight(int width){return transportControls==null?0:transportControls.requiredHeightForWidth(width)+(previewScrubber==null?0:dp(26));}
    TextView transportIcon(String icon,String description,View.OnClickListener l){TextView b=compactButton("",description,l);b.setBackground(null);b.setCompoundDrawables(icon(icon,TEXT),null,null,null);b.setPadding(dp(11),0,dp(11),0);b.setMinWidth(dp(44));b.setMinHeight(dp(44));return b;}
    PlaybackButton playbackButton(){PlaybackButton button=new PlaybackButton(this);button.setPlaying(player!=null&&player.isPlaying());button.setOnClickListener(v->togglePlay());return button;}
    void syncPlayButton(){if(play!=null)play.setPlaying(player!=null&&player.isPlaying());}
    void clipPercent(boolean volume){EditProject.Clip c=clip();if(c==null)return;percentPanel(volume?"Volume":"Opacity",volume?c.volume:c.opacity,volume?.7f:1f,value->{if(volume)c.volume=value;else c.opacity=value;});}
    void percentPanel(String title,float initial,float defaultValue,ValueAction action){
        if(!editable())return;LinearLayout f=form();EditText numeric=field(f,title+" (%)",String.valueOf(Math.round(initial*100)));numeric.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        double[] current={initial*100},before={initial*100};
        com.blackice.bc1.menu.RulerView ruler=new com.blackice.bc1.menu.RulerView(this,title+" percent",0,100,1,new com.blackice.bc1.menu.RulerView.Binding(){public double value(){return current[0];}public void begin(){before[0]=current[0];}public void preview(double n){current[0]=n;numeric.setText(String.valueOf(n));}public void commit(){}public void cancel(){preview(before[0]);}});f.addView(ruler);
        f.addView(button("Reset",v->{current[0]=defaultValue*100;numeric.setText(String.valueOf(current[0]));ruler.invalidate();}));
        dialog(title,f,()->{float value=parseFloat(numeric);if(value<0||value>100)throw new IllegalArgumentException("Use 0 to 100%.");edit(title+" updated",()->action.apply(value/100));},null);
    }
    void durationDialog(){EditProject.Clip c=clip();if(c==null||!editable())return;numberDialog("Duration (seconds)",seconds(c.durationMs()),value->edit("Duration updated",()->TimelineEdits.duration(project,selected,parseMs(value))));}
    void slipDialog(){EditProject.Clip c=clip();if(c==null||c.image||!editable())return;numberDialog("Slip: source in (seconds)",seconds(c.inMs),value->edit("Source segment slipped",()->TimelineEdits.slip(project,selected,parseMs(value))));}
    void stepFrames(int count){
        pausePlayback();
        seek(TimelineEdits.stepFrames(project.playheadMs,project.frameRate,count,1));
    }
    void splitSelected(){panels.playheadEdit(1);}
    /** Failed/no-op commands do not consume undo or discard redo. */
    private int captionPolls;private long captionsSeen=-1;private String captionsSeenProject,captionsSeenJob;
    void collectCaptions(android.content.SharedPreferences captions){
        if(loading||uiLocked||importing||exporting()||captionApplying)return;
        if(!project.id.equals(captionsSeenProject)){captionsSeenProject=project.id;captionsSeen=-1;captionsSeenJob=null;}
        long finished=captions.getLong("finishedAt",0);
        com.blackice.bc1.captions.CaptionService.Taken result=com.blackice.bc1.captions.CaptionService.takeResult(this,project.id);
        if(result!=null){
            if(result.jobId.equals(captionsSeenJob))return;
            captionsSeen=finished;captionsSeenJob=result.jobId;
            final String projectId=project.id;
            if(!result.jobId.isEmpty()&&result.jobId.equals(project.appliedCaptionJobId)){
                io.execute(()->com.blackice.bc1.captions.CaptionService.acknowledge(getApplicationContext(),projectId,result));return;
            }
            if(result.cues.isEmpty()){tell(result.summary);com.blackice.bc1.captions.CaptionService.acknowledge(this,projectId,result);return;}
            if(!result.fingerprint.equals(com.blackice.bc1.core.CaptionState.fingerprint(project))){
                new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Caption source changed")
                    .setMessage("These captions use the original selection and timing. Add them for review, or discard them and transcribe again.")
                    .setPositiveButton("Add for review",(d,w)->{if(projectId.equals(project.id))applyCaptionResult(result);})
                    .setNegativeButton("Discard",(d,w)->com.blackice.bc1.captions.CaptionService.acknowledge(this,projectId,result)).show();
            }else applyCaptionResult(result);
        }else if(finished>captionsSeen&&!captions.getBoolean("running",false)){
            captionsSeen=finished;if(finished>0&&project.id.equals(captions.getString("project","")))tell(captions.getString("status","Captions finished"));
        }
    }
    void reviewPendingCaptions(){
        if(!editable())return;
        if(com.blackice.bc1.captions.CaptionService.takeResult(this,project.id)==null){tell("No finished captions are waiting.");return;}
        captionsSeenJob=null;collectCaptions(getSharedPreferences(com.blackice.bc1.captions.CaptionService.PREFS,MODE_PRIVATE));
    }
    private void applyCaptionResult(com.blackice.bc1.captions.CaptionService.Taken result){
        if(!editable())return;
        final EditProject original;final String before;
        try{before=ProjectStore.encode(project);original=ProjectStore.decode(before);}catch(Exception e){tell("Cannot prepare captions: "+e.getMessage());return;}
        captionApplying=true;main.removeCallbacks(autosave);pausePlayback();releasePreview();tell("Saving captions…");
        io.execute(()->{
            try{
                EditProject committed=com.blackice.bc1.core.CaptionApplication.commit(original,result.cues,result.fromMs,result.toMs,result.jobId,
                    store::save,()->com.blackice.bc1.captions.CaptionService.acknowledge(getApplicationContext(),original.id,result));
                getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("last-project",committed.id).apply();
                main.post(()->{captionApplying=false;if(isDestroyed())return;
                    if(original.id.equals(project.id)){project=committed;pushUndo(before);changed("Auto captions saved • "+result.summary);}
                });
            }catch(Exception e){main.post(()->{captionApplying=false;if(isDestroyed())return;
                tell("Captions were not saved: "+e.getMessage()+". Use Review pending result to retry.");showLive();
            });}
        });
    }
    void resumeCaptions(){
        if(!editable())return;
        if(!com.blackice.bc1.captions.CaptionJobs.exists(this,project.id)){tell("No saved transcription for this project.");return;}
        final String id=project.id;
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Resume transcription?")
            .setMessage("Continue after the last saved batch, using the original selection and recognition settings. The current unfinished batch will be repeated.")
            .setPositiveButton("Resume",(d,w)->{if(!editable()||!id.equals(project.id))return;try{pausePlayback();saveNow();com.blackice.bc1.captions.CaptionService.resume(this,id);tell("Resuming transcription…");}catch(Exception e){tell(e.getMessage());}})
            .setNegativeButton("Close",null).show();
    }
    void discardCaptionJob(){
        if(!editable())return;final String id=project.id;
        if(!com.blackice.bc1.captions.CaptionJobs.exists(this,id)){tell("No saved transcription for this project.");return;}
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Discard saved transcription?").setMessage("This removes unfinished recognition progress. Existing timeline captions stay in your project.")
            .setPositiveButton("Discard",(d,w)->{try{com.blackice.bc1.captions.CaptionService.discardJob(this,id);tell("Saved transcription discarded");}catch(Exception e){tell(e.getMessage());}}).setNegativeButton("Keep",null).show();
    }
    void edit(String message,Runnable operation){
        if(!editable()){ActionTrace.event("project_edit","rejected","","outcome","locked");return;}pausePlayback();CrashLogs.operation(message);ActionTrace.context(this);ActionTrace.Span trace=ActionTrace.begin("project_edit");java.util.Map<String,Object> values=ActionTrace.values(project);String before;try{before=ProjectStore.encode(project);}catch(Exception e){trace.end("failure");tell(e.getMessage());return;}
        String parentTrace=ActionTrace.enter(trace);int selection=selected;
        try{operation.run();ParentTransforms.releaseOrphans(project,before);project.validate();ActionTrace.changes("project_edit",values,project,trace.id);if(!before.equals(ProjectStore.encode(project))){pushUndo(before);changed(message);}trace.end("success");}
        catch(Exception e){trace.end("failure");CrashLogs.record("Edit rejected",e);try{project=ProjectStore.decode(before);selected=selection;refreshProject();}catch(Exception impossible){throw new IllegalStateException(impossible);}tell(e.getMessage());}finally{ActionTrace.leave(parentTrace);}
    }
    void pushUndo(String snapshot){undo.addLast(snapshot);while(undo.size()>30)undo.removeFirst();redo.clear();}
    TextView compactButton(String title,String description,View.OnClickListener listener){TextView b=button(title,listener);b.setPadding(dp(5),0,dp(5),0);b.setContentDescription(description);b.setTooltipText(description);return b;}
    void jump(boolean end){EditProject.Clip c=clip();EditProject.Overlay o=overlay();long target=o!=null?(end?o.endMs:o.startMs):c==null?(end?project.durationMs():0):(end?project.placements().get(selected).endMs:project.placements().get(selected).startMs);seek(target);}
    void updateJumpLabels(){String noun=clip()==null&&overlay()==null?"project":"selected clip";if(jumpStart!=null&&jumpEnd!=null){jumpStart.setContentDescription("Jump to beginning of "+noun);jumpStart.setTooltipText(jumpStart.getContentDescription());jumpEnd.setContentDescription("Jump to end of "+noun);jumpEnd.setTooltipText(jumpEnd.getContentDescription());}}
    int timelineHeight(Configuration c,boolean wide){int normal=wide?(c.screenHeightDp<450?88:c.screenHeightDp<550?120:Math.min(280,Math.round(c.screenHeightDp*.28f))):(c.screenHeightDp>=780?200:160);return workspaceFocus==1?Math.min(normal+100,Math.round(c.screenHeightDp*.45f)):workspaceFocus==2?100:normal;}
    AlertDialog chooseSpace(){final boolean portrait=portraitPhone();return new com.blackice.bc1.TraceDialogBuilder(this).setTitle(portrait?"Portrait workspace space":"Workspace space").setSingleChoiceItems(BlackIceDialog.choiceAdapter(this,"Workspace space",new String[]{"Balanced","Expand timeline","Expand preview"}),portrait?portraitWorkspaceFocus:workspaceFocus,(d,i)->{if(uiLocked){tell("Unlock editing in Settings to change layout");return;}if(portrait)portraitWorkspaceFocus=i;else workspaceFocus=i;workspace.useTimelinePreset();getSharedPreferences(PREFS,MODE_PRIVATE).edit().putInt(portrait?"portrait-workspace-focus":"workspace-focus",i).apply();d.dismiss();
        // Portrait presets only redistribute the existing preview/timeline budget. Rebuilding
        // the entire chrome here briefly measured a replacement stage while the choice dialog
        // was closing, so Expand Preview could become smaller than the Balanced frame and a
        // later Balanced selection could drift by a few pixels. Keep the measured stage and
        // render surface, and apply the preset directly to that stable geometry.
        if(portrait&&mobile!=null)mobile.update();else buildWorkspace();
    }).setNegativeButton("Back",null).show();}
    /** Display scale only; media timing never changes. The time under the anchor (viewport x, or the
     * playhead when NaN) stays in place. */
    void zoomTimeline(float factor,float anchor){
        if(timeline==null||!Float.isFinite(factor)||factor<=0)return;float before=timeline.timelineScale();timeline.resetFit();
        // Zoom smoothly back out of a fractional Fit scale instead of jumping directly to 8 dp/s.
        pixelsPerSecond=Math.max(Math.min(8,pixelsPerSecond),Math.min(2400,pixelsPerSecond*factor));
        timeline.zoomAround(before,anchor);
    }
    void setTimelineZoom(float value){zoomTimeline(value/pixelsPerSecond,Float.NaN);}
    /** Fit a time range while retaining the centered playhead and current preview frame. */
    void fitTimelineRange(long start,long end){
        if(timeline!=null&&end>start)timeline.fitRange(start,end);
    }
    void fitTimeline(){if(timeline!=null)fitTimelineRange(0,timelineEnd());}
    /** Zoom to Selection: frames the selected layers. */
    void zoomToSelection(){
        if(timeline==null)return;long start=Long.MAX_VALUE,end=0;for(int i:selectedClips()){EditProject.Placement pl=project.placements().get(i);start=Math.min(start,pl.startMs);end=Math.max(end,pl.endMs);}
        for(int i:selectedOverlays()){EditProject.Overlay o=project.overlays.get(i);start=Math.min(start,o.startMs);end=Math.max(end,o.endMs);}
        if(start==Long.MAX_VALUE){tell("Select a layer to zoom to it.");return;}
        fitTimelineRange(start,end);
    }
    String selectedMarkerId;
    void toggleMarkerAt(long time){LandmarkControls.add(this,time);}
    /** Row-handle reordering: moves one row to the target position, one swap at a time, in one undo step. */
    void reorderRows(int from,int to){LayerOrderController.reorderRows(this,from,to);}
    View buildTimeline(){ScrollView vertical=new ScrollView(this);timelineScroll=new HorizontalScrollView(this){@Override public boolean onInterceptTouchEvent(MotionEvent e){return false;}};timelineScroll.setFillViewport(true);timelineScroll.setContentDescription("Timeline scroll");timeline=new TimelineView(this);timelineScroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{ActionTrace.event("timeline_scroll","value","","before_x_px",oldX,"after_x_px",x,"coordinate_space","timeline scroll pixels");timeline.invalidate();});vertical.setOnScrollChangeListener((v,x,y,oldX,oldY)->{ActionTrace.event("timeline_scroll","value","","before_y_px",oldY,"after_y_px",y,"coordinate_space","timeline scroll pixels");timeline.invalidate();if(portraitPhone())mobile.portrait.update();});timelineScroll.addView(timeline,new HorizontalScrollView.LayoutParams(-2,Math.round(timeline.contentHeight())));timelineScroll.setHorizontalScrollBarEnabled(false);timelineScroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol)timelineScroll.post(()->{if(timeline!=null){timeline.requestLayout();timeline.syncScroll();}});});vertical.addView(timelineScroll);return vertical;}
    EditProject.Clip clip(){return selected<0||selected>=project.clips.size()?null:project.clips.get(selected);}
    /** Reserve the phone's usable space for choosing assets; never recreate the player surface. */
    LinearLayout settingsContent;AlertDialog exportFormDialog,settingsDialog;boolean restoreExportForm,restoreSettingsForm;Bundle restoredNewProjectDraft;String exportDraftName,iceDraftName;
    boolean exportPickerPending,exportCreating,exportProjectTab,exportAdvanced;
    String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException e){return "unknown";}}
    void sizePhoneDrawer(){
        if(mobile!=null){mobile.update();return;}
        if(phoneDrawer==null)return;boolean browse=tab==0;
        Configuration c=getResources().getConfiguration();
        phonePreview.getLayoutParams().height=dp(browse?80:workspaceFocus==1?110:workspaceFocus==2?Math.min(280,c.screenHeightDp*.35f):Math.min(190,Math.max(110,c.screenHeightDp*.22f)));
        phoneTimelineArea.getLayoutParams().height=dp(browse?88:workspaceFocus==1?Math.min(260,c.screenHeightDp*.3f):workspaceFocus==2?100:Math.min(180,Math.max(100,c.screenHeightDp*.19f)));
        phonePreview.requestLayout();phoneTimelineArea.requestLayout();
        phoneTransport.setVisibility(browse?View.GONE:View.VISIBLE);
        phoneTimelineTools.setVisibility(browse?View.GONE:View.VISIBLE);
        if(emptyPreview!=null&&(project.clips.isEmpty()&&project.overlays.isEmpty()))emptyPreview.setText(browse?"+ Import video or images":"START YOUR FIRST CUT\n\n+ Import video or images");
    }
    private String inspectorScrollOwner="";
    // Settings is a modal command, never an inspector page. Keep legacy tab=4 callers working.
    private int lastWorkspaceTab=1;
    String inspectorOwner(){return (portraitPhone()?project.id+":":"")+selected+":"+selectedOverlay+":"+tab+":"+panels.title()+":"+transformPanel.tab;}
    void renderInspector() {
        if(tab==4){
            tab=lastWorkspaceTab;
            if(!loading&&inspector!=null){showSettingsWindow();return;}
            restoreSettingsForm=true;
        }
        lastWorkspaceTab=tab;
        effectCatalog.refreshSelection();
        if(inspector==null)return;
        ScrollView scroller=inspector.getParent() instanceof ScrollView?(ScrollView)inspector.getParent():null;
        String owner=inspectorOwner();
        int previousScroll=scroller!=null&&owner.equals(inspectorScrollOwner)?scroller.getScrollY():0;
        boolean restorePhoneScroll=portraitPhone()&&phoneState.restoreDrawerScroll&&!loading;
        if(restorePhoneScroll)previousScroll=owner.equals(phoneState.drawerOwner)?phoneState.drawerScroll:0;
        final int restoreY=previousScroll;
        inspectorScrollOwner=owner;
        try{renderInspectorContents();}finally{
            if(restorePhoneScroll&&LayerToolsPanel.TITLE.equals(panels.title()))phoneState.restoreDrawerScroll=false;
            com.blackice.bc1.menu.InspectorStyle.apply(inspector,wideLayout);if(panels.showing())com.blackice.bc1.menu.InspectorStyle.spacing(inspector);
            workspace.inspectorContentChanged();
            UiGuardian.schedule(inspector,"Editor inspector");
            if(settingsDialog!=null&&settingsDialog.isShowing()&&settingsContent!=null)refreshSettingsWindow();
            if(scroller!=null&&!LayerToolsPanel.TITLE.equals(panels.title())){LinearLayout rendered=inspector;scroller.post(()->{if(inspector==rendered&&owner.equals(inspectorScrollOwner)){scroller.scrollTo(0,restoreY);if(restorePhoneScroll)phoneState.restoreDrawerScroll=false;}});}
        }
    }
    private void renderInspectorContents() {
        if(inspector==null)return;if(portraitPhone())mobile.portrait.capture();if(selected>=0)selectedOverlay=-1;pruneSelection();sizePhoneDrawer();renderTimelineTools();renderHeader();updateMediaSelection();if(timeline!=null)timeline.invalidate();if(previewControls!=null)previewControls.invalidate();updateJumpLabels();inspector.removeAllViews();contextualRow=null;contextualCount=0;gridRow=null;gridCount=0;
        for(int i=0;i<navTabs.size();i++)BlackIceTheme.styleControl(navTabs.get(i),i==tab);
        if(portraitPhone()){mobile.portrait.render(inspector);return;}
        if(panels.showing()&&"Effects".equals(panels.title())){panels.render(inspector);return;}
        if(mobile!=null){mobile.inspectorTitle(inspector);}
        else if(!wideLayout&&tab==0){
            LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);title.addView(label("ADD MEDIA",13,CYAN,true),new LinearLayout.LayoutParams(0,dp(44),1));
            TextView close=button("Done",v->{tab=1;renderInspector();});close.setContentDescription("Close media browser and return to timeline");title.addView(close,new LinearLayout.LayoutParams(dp(72),dp(44)));inspector.addView(title);
        }else{
        if(!wideLayout){
        LinearLayout inspectorTabs=row();inspectorTabs.setGravity(Gravity.CENTER_VERTICAL);for(int i=0;i<2;i++){final boolean settings=i==1;boolean on=settings?tab==4:tab!=4;TextView t=button(settings?"Project":"Inspector",v->{if(settings){showSettingsWindow();return;}tab=1;panels.reset();renderInspector();});t.setTextSize(13);BlackIceTheme.styleTab(t,on);t.setBackground(navBackground(on));inspectorTabs.addView(t,new LinearLayout.LayoutParams(0,dp(44),1));}LinearLayout.LayoutParams tabsLp=new LinearLayout.LayoutParams(-1,-2);tabsLp.bottomMargin=dp(10);inspector.addView(inspectorTabs,tabsLp);
        }
        }
        if(!reducedMotion&&android.animation.ValueAnimator.areAnimatorsEnabled()){inspector.animate().cancel();inspector.setAlpha(.8f);inspector.animate().alpha(1).setDuration(180).start();}else inspector.setAlpha(1);
        if(!panels.footage()&&(wideLayout||mobile!=null)&&(clip()!=null||overlay()!=null||multiCount()>1)&&tab!=0){LinearLayout actions=row();TextView selectedName=label(multiCount()>1?multiCount()+" layers selected":clip()!=null?clip().name:overlay().label(),12,TEXT,true);selectedName.setSingleLine(true);selectedName.setEllipsize(android.text.TextUtils.TruncateAt.END);selectedName.setOnClickListener(v->renameSelection());inspector.addView(selectedName);actions.addView(headerIcon("Close","Deselect",v->deselect()));actions.addView(headerIcon(multiCount()>1?"Group":"Duplicate",multiCount()>1?"Group selected layers":"Duplicate",v->{if(multiCount()>1)multiAction("Group");else duplicateSelected();}));actions.addView(headerIcon("Delete","Delete",v->deleteSelection()));actions.addView(headerIcon("More","More actions",v->moreMenu()));inspector.addView(actions);}
        String[] headings={"ADD",wideLayout?"Media Settings":"CLIP EDITOR","Effects","LAYERS","SETTINGS"};
        TextView heading=label(headings[tab],12,CYAN,true);if((wideLayout||!(tab==1&&clip()==null&&overlay()==null&&multiCount()<=1))&&!(tab==0&&topTabs()))if((wideLayout||tab!=0)&&!panels.footage())inspector.addView(heading);heading.setContentDescription(headings[tab]+". Long press and drag to dock the tool panel in wide mode.");heading.setOnLongClickListener(v->{if(uiLocked)return false;if(inspector.getParent() instanceof ScrollView){v.startDragAndDrop(ClipData.newPlainText("panel","tools"),new View.DragShadowBuilder(v),inspector.getParent(),0);return true;}return false;});
        if(tab==0)addDrawer.render(inspector);
        else if(tab==1||tab==2)panels.render(inspector);
        else if(tab==3)layersPanel();
        else settingsPanel();
    }
    /** Project settings open on demand from the top bar instead of occupying a permanent tab. */
    void projectSettingsDialog(){
        CrashLogs.operation("Dialog");
        long workSeconds=workClock.elapsedMs()/1000;
        String[] entries={"Project name: "+project.name,"Canvas: "+project.canvasLabel(),"Frame rate: "+project.frameRate+" fps","Background: Black","Project storage","Save as template","Duplicate as Shorts (9:16)",String.format(Locale.US,"Work time   %02d:%02d:%02d",workSeconds/3600,(workSeconds/60)%60,workSeconds%60)};
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Project Settings").setItems(entries,(d,i)->{
            if(i==0)numberDialog("Project name",project.name,name->edit("Project renamed",()->{if(name.isBlank()||name.length()>80)throw new IllegalArgumentException("Use 1–80 characters");project.name=name;}));
            else if(i==1)new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Canvas aspect ratio").setSingleChoiceItems(com.blackice.bc1.core.CanvasFormat.SELECTABLE,java.util.Arrays.asList(com.blackice.bc1.core.CanvasFormat.SELECTABLE).indexOf(project.ratioName()),(dialog,index)->{dialog.dismiss();edit("Project canvas updated",()->project.setCanvasRatio(com.blackice.bc1.core.CanvasFormat.SELECTABLE[index]));}).setNegativeButton("Back",null).show();
            else if(i==2){int[] rates=com.blackice.bc1.core.ExportPlanner.FRAME_RATES;String[] labels=new String[rates.length];for(int j=0;j<rates.length;j++)labels[j]=rates[j]+" fps";new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Project frame rate").setItems(labels,(dialog,index)->edit("Frame rate updated",()->project.frameRate=rates[index])).show();}
            else if(i==3)tell("The current engine uses a black project background. Add a full-frame shape for a different background.");
            else if(i==5||i==6)ProjectCopyDialog.fromEditor(this,i==6);
            else if(i==7)tell("Time spent editing this project in the foreground.");
            else new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Project storage").setMessage("Projects and imported media are saved privately in this app. Use Export → Export project (.ice) for an encrypted copy. Legacy .bc1zip backups are available in Settings.").setPositiveButton("OK",null).show();
        }).setNegativeButton("Back",null).show();
    }
    void settingsPanel(){
        // Defensive compatibility for older routes: never mount a duplicate settings page.
        showSettingsWindow();
    }
    void showSettingsWindow(){
        if(isFinishing()||isDestroyed())return;
        if(loading){restoreSettingsForm=true;return;}
        if(settingsDialog!=null&&settingsDialog.isShowing()){refreshSettingsWindow();return;}
        BlackIceDialog shell=new BlackIceDialog(this,"Settings","Settings",null);settingsDialog=shell.dialog;settingsContent=shell.content;
        LinearLayout oldInspector=inspector;int oldTab=tab;inspector=shell.content;tab=4;
        try{settingsContents();}finally{inspector=oldInspector;tab=oldTab;}
        shell.footer("Back to editing",false,shell.dialog::dismiss);shell.show();UiGuardian.schedule(shell.root,"Settings");
    }
    void refreshSettingsWindow(){
        final LinearLayout content=settingsContent;
        if(content==null||settingsDialog==null||!settingsDialog.isShowing())return;
        final ScrollView scroll=content.getParent() instanceof ScrollView?(ScrollView)content.getParent():null;
        final int y=scroll==null?0:scroll.getScrollY();
        LinearLayout previous=inspector;int previousTab=tab;inspector=content;tab=4;
        try{content.removeAllViews();settingsContents();}finally{inspector=previous;tab=previousTab;}
        if(scroll!=null)scroll.post(()->{if(settingsContent==content&&settingsDialog!=null&&settingsDialog.isShowing())scroll.scrollTo(0,y);});
        UiGuardian.schedule(content,"Settings");
    }
    void settingsContents(){

        addAction("Project Settings",this::projectSettingsDialog);
        select("Preview resolution (short edge)",new String[]{"360p • Performance","540p • Balanced","1080p • Quality"},project.previewHeight==360?0:project.previewHeight==540?1:2,index->{remember();project.previewHeight=new int[]{360,540,1080}[index];changed("Preview quality updated");});
        addAction("Nested timelines",()->{if(settingsDialog!=null)settingsDialog.dismiss();NestedTimelines.show(this);});
        addAction("Storage manager",()->StorageManager.show(this));

            addAction("Workspace layout: "+new String[]{"Auto • phone / tablet / DeX","Phone portrait","Wide tablet / DeX"}[mode.ordinal()],()->chooseMode());
            {android.content.SharedPreferences exportPrefs=getSharedPreferences(ExportService.PREFS,MODE_PRIVATE);
            com.blackice.bc1.core.ExportEngine engine=com.blackice.bc1.core.ExportEngine.resolve(exportPrefs.getString(com.blackice.bc1.core.ExportEngine.PREF_KEY,null),getPackageName());
            select("Export resolution",com.blackice.bc1.core.ExportPlanner.RESOLUTION_LABELS,com.blackice.bc1.core.ExportPlanner.resolutionIndex(exportPrefs.getInt(com.blackice.bc1.core.ExportPlanner.PREF_RESOLUTION,1080)),index->{if(exporting()){tell("Wait for the current export to finish.");renderInspector();return;}exportPrefs.edit().putInt(com.blackice.bc1.core.ExportPlanner.PREF_RESOLUTION,com.blackice.bc1.core.ExportPlanner.SHORT_EDGES[index]).apply();tell("Export resolution: "+com.blackice.bc1.core.ExportPlanner.RESOLUTION_LABELS[index]);renderInspector();});
            select("Export codec",com.blackice.bc1.core.VideoCodec.Choice.labels(),com.blackice.bc1.core.VideoCodec.Choice.parse(exportPrefs.getString(com.blackice.bc1.core.VideoCodec.Choice.PREF_KEY,null)).ordinal(),index->{if(exporting()){tell("Wait for the current export to finish.");renderInspector();return;}com.blackice.bc1.core.VideoCodec.Choice choice=com.blackice.bc1.core.VideoCodec.Choice.values()[index];exportPrefs.edit().putString(com.blackice.bc1.core.VideoCodec.Choice.PREF_KEY,choice.name()).apply();tell("Export codec: "+choice.label);renderInspector();});
            select("Export engine",com.blackice.bc1.core.ExportEngine.labels(),engine.ordinal(),index->{if(exporting()){tell("Wait for the current export to finish.");renderInspector();return;}exportPrefs.edit().putString(com.blackice.bc1.core.ExportEngine.PREF_KEY,com.blackice.bc1.core.ExportEngine.values()[index].name()).apply();tell("Export engine: "+com.blackice.bc1.core.ExportEngine.values()[index].label);renderInspector();});}
            addAction("Lock editing and layout: "+(uiLocked?"ON":"OFF"),this::toggleLock);
            addAction("Reduced motion: "+(reducedMotion?"ON":"OFF"),()->{reducedMotion=!reducedMotion;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("reduced-motion",reducedMotion).apply();renderInspector();});
            addAction("Preview / timeline space",this::chooseSpace);
            if(wideLayout){
                addAction(workspace.leftCollapsed()?"Restore left panel":"Collapse left panel",()->{workspace.setCollapsed(true,!workspace.leftCollapsed());refreshSettingsWindow();});
                addAction(workspace.rightCollapsed()?"Restore right panel":"Collapse right panel",()->{workspace.setCollapsed(false,!workspace.rightCollapsed());refreshSettingsWindow();});
            }
            addAction("Reset Workspace",()->{workspace.reset();refreshSettingsWindow();});
            addAction("Snap to playhead, clip edges and markers: "+(snapping?"ON":"OFF"),()->{snapping=!snapping;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("snapping",snapping).apply();renderInspector();});
            addAction("Save project",()->{saveNow();tell("Saving project…");});
            addAction("Export project + media bundle",()->{if(!editable())return;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Black-Ice-project.bc1zip");startActivityForResult(i,BACKUP);});
            addAction("Restore project bundle",()->pick(RESTORE,"*/*"));
            addAction("Projects / New / Rename",()->projectsMenu());
            addAction("Keyboard & Mouse Mapping",()->Shortcuts.show(this));
            addAction("Patch Notes",()->ReleaseNotes.show(this,false));
            SharedPreferences options=getSharedPreferences(PREFS,MODE_PRIVATE);
            addAction("Frame counter • "+(frameCounter?"On":"Off"),()->{frameCounter=!frameCounter;options.edit().putBoolean("frame-counter",frameCounter).apply();syncPosition();refreshSettingsWindow();});
            boolean clockOn=options.getBoolean("show-work-clock",true);
            addAction("Show work clock • "+(clockOn?"On":"Off"),()->{options.edit().putBoolean("show-work-clock",!clockOn).apply();buildWorkspace();refreshSettingsWindow();});
            addAction("Safe zone guides • "+(safeGuides?"On":"Off"),()->{safeGuides=!safeGuides;options.edit().putBoolean("safe-guides",safeGuides).apply();if(previewControls!=null)previewControls.invalidate();refreshSettingsWindow();});
            addAction("Diagnostics → Crash Logs",()->CrashLogs.show(this));
             if(UiGuardian.enabled(this))addAction("Developer tools → UI Guardian",()->UiGuardian.show(this));
            addAction("Export diagnostics",()->exportDiagnostics());
            addAction("Device video capabilities",()->deviceVideoReport());
            addAction("Speech & captions",()->CaptionPanel.show(this));
            addAction("Speech speed test",this::speechBenchmark);
            addAction("Engine benchmark (8 layers × 1080p60)",()->engineBenchmark());

            inspector.addView(note("BLACK ICE v"+appVersion()+"\nExport: H.264 or HEVC MP4 + AAC, 1080p to 4K, 24 to 120 fps (device permitting); Media3 or ICE Lite engine. Lower-rate sources keep their cadence.\nKeyboard bindings: open Keyboard Shortcuts above to view or customize.\nCtrl+wheel: zoom • Shift+wheel: scroll • right-click: clip menu\n3D Page Curl remains excluded."));
    }
    /** Layer rows, topmost first: text/shape/image layers, video layers (highest first), the main sequence, then audio. */
    java.util.List<int[]> layerRows(){
        java.util.List<int[]> rows=new ArrayList<>();
        java.util.Set<String> shown=new java.util.HashSet<>();
        for(int i=project.overlays.size()-1;i>=0;i--){String g=project.overlays.get(i).group;if(g!=null&&collapsedGroups.contains(g)){if(!shown.add(g))continue;}rows.add(new int[]{1,i});}
        LayerOrderController.appendTracks(rows,project,portraitPhone());
        return rows;
    }
    boolean trackEmpty(int track){for(EditProject.Clip c:project.clips)if(c.track==track)return false;return true;}
    String rowName(int[] row){if(row[0]==1){EditProject.Overlay o=project.overlays.get(row[1]);if(o.group!=null&&collapsedGroups.contains(o.group))return "Group ("+groupSize(o.group)+")";return o.label();}return project.tracks[row[1]].name;}
    /** Collapsed text/shape/image groups take one timeline row; members still move and transform together. */
    final java.util.Set<String> collapsedGroups=new java.util.HashSet<>();
    int groupSize(String group){int n=0;for(EditProject.Overlay o:project.overlays)if(group.equals(o.group))n++;for(EditProject.Clip c:project.clips)if(group.equals(c.group))n++;return n;}
    void toggleGroupCollapsed(String group){if(!collapsedGroups.remove(group))collapsedGroups.add(group);refreshProject();}
    void layersPanel(){
        inspector.addView(note("Higher rows render above lower rows; transparent areas reveal layers underneath. The eye hides a layer in preview and export; Solo isolates it in the preview only. Locks prevent moving, trimming, editing and deletion."));
        for(int[] r:layerRows()){
            boolean overlayRow=r[0]==1;EditProject.Overlay o=overlayRow?project.overlays.get(r[1]):null;EditProject.Track t=overlayRow?null:project.tracks[r[1]];
            boolean audio=!overlayRow&&EditProject.audioTrack(r[1]),hidden=overlayRow?o.hidden:audio?t.muted:t.hidden,solo=overlayRow?o.solo:t.solo,locked=overlayRow?o.locked:t.locked;
            LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setAlpha(hidden?.55f:1);row.setPadding(0,dp(2),0,dp(2));
            View swatch=new View(this);android.graphics.drawable.GradientDrawable sw=new android.graphics.drawable.GradientDrawable();sw.setColor(overlayRow?o.color:t.color);sw.setCornerRadius(dp(3));swatch.setBackground(sw);swatch.setContentDescription("Layer color: tap to change");swatch.setFocusable(true);
            swatch.setOnClickListener(v->layerColor(r));row.addView(swatch,new LinearLayout.LayoutParams(dp(10),dp(44)));
            TextView name=label(rowName(r)+(overlayRow?"":"  ·  "+(r[1]==0?"main":audio?"audio":"video")),12,TEXT,true);name.setPadding(dp(8),0,dp(4),0);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setMinHeight(dp(48));name.setGravity(Gravity.CENTER_VERTICAL);
            name.setContentDescription("Layer "+rowName(r)+": tap to select, long-press to rename");name.setOnClickListener(v->{if(overlayRow)selectOverlay(r[1]);else{for(int i=0;i<project.clips.size();i++)if(project.clips.get(i).track==r[1]){selectClip(i,false);return;}}});
            name.setOnLongClickListener(v->{renameRow(r);return true;});
            if(overlayRow&&o.group!=null){boolean collapsed=collapsedGroups.contains(o.group);TextView fold=compactButton(collapsed?"▸":"▾",(collapsed?"Expand":"Collapse")+" group",v->toggleGroupCollapsed(o.group));row.addView(fold,new LinearLayout.LayoutParams(dp(40),dp(48)));}
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(rowToggle(audio?"Mute":hidden?"Hidden":"Eye",(audio?(hidden?"Unmute ":"Mute "):(hidden?"Show ":"Hide "))+rowName(r),hidden,v->rowFlag(r,"hide")));
            row.addView(rowToggle("Solo",(solo?"Stop soloing ":"Solo ")+rowName(r),solo,v->rowFlag(r,"solo")));
            row.addView(rowToggle(locked?"Lock":"Unlock",(locked?"Unlock ":"Lock ")+rowName(r),locked,v->rowFlag(r,"lock")));
            TextView up=compactButton("▲","Move "+rowName(r)+" up",v->moveRow(r,true));dim(up,LayerOrderController.canMoveRow(this,r,true));row.addView(up,new LinearLayout.LayoutParams(dp(44),dp(48)));
            TextView down=compactButton("▼","Move "+rowName(r)+" down",v->moveRow(r,false));dim(down,LayerOrderController.canMoveRow(this,r,false));row.addView(down,new LinearLayout.LayoutParams(dp(44),dp(48)));
            inspector.addView(row);
        }
        if(project.music!=null)inspector.addView(note("Music: "+project.music.name+" (always below the timeline layers)"));
        inspector.addView(note("Drag a clip up or down to change lanes. Drag a row handle to move the whole layer. Long-press a header for layer options."));
    }
    TextView rowToggle(String icon,String description,boolean on,View.OnClickListener l){TextView b=compactButton("",description,l);b.setCompoundDrawables(icon(icon,BlackIceTheme.ICE),null,null,null);b.setPadding(dp(11),0,dp(11),0);BlackIceTheme.styleControl(b,on);b.setMinWidth(dp(44));return b;}
    void rowFlag(int[] r,String flag){
        if(!editable())return;
        edit(flag.equals("solo")?"Solo changed (preview only)":flag.equals("lock")?"Layer lock changed":"Layer visibility changed",()->{
            if(r[0]==1){EditProject.Overlay o=project.overlays.get(r[1]);if(flag.equals("solo"))o.solo=!o.solo;else if(flag.equals("lock"))o.locked=!o.locked;else o.hidden=!o.hidden;}
            else{EditProject.Track t=project.tracks[r[1]];if(flag.equals("solo"))t.solo=!t.solo;else if(flag.equals("lock"))t.locked=!t.locked;else if(EditProject.audioTrack(r[1]))t.muted=!t.muted;else t.hidden=!t.hidden;}});
    }
    void renameRow(int[] r){if(!editable())return;numberDialog("Layer name",rowName(r),name->{if(name.isBlank()||name.length()>60)throw new IllegalArgumentException("Use a name of 1 to 60 characters.");edit("Layer renamed",()->{if(r[0]==1)project.overlays.get(r[1]).name=name;else project.tracks[r[1]].name=name;});});}
    static final int[] LAYER_COLORS={0xFF40BFFF,0xFF9FEAFF,0xFF6BE675,0xFFFFC145,0xFFFF4D6D,0xFFB388FF,0xFF8CA3B8};
    void layerColor(int[] r){if(!editable())return;String[] names={"Ice blue","Frost","Green","Amber","Red","Violet","Slate"};
        com.blackice.bc1.TraceDialogBuilder colors=new com.blackice.bc1.TraceDialogBuilder(this);
        if(r[0]!=1){
            EditProject.Track track=project.tracks[r[1]];
            colors.setNeutralButton("Pick color",(dlg,button)->UniversalColorPicker.choose(this,track.color,color->{
                if(editable()&&project.tracks[r[1]]==track)edit("Layer color changed",()->track.color=color);
            }));
        }
        colors.setTitle("Layer color").setItems(names,(d,i)->edit("Layer color changed",()->{if(r[0]==1){EditProject.Overlay o=project.overlays.get(r[1]);if(o.shape>0||o.imageUri==null)tell("Text and shape layers use their own fill color; row color follows it.");}else project.tracks[r[1]].color=LAYER_COLORS[i];})).show();}
    /** Reorders rows without touching timing: visual layers swap tracks, overlays change stacking order. */
    void moveRow(int[] r,boolean up){LayerOrderController.moveRow(this,r,up); }
    // ---- Selection, top bar and contextual helpers --------------------------------------------------
    String marqueeOwner;
    int multiCount(){return multiClips.size()+multiOverlays.size();}
    void pruneSelection(){multiClips.removeIf(i->i>=project.clips.size());multiOverlays.removeIf(i->i>=project.overlays.size());if(multiCount()==1){multiClips.clear();multiOverlays.clear();}}
    void clearTimelineSelection(){
        marqueeOwner=null;compareSnapshot=null;selected=-1;selectedOverlay=-1;
        multiClips.clear();multiOverlays.clear();
    }
    void deselect(){clearTimelineSelection();panels.reset();renderInspector();}
    void baseline(){try{compareSnapshot=ProjectStore.encode(project);}catch(Exception e){compareSnapshot=null;}}
    void selectClip(int index,boolean seekToStart){marqueeOwner=null;ActionTrace.event("selection","complete","","selected_layer_id",project.clips.get(index).id);if(portraitPhone())mobile.dismissed=false;selectedMediaUri=project.clips.get(index).uri;if(index!=selected)baseline();selected=index;selectedOverlay=-1;multiClips.clear();multiOverlays.clear();tab=1;if(seekToStart)seek(project.placements().get(index).startMs);renderInspector();}
    void selectOverlay(int index){marqueeOwner=null;ActionTrace.event("selection","complete","","selected_layer_id",project.overlays.get(index).id);if(portraitPhone())mobile.dismissed=false;if(selected>=0||index!=selectedOverlay)baseline();selected=-1;selectedOverlay=index;multiClips.clear();multiOverlays.clear();tab=1;renderInspector();}
    /** Ctrl/Shift-click or long-press: add or remove a layer from the multi-selection; groups select together. */
    void toggleMulti(int clipIndex,int overlayIndex){marqueeOwner=null;
        if(multiCount()==0){if(selected>=0)multiClips.add(selected);if(selectedOverlay>=0)multiOverlays.add(selectedOverlay);}
        java.util.Set<Integer> set=clipIndex>=0?multiClips:multiOverlays;int index=clipIndex>=0?clipIndex:overlayIndex;
        if(!set.remove(index)){set.add(index);LayerOps.expandGroups(project,multiClips,multiOverlays);}
        if(clipIndex>=0){selected=multiClips.contains(clipIndex)?clipIndex:multiClips.isEmpty()?-1:multiClips.first();if(selected>=0)selectedOverlay=-1;}
        else if(selected<0)selectedOverlay=multiOverlays.contains(overlayIndex)?overlayIndex:multiOverlays.isEmpty()?-1:multiOverlays.first();
        if(multiCount()==1){selected=multiClips.isEmpty()?-1:multiClips.first();selectedOverlay=multiOverlays.isEmpty()?-1:multiOverlays.first();multiClips.clear();multiOverlays.clear();}
        tab=1;panels.reset();renderInspector();
    }
    java.util.List<Integer> selectedClips(){java.util.List<Integer> l=new ArrayList<>(multiClips);if(l.isEmpty()&&selected>=0)l.add(selected);return l;}
    java.util.List<Integer> selectedOverlays(){java.util.List<Integer> l=new ArrayList<>(multiOverlays);if(l.isEmpty()&&selectedOverlay>=0&&selected<0)l.add(selectedOverlay);return l;}
    /** Workspace lock (Settings) and per-layer locks are separate; both block edits. */
    boolean layerEditable(){if(!editable())return false;for(int i:selectedClips())if(LayerOps.locked(project,i)){tell("Layer locked • unlock it in Layers to edit");return false;}for(int i:selectedOverlays())if(project.overlays.get(i).locked){tell("Layer locked • unlock it in Layers to edit");return false;}return true;}
    void pausePlayback(){if(player!=null)player.pause();}
    /** Slider drag start: remember the project for one undo entry and switch to the live preview. */
    ActionTrace.Span liveTrace;java.util.Map<String,Object> liveValues;
    void beginLiveAdjust(){if(!layerEditable())return;CrashLogs.operation("Transforms");if(liveBefore!=null)return;liveTrace=ActionTrace.begin("layer_gesture");liveValues=ActionTrace.values(project);try{liveBefore=ProjectStore.encode(project);}catch(Exception e){liveBefore=null;return;}if(player!=null||previewPending)releasePreview();main.removeCallbacks(warmPreview);previewProxy.cancel();}
    /** During a drag: apply the value and redraw at once, without validation or undo. */
    void liveAdjust(Runnable apply){if(liveBefore==null)return;String parentTrace=ActionTrace.enter(liveTrace);try{apply.run();if(projectSession!=null)projectSession.edited(project,true);if(timeline!=null)timeline.invalidate();if(previewControls!=null)previewControls.invalidate();renderLive();}catch(RuntimeException ignored){}finally{ActionTrace.leave(parentTrace);}}
    void cancelLiveAdjust(){transformPanel.clearGesture();String before=liveBefore;liveBefore=null;if(before==null)return;if(liveTrace!=null)liveTrace.end("cancelled");try{project=ProjectStore.decode(before);if(projectSession!=null)projectSession.edited(project,false);}catch(Exception e){throw new IllegalStateException(e);}renderInspector();renderLive();if(previewControls!=null)previewControls.invalidate();}
    /** Drag end: validate and record a single undo entry from the drag start. */
    void endLiveAdjust(String message,Runnable apply){
        String before=liveBefore;liveBefore=null;if(before==null)return;
        try{apply.run();project.validate();if(liveTrace!=null){ActionTrace.changes("layer_gesture",liveValues,project,liveTrace.id);liveTrace.end("success");}if(!before.equals(ProjectStore.encode(project))){pushUndo(before);changed(message);}else showLive();}
        catch(Exception e){if(liveTrace!=null)liveTrace.end("failure");CrashLogs.record("Edit rejected",e);try{project=ProjectStore.decode(before);}catch(Exception ignored){}changed(e.getMessage()==null?"Value not applied":e.getMessage());}
    }
    /** Rebuilds the top bar: project / Settings / Export normally; layer name / Duplicate / Delete / More when selected. */
    void renderHeader(){
        ActionTrace.context(this);
        if(monitorInfo!=null)monitorInfo.setText(project.name+"  ·  "+project.canvasLabel()+"  ·  "+project.frameRate+" fps");if(header==null)return;if(mobile!=null){mobile.header();return;}EditProject.Clip c=clip();EditProject.Overlay o=overlay();int count=multiCount();
        String key=count>1?"multi"+count:c!=null?"clip"+selected+c.name:o!=null?"overlay"+selectedOverlay+o.label():"none"+project.name+wideLayout;
        key+=":"+(projectSession==null?"Loading":projectSession.status())+":"+dirty+":"+tab+":"+addDrawer.category;if(key.equals(headerKey))return;headerKey=key;
        View focusedHeader=wideLayout?header.findFocus():null;Object focusedHeaderTag=focusedHeader==null?null:focusedHeader.getTag();
        header.removeAllViews();Configuration cfg=getResources().getConfiguration();
        if(!wideLayout&&(count>1||c!=null||o!=null)){
            header.addView(compactButton("✕","Deselect",v->deselect()),new LinearLayout.LayoutParams(dp(48),dp(48)));
            TextView name=label(count>1?count+" layers selected":(c!=null?c.name:o.label()),14,TEXT,true);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(dp(8),0,dp(4),0);
            name.setContentDescription(count>1?name.getText():"Selected layer "+name.getText()+". Tap to rename.");name.setMinHeight(dp(48));name.setGravity(Gravity.CENTER_VERTICAL);if(count<=1)name.setOnClickListener(v->renameSelection());
            header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            header.addView(headerIcon(count>1?"Group":"Duplicate",count>1?"Group selected layers":"Duplicate",v->{if(count>1)multiAction("Group");else duplicateSelected();}));
            header.addView(headerIcon("Delete","Delete",v->deleteSelection()));
            header.addView(headerIcon("More","More actions",v->moreMenu()));
            exportButton=null;projectLabel=null;return;
        }
        if(wideLayout){
            DesktopHeader desktopHeader=new DesktopHeader(this);header.addView(desktopHeader,new LinearLayout.LayoutParams(-1,-2));
            if(focusedHeaderTag instanceof String){View replacement=desktopHeader.findViewWithTag(focusedHeaderTag);if(replacement!=null)replacement.requestFocus();}
            return;
        }
        header.addView(headerIcon("Back","Back to Projects",v->saveAndProjects()));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_black_ice);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setContentDescription("BLACK ICE BI logo");header.addView(logo,new LinearLayout.LayoutParams(dp(38),dp(38)));
        LinearLayout brand=column();brand.setPadding(dp(8),0,dp(4),0);TextView wordmark=label("BLACK ICE",wideLayout?17:14,TEXT,true);wordmark.setLetterSpacing(wideLayout?.22f:.08f);wordmark.setSingleLine(true);wordmark.setAutoSizeTextTypeUniformWithConfiguration(10,wideLayout?17:14,1,android.util.TypedValue.COMPLEX_UNIT_SP);brand.addView(wordmark);
        projectLabel=label(project.name+(dirty?" •":""),10,MUTED,false);projectLabel.setMaxLines(1);projectLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);brand.addView(projectLabel);brand.setContentDescription(project.name);brand.setMinimumHeight(dp(52));
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(labelledIcon("Settings","Settings","Settings",v->showSettingsWindow()));
        exportButton=button("Export",v->exportMenu());exportButton.setTextSize(14);exportButton.setTextColor(BlackIceTheme.ON_ACCENT);exportButton.setBackground(BlackIceTheme.primary(getResources().getDisplayMetrics().density));LinearLayout.LayoutParams exportLp=new LinearLayout.LayoutParams(-2,dp(48));exportLp.leftMargin=dp(8);exportButton.setPadding(dp(22),0,dp(22),0);header.addView(exportButton,exportLp);
    }
    TextView workClockView(){TextView work=button(workClock.label==null?"◷ 00:00:00":workClock.label.getText().toString(),null);work.setOnClickListener(null);work.setClickable(false);work.setLongClickable(false);work.setFocusable(false);work.setTextSize(12);work.setBackgroundColor(android.graphics.Color.TRANSPARENT);work.setTypeface(android.graphics.Typeface.MONOSPACE);work.setSingleLine(true);work.setPadding(dp(6),0,dp(6),0);work.setContentDescription("Project work clock "+work.getText()+". Read only.");work.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));workClock.label=work;if(!getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("show-work-clock",true))work.setVisibility(View.GONE);return work;}
    /** Top-bar section tabs exist only in roomy wide windows. */
    boolean topTabs(){return wideLayout&&getResources().getConfiguration().screenWidthDp>=1100;}
    TextView labelledIcon(String icon,String title,String description,View.OnClickListener l){TextView b=button(title,l);b.setContentDescription(description);b.setTextSize(13);b.setTypeface(Typeface.DEFAULT);b.setCompoundDrawables(icon(icon,BlackIceTheme.ICE),null,null,null);b.setCompoundDrawablePadding(dp(8));b.setPadding(dp(12),0,dp(14),0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(BlackIceTheme.CONTROL));lp.leftMargin=dp(BlackIceTheme.SPACE);b.setLayoutParams(lp);return b;}
    android.graphics.drawable.Drawable panelBackground(){GradientDrawable d=new GradientDrawable();d.setColor(0xF0081320);d.setCornerRadius(dp(8));d.setStroke(dp(1),0xFF132A3D);return d;}
    /** Thin divider with a grip in the middle, for the resizable panel and timeline edges. */
    android.graphics.drawable.Drawable splitter(boolean vertical){return new android.graphics.drawable.Drawable(){final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        public void draw(Canvas c){Rect b=getBounds();p.setColor(0xFF0F2131);if(vertical)c.drawRect(b.centerX()-dp(.5f),b.top,b.centerX()+dp(.5f),b.bottom,p);else c.drawRect(b.left,b.centerY()-dp(.5f),b.right,b.centerY()+dp(.5f),p);
            p.setColor(0xFF3A5A74);if(vertical)c.drawRoundRect(b.centerX()-dp(1.5f),b.centerY()-dp(16),b.centerX()+dp(1.5f),b.centerY()+dp(16),dp(2),dp(2),p);else c.drawRoundRect(b.centerX()-dp(16),b.centerY()-dp(1.5f),b.centerX()+dp(16),b.centerY()+dp(1.5f),dp(2),dp(2),p);}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}};}
    /** Inspector list entry: leading icon, left-aligned label, full width. */
    TextView menuRow(String icon,String title,View.OnClickListener l){TextView b=button(title,l);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setTextSize(13);b.setTypeface(Typeface.DEFAULT);b.setCompoundDrawables(icon(icon,TEXT),null,null,null);b.setCompoundDrawablePadding(dp(14));b.setPadding(dp(16),0,dp(12),0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(50));lp.topMargin=dp(8);inspector.addView(b,lp);return b;}
    TextView headerIcon(String icon,String description,View.OnClickListener l){TextView b=compactButton("",description,l);b.setCompoundDrawables(icon(icon,TEXT),null,null,null);b.setPadding(dp(12),0,dp(12),0);b.setMinWidth(dp(48));return b;}
    android.graphics.drawable.Drawable icon(String name,int color){V1Icon icon=new V1Icon(name,color);icon.setBounds(0,0,dp(22),dp(22));return icon;}
    /** Two-column (three in wide mode) grid of equal tool buttons. */
    void gridAction(String title,Runnable action){int columns=wideLayout?3:2;if(gridRow==null||gridCount%columns==0){gridRow=row();LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(5);inspector.addView(gridRow,rp);}
        TextView b=button(title,v->action.run());b.setTextSize(11);LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(wideLayout?44:54),1);cell.rightMargin=dp(4);gridRow.addView(b,cell);gridCount++;}
    void flushGrid(){if(gridRow!=null){int columns=wideLayout?3:2;while(gridCount%columns!=0){gridRow.addView(new View(this),new LinearLayout.LayoutParams(0,dp(wideLayout?44:54),1));gridCount++;}}gridRow=null;gridCount=0;}
    void setStatic(int property,float value){EditProject.Clip c=clip();EditProject.Overlay o=overlay();
        if(c!=null)switch(property){case Motion.X:c.x=value;break;case Motion.Y:c.y=value;break;case Motion.HEIGHT:c.heightScale=value;break;case Motion.SCALE:c.scale=value;break;case Motion.ROTATION:c.rotation=value;break;case Motion.OPACITY:c.opacity=value;break;case Motion.INTENSITY:c.intensity=value;break;case Motion.VOLUME:c.volume=value;c.unmutedVolume=-1;break;case Motion.SKEW_X:c.skewX=value;break;case Motion.SKEW_Y:c.skewY=value;break;case Motion.ANCHOR_X:c.anchorX=value;break;case Motion.ANCHOR_Y:c.anchorY=value;break;}
        else if(o!=null)switch(property){case Motion.X:o.x=value;break;case Motion.Y:o.y=value;break;case Motion.HEIGHT:o.heightScale=value;break;case Motion.SCALE:o.scale=value;break;case Motion.ROTATION:o.rotation=value;break;case Motion.OPACITY:o.opacity=value;break;case Motion.INTENSITY:o.intensity=value;break;case Motion.SKEW_X:o.skewX=value;break;case Motion.SKEW_Y:o.skewY=value;break;case Motion.ANCHOR_X:o.anchorX=value;break;case Motion.ANCHOR_Y:o.anchorY=value;break;}
    }
    void renameSelection(){EditProject.Clip c=clip();EditProject.Overlay o=overlay();if((c==null&&o==null)||!layerEditable())return;
        numberDialog("Layer name",c!=null?c.name:o.label(),name->{if(name.isBlank()||name.length()>60)throw new IllegalArgumentException("Use a name of 1 to 60 characters.");edit("Layer renamed",()->{if(c!=null)c.name=name;else o.name=name;});});}
    void deleteSelection(){
        java.util.List<Integer> clips=selectedClips(),overlays=selectedOverlays();if(clips.isEmpty()&&overlays.isEmpty()||!layerEditable())return;
        if(AudioVisualizer.wouldOrphan(project,clips,overlays)){
            tell("Select the linked audio visualizers too, or delete them first.");
            return;
        }
        edit((clips.size()+overlays.size())>1?"Layers deleted • Undo is available":"Layer deleted • Undo is available",()->{
            java.util.List<Integer> cs=new ArrayList<>(clips),os=new ArrayList<>(overlays);cs.sort(java.util.Collections.reverseOrder());os.sort(java.util.Collections.reverseOrder());
            for(int i:cs)project.clips.remove(i);for(int i:os)project.overlays.remove(i);clearTimelineSelection();});
        panels.reset();
    }
    void moreMenu(){
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();boolean multi=multiCount()>1;java.util.List<String> items=new ArrayList<>();
        if(multi){
            java.util.List<Integer> sources=selectedClips();
            if(selectedOverlays().isEmpty()&&sources.size()>=2&&sources.size()<=4
                    &&sources.stream().allMatch(i->project.clips.get(i).supportsEffects()))items.add("Split Screen…");
            java.util.Collections.addAll(items,"Align starts","Align ends","Match duration","Close gaps on selected tracks","Group","Ungroup","Copy attributes…","Paste attributes…","Save as element","Duplicate","Delete");
        }
        else{
            if(o!=null){if(!o.adjustment&&o.imageUri==null&&o.shape==0)java.util.Collections.addAll(items,"Edit Text","Font","Size","Color","Alignment");else if(o.shape>0)items.add("Color");items.add("Duration");}
            if(c!=null&&c.image)items.add("Duration");
            if((c!=null&&c.supportsEffects())||(o!=null&&o.supportsEffects()))items.add("Chroma Key");
            items.add("Rename");if(c!=null&&c.track<EditProject.AUDIO_FIRST||o!=null&&o.imageUri!=null)items.add("Replace media…");
            java.util.Collections.addAll(items,"Copy attributes…","Paste attributes…","Copy keyframes at playhead","Paste keyframes at playhead","Save as element","Duplicate Above","Duplicate After");
            if(c!=null&&!c.image){items.add("Playback Speed: "+ToolPanels.trimZero(c.speed)+"×");items.add("Slip");}
            if(c!=null||o!=null&&!o.adjustment)items.add("Animation");
            if(c!=null)items.add("Move to layer / start time…");
            if(c!=null||o!=null)items.add("Close gaps on this track");
            items.add(selectionLocked()?"Unlock layer":"Lock layer");items.add(selectionHidden()?"Show layer":(c!=null&&c.track>=EditProject.AUDIO_FIRST?"Mute layer":"Hide layer"));
            if(o!=null&&o.adjustment)items.add("Locate selected layer");
            else if(c==null||c.track<EditProject.AUDIO_FIRST)java.util.Collections.addAll(items,"Locate selected layer","Center on canvas");
            items.add("Select multiple…");items.add("Delete");
        }
        String[] names=items.toArray(new String[0]);
        // A second native dialog must not take focus while the first list is
        // still consuming the tap that selected it. Keep the same selection
        // checks in splitScreenChoices, but only open it after More dismisses.
        final SplitScreenLayout.Request splitRequest=items.contains("Split Screen…")
                ?SplitScreenLayout.Request.capture(project,selectedClips()):null;
        final boolean[] openSplit={false};
        AlertDialog menu=new com.blackice.bc1.TraceDialogBuilder(this).setTitle(multi?multiCount()+" layers":"More")
                .setItems(names,(d,i)->{
                    if("Split Screen…".equals(names[i]))openSplit[0]=true;
                    else moreAction(names[i]);
                }).setNegativeButton("Close",null).create();
        menu.setOnDismissListener(d->{if(openSplit[0])main.post(()->splitScreenChoices(splitRequest));});
        menu.show();
    }
    boolean selectionLocked(){EditProject.Clip c=clip();EditProject.Overlay o=overlay();return c!=null?project.tracks[c.track].locked:o!=null&&o.locked;}
    boolean selectionHidden(){EditProject.Clip c=clip();EditProject.Overlay o=overlay();return c!=null?(c.track>=EditProject.AUDIO_FIRST?project.tracks[c.track].muted:project.tracks[c.track].hidden):o!=null&&o.hidden;}
    void moreAction(String name){
        if(name.startsWith("Playback Speed:")){panels.runTool("Speed");return;}
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();
        switch(name){
            case "Universal Color Picker":case "Chroma Key":case "Slip":case "Animation":case "Edit Text":case "Font":case "Size":case "Color":case "Alignment":case "Duration":panels.runTool(name);break;
            case "Rename":renameSelection();break;
            case "Replace media…":if(layerEditable())pick(REPLACE,c!=null?(c.image?"image/*":"video/*"):"image/*");break;
            case "Copy attributes…":copyAttributes();break;
            case "Paste attributes…":pasteAttributes();break;
            case "Copy keyframes at playhead":copyKeys();break;
            case "Paste keyframes at playhead":pasteKeys();break;
            case "Save as element":saveElement();break;
            case "Duplicate Above":duplicate(true);break;
            case "Duplicate After":duplicate(false);break;
            case "Duplicate":duplicateSelected();break;
            case "Move to layer / start time…":placementDialog();break;
            case "Close gaps on this track":if(layerEditable()){if(c!=null)edit("Gaps closed",()->LayerOps.closeGaps(project,java.util.List.of(c.track)));else tell("Text, shape and image layers each have their own row.");}break;
            case "Lock layer":case "Unlock layer":toggleTrackFlag(c,o,"lock");break;
            case "Hide layer":case "Show layer":case "Mute layer":toggleTrackFlag(c,o,"hide");break;
            case "Locate selected layer":locateSelected();break;
            case "Center on canvas":if(layerEditable())edit("Centered on canvas",()->alignLayer(0,0,true,true));break;
            case "Split Screen…":splitScreenChoices();break;
            case "Select multiple…":tell("Hold and drag empty space, or left-drag with a mouse. Long-press a clip or Ctrl/Shift-click to toggle it.");if(multiCount()==0){if(selected>=0)multiClips.add(selected);else if(selectedOverlay>=0)multiOverlays.add(selectedOverlay);}renderInspector();break;
            case "Delete":deleteSelection();break;
            default:multiAction(name);break;
        }
    }
    /** Layer-row flags are edits too (undoable), but are allowed on locked rows so they can be unlocked. */
    void toggleTrackFlag(EditProject.Clip c,EditProject.Overlay o,String flag){
        if(!editable())return;
        edit(flag.equals("lock")?"Layer lock changed":"Layer visibility changed",()->{
            if(c!=null){EditProject.Track t=project.tracks[c.track];if(flag.equals("lock"))t.locked=!t.locked;else if(c.track>=EditProject.AUDIO_FIRST)t.muted=!t.muted;else t.hidden=!t.hidden;}
            else if(o!=null){if(flag.equals("lock"))o.locked=!o.locked;else o.hidden=!o.hidden;}});
    }
    void multiAction(String name){
        java.util.List<Integer> clips=selectedClips(),overlays=selectedOverlays();if(!layerEditable())return;
        long reference=clips.isEmpty()?project.overlays.get(overlays.get(0)).startMs:project.placements().get(selected>=0?selected:clips.get(0)).startMs;
        long referenceEnd=clips.isEmpty()?project.overlays.get(overlays.get(0)).endMs:project.placements().get(selected>=0?selected:clips.get(0)).endMs;
        switch(name){
            case "Align starts":edit("Starts aligned",()->LayerOps.align(project,clips,overlays,false,reference));break;
            case "Align ends":edit("Ends aligned",()->LayerOps.align(project,clips,overlays,true,referenceEnd));break;
            case "Match duration":edit("Durations matched",()->{java.util.List<String> skipped=LayerOps.matchDuration(project,clips,overlays,referenceEnd-reference);if(!skipped.isEmpty())main.post(()->tell("Kept source limits for: "+String.join(", ",skipped)));});break;
            case "Close gaps":case "Close gaps on selected tracks":{java.util.Set<Integer> tracks=new java.util.TreeSet<>();for(int i:clips)tracks.add(project.clips.get(i).track);edit("Gaps closed on "+tracks.size()+" track(s)",()->LayerOps.closeGaps(project,tracks));break;}
            case "Group":edit("Layers grouped",()->LayerOps.group(project,clips,overlays));break;
            case "Ungroup":edit("Layers ungrouped",()->LayerOps.ungroup(project,clips,overlays));break;
            case "Save as element":saveElement();break;
            case "Copy attributes…":copyAttributes();break;
            case "Paste attributes…":pasteAttributes();break;
            case "Duplicate":
                if(MarqueeActions.active(this)){MarqueeActions.duplicate(this,clips,overlays);break;}
                edit("Layers duplicated",()->{java.util.List<Integer> cs=new ArrayList<>(clips);cs.sort(java.util.Collections.reverseOrder());for(int i:cs)LayerOps.duplicateInPlace(project,i);java.util.List<Integer> os=new ArrayList<>(overlays);os.sort(java.util.Collections.reverseOrder());for(int i:os)LayerOps.duplicateOverlay(project,i,false);multiClips.clear();multiOverlays.clear();});break;
            case "Delete":deleteSelection();break;
        }
    }
    /** Place separately timed image/video sources in fitted screen cells. */
    void splitScreenChoices(){
        if(!layerEditable())return;
        if(!selectedOverlays().isEmpty()){tell("Select video or image clips on separate timeline tracks.");return;}
        try{splitScreenChoices(SplitScreenLayout.Request.capture(project,selectedClips()));}
        catch(IllegalArgumentException e){tell(e.getMessage());}
    }
    void splitScreenChoices(SplitScreenLayout.Request request){
        if(request==null||!selectedOverlays().isEmpty()||!request.matches(project,selectedClips())){
            tell("Selection changed. Open Split Screen again.");return;
        }
        if(!layerEditable())return;
        final SplitScreenLayout.Layout[] choices=request.choices();
        String[] labels=new String[choices.length];for(int i=0;i<labels.length;i++)labels[i]=choices[i].label;
        // Selecting a layout does not alter the project. An explicit Apply
        // distinguishes a real confirmed layout edit from a dismissed dialog.
        final int[] choice={-1};
        AlertDialog dialog=new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Split Screen · fit clips")
                .setSingleChoiceItems(labels,-1,(d,i)->{
                    choice[0]=i;
                    ((AlertDialog)d).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                }).setPositiveButton("Apply",(d,w)->{
                    if(choice[0]<0)return;
                    if(!selectedOverlays().isEmpty()||!request.matches(project,selectedClips())||!layerEditable()){
                        tell("Selection changed. Open Split Screen again.");return;
                    }
                    edit("Split Screen applied",()->request.apply(project,selectedClips(),choices[choice[0]]));
                }).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false));
        dialog.show();
    }
    static final String[] ATTRIBUTE_NAMES=Attributes.NAMES;
    void copyAttributes(){
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c==null&&o==null){tell("Select a layer to copy from.");return;}
        boolean[] chosen={true,true,o!=null,false};
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Copy attributes").setMultiChoiceItems(ATTRIBUTE_NAMES,chosen,(d,i,on)->chosen[i]=on).setPositiveButton("Copy",(d,w)->{
            int mask=0;for(int i=0;i<4;i++)if(chosen[i])mask|=1<<i;copiedAttributes=c!=null?Attributes.of(c,mask):Attributes.of(o,mask);tell("Copied: "+Attributes.names(copiedAttributes.categories));}).setNegativeButton("Cancel",null).show();
    }
    void pasteAttributes(){
        if(copiedAttributes==null){tell("Copy attributes from a layer first.");return;}if(!layerEditable())return;
        java.util.List<String> names=new ArrayList<>();java.util.List<Integer> masks=new ArrayList<>();for(int i=0;i<4;i++)if((copiedAttributes.categories&(1<<i))!=0){names.add(ATTRIBUTE_NAMES[i]);masks.add(1<<i);}
        boolean[] chosen=new boolean[names.size()];java.util.Arrays.fill(chosen,true);
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Paste attributes").setMultiChoiceItems(names.toArray(new String[0]),chosen,(d,i,on)->chosen[i]=on).setPositiveButton("Paste",(d,w)->{
            int mask=0;for(int i=0;i<chosen.length;i++)if(chosen[i])mask|=masks.get(i);int requested=mask;
            edit("Attributes pasted",()->{int applied=0;for(int i:selectedClips())applied|=copiedAttributes.applyTo(project.clips.get(i),requested);for(int i:selectedOverlays())applied|=copiedAttributes.applyTo(project.overlays.get(i),requested);if(applied==0)throw new IllegalArgumentException("None of the copied attributes apply to this layer.");});}).setNegativeButton("Cancel",null).show();
    }
    Motion selectedMotion(){EditProject.Clip c=clip();EditProject.Overlay o=overlay();return c!=null?c.motion:o!=null?o.motion:null;}
    void copyKeys(){
        Motion m=selectedMotion();
        if(m==null)return;
        try{
            copiedKeys=Keyframes.copy(m,panels.motionTime(),panels.tolerance(),Keyframes.all());
        }catch(IllegalArgumentException invalid){
            tell("The keyframe range is too large to copy.");
            return;
        }
        tell(copiedKeys.isEmpty()?"No keyframes to copy on this layer.":"Keyframes copied ("+copiedKeys.keys.size()+" properties)");
    }
    void pasteKeys(){Motion m=selectedMotion();if(m==null)return;if(copiedKeys==null||copiedKeys.isEmpty()){tell("Copy keyframes first.");return;}if(!layerEditable())return;long t=panels.motionTime();edit("Keyframes pasted",()->Keyframes.paste(m,copiedKeys,t));}
    void jumpKeyframe(boolean next){jumpKeyframe(next,Keyframes.all());}
    void jumpKeyframe(boolean next,int... properties){
        Motion m=selectedMotion();if(m==null){tell("Select an animated layer to step between keyframes.");return;}
        long t=Keyframes.adjacent(m,panels.motionTime(),next,properties);if(t<0){tell(next?"No later keyframe":"No earlier keyframe");return;}
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();long timeline=c!=null?project.placements().get(selected).startMs+Math.round((t-c.inMs)/(double)c.speed):o.startMs+t;
        seek(timeline);for(int p:properties)if(Keyframes.keyAt(m,p,t,panels.tolerance())!=null){easingControls.select(p,t);break;}renderInspector();
    }
    void savePreset(String kind,int categories){
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c==null&&o==null)return;Attributes attributes=c!=null?Attributes.of(c,categories):Attributes.of(o,categories);
        if(attributes.categories==0){tell("Nothing to save for this layer.");return;}
        numberDialog("Preset name",kind.equals(PresetStore.ANIMATION)?"My animation":"My look",name->{presets.save(name,kind,attributes.encode());tell("Preset saved");renderInspector();});
    }
    void deletePreset(PresetStore.Preset preset){new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Delete “"+preset.name+"”?").setPositiveButton("Delete",(d,w)->{try{presets.delete(preset.id);renderInspector();}catch(IllegalArgumentException e){tell(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    void saveElement(){
        java.util.List<Integer> clips=new ArrayList<>(),overlays=new ArrayList<>();for(int i:selectedClips())if(project.clips.get(i).track<EditProject.AUDIO_FIRST)clips.add(i);overlays.addAll(selectedOverlays());
        if(clips.isEmpty()&&overlays.isEmpty()){tell("Select visual layers to save as an element.");return;}
        String payload=PresetStore.element(project,clips,overlays);numberDialog("Element name","My element",name->{presets.save(name,PresetStore.ELEMENT,payload);tell("Saved element • find it in + Add → Saved");});
    }
    void insertElement(PresetStore.Preset preset,long at){edit("Element added",()->{int added=PresetStore.insertElement(project,preset.payload,at);selected=-1;selectedOverlay=-1;multiClips.clear();multiOverlays.clear();tell("Added "+added+" layer(s)");});}
    void openTextSettings(){openTextSettings(false);}
    void openTextSettings(boolean forceNew){
        if(!editable())return;
        if(effectCatalog.showing)effectCatalog.close();
        workspace.revealInspector();
        if(mobile!=null)mobile.dismissed=false;
        tab=1;panels.reset();
        EditProject.Overlay existing=overlay();
        if(!forceNew&&existing!=null&&!existing.adjustment&&existing.shape==0&&existing.imageUri==null&&existing.visualizerClipId==null){
            panels.category("Text & Style");return;
        }
        panels.open("Text settings",()->{
            EditText box=new EditText(this);
            box.setTextColor(TEXT);box.setHintTextColor(MUTED);box.setHint("Type your text");
            box.setMinLines(2);box.setMaxLines(6);box.setContentDescription("New layer text");
            box.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});
            panels.bindTextDraft(box,null);
            inspector.addView(box,new LinearLayout.LayoutParams(-1,-2));
            inspector.addView(button("Add text layer",v->{
                String value=box.getText().toString();
                if(value.trim().isEmpty()){box.setError("Enter text");return;}
                int before=project.overlays.size();
                addOverlay(0,value,1f);
                if(project.overlays.size()>before){hideEditorKeyboard();panels.reset();panels.category("Text & Style");}
            }),new LinearLayout.LayoutParams(-1,dp(48)));
        });
        workspace.apply();
    }
    void addAdjustmentLayer(){
        if(!editable())return;
        if(project.regularOverlayCount()>=20){tell("Up to 20 overlay layers.");return;}
        long end=project.durationMs();
        if(end<EditProject.MIN_CLIP_MS)end=3000;
        long start=end-project.playheadMs<EditProject.MIN_CLIP_MS?0:project.playheadMs;
        EditProject.Overlay layer=EditProject.Overlay.adjustment(start,end);
        edit("Adjustment layer added",()->{
            project.overlays.add(layer);multiClips.clear();multiOverlays.clear();
            selected=-1;selectedOverlay=project.overlays.size()-1;tab=1;
            panels.reset();if(mobile!=null)mobile.dismissed=false;
        });
        if(overlay()==layer)panels.category("Effects");
    }
    static EditProject.Overlay textLayer(String text,float scale,long at){
        EditProject.Overlay o=new EditProject.Overlay();o.shape=0;o.text=text;
        o.scale=Math.max(.1f,Math.min(2,scale*.7f));
        o.startMs=at;o.endMs=at+Math.max(EditProject.MIN_CLIP_MS,3000);
        return o;
    }
    void addOverlay(int shape,String text,float scale){
        if(shape>0){addShapeAt(shape,QuickInsertion.start(project.playheadMs,3000),project.overlays.size());return;}
        if(!editable())return;if(project.regularOverlayCount()>=20){tell("Up to 20 text, shape and image layers.");return;}
        long at=addDrawer.insertTime();
        edit("Text added",()->{project.overlays.add(textLayer(text,scale,at));selected=-1;selectedOverlay=project.overlays.size()-1;tab=1;});
    }
    void toggleMarker(){LandmarkControls.add(this,project.playheadMs);}
    void jumpMarker(boolean next){long now=project.playheadMs,best=-1;for(EditProject.Landmark marker:project.landmarks){long m=marker.timeMs;if(next&&m>now&&(best<0||m<best))best=m;if(!next&&m<now&&(best<0||m>best))best=m;}if(best<0){tell(next?"No later marker":"No earlier marker");return;}seek(best);}
    void detectBeats(){AudioCueTools.beats(this);}
    void loopDialog(){
        if(project.loopInMs>=0){edit("Loop range cleared",()->{project.loopInMs=-1;project.loopOutMs=-1;});return;}
        EditProject.Clip c=clip();long start=c!=null?project.placements().get(selected).startMs:project.playheadMs,end=c!=null?project.placements().get(selected).endMs:Math.min(project.durationMs(),project.playheadMs+2000);
        LinearLayout f=form();EditText in=field(f,"Loop start (seconds)",seconds(start)),out=field(f,"Loop end (seconds)",seconds(end));f.addView(note("Playback repeats this range. To export just this section, choose Selected range in Export."));
        dialog("Loop range",f,()->{long a=parseMs(in.getText().toString().trim()),b=parseMs(out.getText().toString().trim());edit("Loop range set",()->{project.loopInMs=a;project.loopOutMs=b;});},null);
    }
    void openAppSettings(){try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null)));}catch(ActivityNotFoundException e){tell("Open Android Settings → Apps → BLACK ICE to manage media access.");}}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==VoiceOver.REQUEST){voiceOver.permissionResult();return;}if(request==MEDIA_ACCESS){addDrawer.refresh();renderInspector();}}
    /** Replaces media, keeping timing, transforms, effects and animation; explains source-length conflicts. */
    void replaceMedia(Uri uri){
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c==null&&o==null)return;importing=true;tell("Copying replacement media…");
        io.execute(()->{try{EditProject.Clip fresh=new MediaImporter(this).importClip(uri,false,o!=null?1024:2048);main.post(()->{importing=false;if(isDestroyed())return;
            if(o!=null){edit("Media replaced",()->o.imageUri=fresh.uri);return;}
            if(c.image!=fresh.image){tell(c.image?"Replace a picture with another picture.":"Replace a video with another video.");return;}
            long needed=c.outMs-c.inMs;
            Runnable apply=()->edit("Media replaced",()->{c.audio.clearDucking();c.uri=fresh.uri;c.name=fresh.name;c.width=fresh.width;c.height=fresh.height;
                if(c.image){c.sourceDurationMs=Math.max(fresh.sourceDurationMs,c.outMs);return;}
                c.sourceDurationMs=fresh.sourceDurationMs;if(c.outMs>fresh.sourceDurationMs){long length=Math.min(needed,fresh.sourceDurationMs);c.inMs=Math.max(0,fresh.sourceDurationMs-length);if(c.outMs-c.inMs>length||c.outMs>fresh.sourceDurationMs){c.inMs=0;c.outMs=length;}}});
            if(!c.image&&fresh.sourceDurationMs<needed)new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Replacement is shorter").setMessage("The new video is "+seconds(fresh.sourceDurationMs)+" s, but this clip uses "+seconds(needed)+" s of source. Replacing will shorten the clip to "+seconds(fresh.sourceDurationMs)+" s; later main-sequence clips move earlier. Transforms, effects and animation are kept.")
                .setPositiveButton("Shorten and replace",(d,w)->apply.run()).setNegativeButton("Cancel",null).show();
            else apply.run();});}catch(Exception e){main.post(()->{importing=false;tell("Replace failed: "+e.getMessage());});}});
    }
    // ---- Transform helpers used by TransformPanel and preview editing -------------------------------
    int[] exportSize(){return project.canvasSize(1080);}
    double previewAspect(){int[] s=project.canvasSize(project.previewHeight);return s[0]/(double)s[1];}
    double frameAspect(){int[] s=exportSize();return s[0]/(double)s[1];}
    float aspectOf(){return transformPanel.current().aspect;}
    void setAspect(float aspect){EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c!=null&&c.heightScale>=0||o!=null&&o.heightScale>=0)transformPanel.write(Motion.HEIGHT,transformPanel.current().scale*aspect);if(c!=null)c.aspect=aspect;else if(o!=null)o.aspect=aspect;}
    void setFlip(boolean horizontal){EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c!=null){if(horizontal)c.flipH=!c.flipH;else c.flipV=!c.flipV;}else if(o!=null){if(horizontal)o.flipH=!o.flipH;else o.flipV=!o.flipV;}}
    final EasingControls easingControls=new EasingControls(this);
    final SelectionGeometry selectionGeometry=new SelectionGeometry(this);
    RectF layerBounds(EditProject.Clip c,EditProject.Overlay o){return o!=null&&o.adjustment?new RectF():selectionGeometry.bounds(c,o);}
    double[] layerHalf(){return layerHalf(clip(),overlay());}
    double[] layerHalf(EditProject.Clip c,EditProject.Overlay o){RectF b=layerBounds(c,o);return new double[]{Math.max(Math.abs(b.left),Math.abs(b.right)),Math.max(Math.abs(b.top),Math.abs(b.bottom))};}
    void moveAnchor(float ax,float ay){TransformMath.Transform t=transformPanel.current();float[] p=TransformMath.repositionForAnchor(t,frameAspect(),ax,ay);transformPanel.write(Motion.X,p[0]);transformPanel.write(Motion.Y,p[1]);transformPanel.write(Motion.ANCHOR_X,ax);transformPanel.write(Motion.ANCHOR_Y,ay);}
    void alignLayer(int horizontal,int vertical,boolean x,boolean y){double[] half=layerHalf();float[] p=TransformMath.align(transformPanel.current(),frameAspect(),half[0],half[1],horizontal,vertical,x,y);if(x)transformPanel.write(Motion.X,p[0]);if(y)transformPanel.write(Motion.Y,p[1]);}
    void nudge(int pixelsX,int pixelsY){if(clip()==null&&overlay()==null||!layerEditable())return;int[] size=exportSize();TransformMath.Transform t=transformPanel.current();float x=t.x+pixelsX*TransformMath.pixelX(size[0]),y=t.y+pixelsY*TransformMath.pixelY(size[1]);edit("Nudged",()->{transformPanel.write(Motion.X,x);transformPanel.write(Motion.Y,y);});}
    /** Fit (0), Fill (1) or Original Size (2); source dimensions are measured once when unknown. */
    void fitLayer(int mode){
        EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c==null&&o==null||!layerEditable())return;
        if(c!=null&&(c.width<=0||c.height<=0)){tell("Measuring source size…");io.execute(()->{int[] size=MediaImporter.measure(this,c.uri,c.image);main.post(()->{if(size==null){tell("Cannot read this media's size.");return;}c.width=size[0];c.height=size[1];fitLayer(mode);});});return;}
        double A=frameAspect();int[] export=exportSize();
        edit(new String[]{"Fit","Fill","Original size"}[mode]+" applied",()->{
            float scale;
            if(c!=null){double content=c.width/(double)c.height;scale=mode==0?1:mode==1?TransformMath.fillScale(A,content):TransformMath.originalScale(export[0],export[1],c.width,c.height);}
            else{double[] half=layerHalf();double fit=Math.min(A/2/half[0],.5/half[1]),fill=Math.max(A/2/half[0],.5/half[1]);scale=(float)(transformPanel.current().scale*(mode==0?fit:mode==1?fill:1/transformPanel.current().scale));}
            transformPanel.write(Motion.SCALE,TransformMath.clamp(scale,.05f,Motion.MAX_SCALE));setAspect(1);
            if(mode<2){transformPanel.write(Motion.X,0);transformPanel.write(Motion.Y,0);}
        });
    }
    /** Pans the preview so an offscreen layer is visible; the layer itself is not moved. */
    void locateSelected(){
        if(clip()==null&&overlay()==null)return;double[] half=layerHalf();TransformMath.Transform t=transformPanel.current();double A=frameAspect();
        // Bounds in a view where the frame spans [0,A] × [0,1]; zoom out until frame and layer both fit.
        float[] b=TransformMath.bounds(TransformMath.corners(t,(float)A,1,half[0],half[1]));
        float left=Math.min(0,b[0]),top=Math.min(0,b[1]),right=Math.max((float)A,b[2]),bottom=Math.max(1,b[3]);
        previewZoom=TransformMath.clamp(Math.min((float)A/(right-left),1/(bottom-top)),.2f,1);
        previewPanX=(float)(.5-(left+right)/2/A);previewPanY=.5f-(top+bottom)/2;if(monitor!=null)monitor.requestLayout();
        tell(TransformMath.offscreen(t,A,half[0],half[1])?"Layer is outside the frame • preview zoomed out to show it (tap Fit view to reset)":"Selected layer is in view");if(previewControls!=null)previewControls.invalidate();
    }
    void resetPreviewView(){previewZoom=1;previewPanX=0;previewPanY=0;if(monitor!=null)monitor.requestLayout();if(previewControls!=null)previewControls.invalidate();}
    /** Before/after: hold Compare to preview the project as it was when the current layer was selected. */
    void compare(boolean start){
        if(start){if(compareSnapshot==null){tell("Select a layer and adjust it to compare before and after.");return;}comparing=true;showLive();}
        else if(comparing){comparing=false;showLive();}
        if(previewControls!=null)previewControls.invalidate();
    }
    void previewMove(float x,float y){previewMoveX=x;previewMoveY=y;if(previewControls!=null)previewControls.invalidate();}
    EditProject.Overlay overlay(){return selected<0&&selectedOverlay>=0&&selectedOverlay<project.overlays.size()?project.overlays.get(selectedOverlay):null;}
    void overlayTools(){EditProject.Overlay o=overlay();inspector.addView(note(o.imageUri==null?"Text: "+o.text:"Image overlay"));
        if(o.imageUri==null){addAction("Edit Text",()->numberDialog("Edit Text",o.text,value->edit("Text updated",()->o.text=value)));
            addAction("Font",()->new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Font").setItems(new String[]{"Sans serif","Serif","Monospace"},(d,i)->edit("Font updated",()->o.font=new String[]{"sans-serif-medium","serif","monospace"}[i])).show());
            addAction("Size",()->numberDialog("Text size (0.1 to 2)",String.valueOf(o.scale),value->edit("Text size updated",()->o.scale=Float.parseFloat(value))));
            addAction("Color",()->panels.category("Color & Fill"));
            addAction("Alignment",()->new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Alignment at text anchor").setItems(new String[]{"Left","Center","Right"},(d,i)->edit("Alignment updated",()->o.alignment=i)).show());}
        addAction("Duration: "+seconds(o.endMs-o.startMs)+" s",()->numberDialog("Duration (seconds)",seconds(o.endMs-o.startMs),value->edit("Duration updated",()->{long length=parseMs(value);if(length<100)throw new IllegalArgumentException("Keep at least 0.10 seconds");o.endMs=Math.addExact(o.startMs,length);})));
        addAction("Transform",()->{LinearLayout f=form();EditText x=field(f,"X (−1 to 1)",String.valueOf(o.x)),y=field(f,"Y (−1 to 1)",String.valueOf(o.y)),size=field(f,"Scale factor (0.1 to 100)",String.valueOf(o.scale));dialog("Overlay transform",f,()->edit("Transform updated",()->{o.x=parseFloat(x);o.y=parseFloat(y);o.scale=parseFloat(size);}),null);});
        addAction("Opacity",()->percentPanel("Opacity",o.opacity,1,value->o.opacity=value));
        addAction("Keyframes",()->{
            if(o==overlay())motionDialog(o.motion,panels.motionTime(),o.endMs-o.startMs,panels.currentPose(),false);
        });
        addAction("Timing / advanced",()->overlayDialog(o));
        addAction("Remove overlay",()->edit("Overlay removed",()->{project.overlays.remove(o);selectedOverlay=-1;}));
    }
    /** Runs ICE Lite on a generated 8-layer 1080p60 project and reports speed and a 15-minute estimate. */
    void exportSubtitles(boolean vtt){
        if(!editable())return;
        if(com.blackice.bc1.core.SubtitleFiles.captions(project).isEmpty()){tell("Generate captions first.");return;}
        try {
            java.io.File snapshot=java.io.File.createTempFile("subtitles-", ".txt", getCacheDir());
            java.nio.file.Files.write(snapshot.toPath(),com.blackice.bc1.core.SubtitleFiles.encode(project,vtt).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            pendingSubtitleExport=snapshot.getAbsolutePath();
        } catch(java.io.IOException e){tell("Could not prepare subtitles: "+e.getMessage());return;}
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(vtt?"text/vtt":"application/x-subrip").putExtra(Intent.EXTRA_TITLE,project.name.replaceAll("[^a-zA-Z0-9 ._-]","_")+(vtt?".vtt":".srt"));
        try{startActivityForResult(intent,SUBTITLE_EXPORT);}catch(ActivityNotFoundException e){if(pendingSubtitleExport!=null)new java.io.File(pendingSubtitleExport).delete();pendingSubtitleExport=null;tell("No document provider is installed.");}
    }

    /** Auto captions: whisper speech-to-text on the timeline (or the selected clip), added as a caption text group. */
    void speechToText(){EditProject.Clip source=clip();if(source==null||source.image){tell("Select an audio clip or video with speech in the timeline, then choose Speech to Text.");return;}autoCaptions();}
    void autoCaptions(){
        if(!editable())return;
        if(com.blackice.bc1.captions.CaptionService.isRunning()){
            new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Auto captions running").setMessage(getSharedPreferences(com.blackice.bc1.captions.CaptionService.PREFS,MODE_PRIVATE).getString("status","Captioning…"))
                .setPositiveButton("Cancel captions",(d,w)->com.blackice.bc1.captions.CaptionService.cancel(this)).setNegativeButton("Keep going",null).show();return;}
        if(!com.blackice.bc1.captions.WhisperLib.available()){tell("Auto captions are not available on this device's CPU type.");return;}
        if(project.clips.isEmpty()){tell("Add a video or audio clip with speech first.");return;}
        if(!SpeechProvision.ready(this))return;
        android.content.SharedPreferences prefs=getSharedPreferences(com.blackice.bc1.captions.CaptionService.PREFS,MODE_PRIVATE);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(8),dp(20),0);
        com.blackice.bc1.captions.SpeechModels.Model[] models=new com.blackice.bc1.captions.SpeechModels.Model[]{com.blackice.bc1.captions.SpeechModels.Model.BASE_EN};
        String[] modelLabels=new String[models.length];
        for(int i=0;i<models.length;i++)modelLabels[i]=models[i].label + " • offline";
        android.widget.Spinner model=spinner(box,"Speech model",modelLabels,Math.max(0,java.util.Arrays.asList(models).indexOf(modelOr(prefs.getString("bundledModelChoice","BASE_EN")))));
        String[] languageLabels=new String[com.blackice.bc1.captions.Transcriber.LANGUAGES.length];int languageIndex=0;
        for(int i=0;i<languageLabels.length;i++){languageLabels[i]=com.blackice.bc1.captions.Transcriber.LANGUAGES[i][1];if(com.blackice.bc1.captions.Transcriber.LANGUAGES[i][0].equals(prefs.getString("language","auto")))languageIndex=i;}
        android.widget.Spinner language=spinner(box,"Spoken language",languageLabels,languageIndex);
        android.widget.CheckBox translate=new android.widget.CheckBox(this);translate.setText("Translate captions to English");translate.setChecked(prefs.getBoolean("translate",false));box.addView(translate);
        Runnable updateLanguage = () -> {
            boolean english = models[model.getSelectedItemPosition()].englishOnly();
            language.setEnabled(!english); translate.setEnabled(!english);
            if (english) { language.setSelection(1); translate.setChecked(false); }
        };
        model.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) { updateLanguage.run(); }
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        updateLanguage.run();
        EditProject.Clip clip=selected>=0&&selected<project.clips.size()?project.clips.get(selected):null;
        android.widget.CheckBox onlyClip=new android.widget.CheckBox(this);
        if(clip!=null&&!clip.image){onlyClip.setText("Only the selected clip ("+clip.name+")");onlyClip.setChecked(true);box.addView(onlyClip);}
        int existing=0;for(EditProject.Overlay o:project.overlays)if(com.blackice.bc1.core.CaptionBuilder.GROUP.equals(o.group))existing++;
        TextView info=new TextView(this);info.setTextColor(0xFFB8C7D9);info.setPadding(0,dp(10),0,0);
        info.setText("Ice Voice 01 uses Whisper Base English offline. Speech stays on this phone. The separate music bed is excluded; music inside footage may still be heard."+(existing>0?"\n\nThe "+existing+" existing captions in the chosen range will be replaced (Undo restores them).":"")+"\n\nYou can leave the app while it runs.");
        box.addView(info);
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Ice Voice 01 · Auto captions").setView(box).setNegativeButton("Cancel",null)
            .setPositiveButton("Start",(d,w)->{
                com.blackice.bc1.captions.Transcriber.Options o=new com.blackice.bc1.captions.Transcriber.Options();
                o.model=models[model.getSelectedItemPosition()];o.language=com.blackice.bc1.captions.Transcriber.LANGUAGES[language.getSelectedItemPosition()][0];
                o.translate=translate.isChecked();if(o.model.englishOnly()){o.language="en";o.translate=false;}o.clipId=clip!=null&&onlyClip.isChecked()?clip.id:null;
                prefs.edit().putString("bundledModelChoice",o.model.name()).putString("model",o.model.name()).putString("language",o.language).putBoolean("translate",o.translate).apply();
                pausePlayback();saveNow();
                try{com.blackice.bc1.captions.CaptionService.start(this,ProjectStore.snapshot(project),o);tell("Auto captions started");}
                catch(Exception e){tell("Cannot start captions: "+e.getMessage());}
            }).show();
    }
    private static com.blackice.bc1.captions.SpeechModels.Model modelOr(String name){try{return com.blackice.bc1.captions.SpeechModels.Model.valueOf(name);}catch(RuntimeException e){return com.blackice.bc1.captions.SpeechModels.Model.BASE_EN;}}
    private android.widget.Spinner spinner(LinearLayout into,String label,String[] items,int index){
        TextView title=new TextView(this);title.setText(label);title.setTextColor(0xFFB8C7D9);title.setPadding(0,dp(8),0,0);into.addView(title);
        android.widget.Spinner s=new android.widget.Spinner(this);s.setAdapter(new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,items));s.setSelection(index);s.setContentDescription(label);into.addView(s);return s;
    }
    void speechModels(){ SpeechProvision.show(this); }
    /** Transcribes a built-in 11-second speech sample with the chosen model and reports speed. */
    void speechBenchmark(){
        if(!SpeechProvision.ready(this))return;
        com.blackice.bc1.captions.SpeechModels.Model[] models=new com.blackice.bc1.captions.SpeechModels.Model[]{com.blackice.bc1.captions.SpeechModels.Model.BASE_EN};
        String[] labels=new String[models.length];for(int i=0;i<models.length;i++)labels[i]=models[i].label + " • offline";
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Captions speed test: pick a model").setItems(labels,(d,which)->{
            java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
            AlertDialog running=new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Captions speed test").setMessage("Preparing…").setNegativeButton("Stop",(d2,w)->stop.set(true)).setCancelable(false).show();
            new Thread(()->{String report;
                try{report=com.blackice.bc1.captions.SpeechBenchmark.run(this,models[which],stop,text->main.post(()->{if(running.isShowing())running.setMessage(text);}));}
                catch(java.util.concurrent.CancellationException e){report=null;}
                catch(Throwable t){report="Speed test failed: "+t.getMessage();}
                final String text=report;
                main.post(()->{if(running.isShowing())running.dismiss();if(text==null||isDestroyed())return;
                    new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Captions speed test").setMessage(text)
                        .setPositiveButton("Copy result",(d3,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("BC-1 captions speed test",text));tell("Result copied");})
                        .setNegativeButton("Close",null).show();});
            },"bc1-speech-benchmark").start();
        }).setNegativeButton("Close",null).show();
    }
    void engineBenchmark(){
        if(exporting()){tell("Wait for the current export to finish.");return;}
        java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        AlertDialog running=new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Engine benchmark").setMessage("Generating a 1080p60 test clip, then exporting 8 layers of it for 10 seconds…\nKeep the app open.")
                .setNegativeButton("Stop",(d,w)->stop.set(true)).setCancelable(false).show();
        new Thread(()->{String report;
            try{report=com.blackice.bc1.engine.bc.EngineBenchmark.run(this,8,60,10_000,stop,p->main.post(()->{if(running.isShowing())running.setMessage("Exporting 8 layers × 1080p60… "+p+"%");})).describe();}
            catch(java.util.concurrent.CancellationException e){report=null;}
            catch(Throwable t){report="Benchmark failed: "+t;}
            final String text=report;
            main.post(()->{if(running.isShowing())running.dismiss();if(text==null||isDestroyed())return;
                new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Engine benchmark").setMessage(text)
                    .setPositiveButton("Copy result",(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("BC-1 engine benchmark",text));tell("Benchmark result copied");})
                    .setNegativeButton("Close",null).show();});
        },"bc1-benchmark").start();
    }
    void deviceVideoReport(){
        io.execute(()->{String report;try{report=com.blackice.bc1.engine.bc.DeviceVideoReport.build(this);}catch(RuntimeException e){report="Codec query failed: "+e.getMessage();}final String text=report;
            main.post(()->{if(isDestroyed())return;new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Device video capabilities").setMessage(text)
                .setPositiveButton("Copy report",(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("BC-1 device video capabilities",text));tell("Report copied");})
                .setNegativeButton("Close",null).show();});});
    }
    void exportDiagnostics(){
        android.content.SharedPreferences prefs=getSharedPreferences(ExportService.PREFS,MODE_PRIVATE);
        String report="BLACK ICE v"+appVersion()+" • Android API "+android.os.Build.VERSION.SDK_INT+"\n\n"+
                prefs.getString(ExportService.LAST_FAILURE,"No export failure recorded.")+"\n\n"+
                "Last failure is retained after successful exports. This summary excludes media names, paths and exception messages.";
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Export diagnostics").setMessage(report)
                .setPositiveButton("Copy report",(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                    .setPrimaryClip(android.content.ClipData.newPlainText("BC-1 export diagnostics",report));tell("Export diagnostics copied");})
                .setNegativeButton("Close",null).show();
    }
    void moveClip(int delta){if(!editable())return;int next=selected+delta;if(next<0||next>=project.clips.size())return;remember();project.move(selected,delta);selected=next;changed("Clip moved");}
    void trimDialog() {
        EditProject.Clip c=clip();if(c==null||!editable())return;if(c.image){durationDialog();return;}
        LinearLayout form=form();EditText start=field(form,"Source in (seconds)",seconds(c.inMs));EditText end=field(form,c.image?"Source out / duration (seconds)":"Source out (seconds)",seconds(c.outMs));
        form.addView(note("Source length: "+seconds(c.sourceDurationMs)+" s. Edits do not change the imported file."));
        dialog("Trim clip",form,()->{long in=parseMs(start.getText().toString()),out=parseMs(end.getText().toString());
            edit("Trim applied",()->project.trim(selected,in,out));},null);
    }
    void overlayDialog(EditProject.Overlay existing) {
        if(!editable())return;if(existing==null&&project.regularOverlayCount()>=20){tell("This preview supports up to 20 overlays.");return;}EditProject.Overlay o=existing==null?new EditProject.Overlay():existing;
        if(existing==null){o.startMs=project.playheadMs;o.endMs=Math.max(o.startMs+100,Math.min(project.durationMs(),o.startMs+3000));}
        LinearLayout form=form();EditText text=o.imageUri==null?field(form,"Text (up to 200 characters)",o.text):null;
        EditText start=field(form,"Start (seconds)",seconds(o.startMs)),end=field(form,"End (seconds)",seconds(o.endMs));
        EditText x=field(form,"Horizontal: −1 left, 0 center, 1 right",String.valueOf(o.x));
        EditText y=field(form,"Vertical: −1 bottom, 0 center, 1 top",String.valueOf(o.y));
        EditText scale=field(form,"Size: 0.1 to 2",String.valueOf(o.scale));EditText opacity=field(form,"Opacity: 0 to 1",String.valueOf(o.opacity));
        dialog(existing==null?"Add overlay":"Edit overlay",form,()->{
            long s=parseMs(start.getText().toString()),e=parseMs(end.getText().toString());
            float xx=parseFloat(x),yy=parseFloat(y),ss=parseFloat(scale),aa=parseFloat(opacity);String title=text==null?o.text:text.getText().toString();
            if(s<0||e<=s||Math.abs(xx)>1||Math.abs(yy)>1||ss<.1f||ss>2||aa<0||aa>1||title.length()>200)throw new IllegalArgumentException("Check the time range and position / size limits.");
            remember();o.startMs=s;o.endMs=e;o.x=xx;o.y=yy;o.scale=ss;o.opacity=aa;o.text=title;if(existing==null)project.overlays.add(o);changed("Overlay saved");
        },existing==null?null:()->{remember();new ParentTransforms(project).detachChildrenOf(java.util.Collections.singleton(o.id),project.playheadMs);project.overlays.remove(o);changed("Overlay removed");});
    }
    void musicDialog() {
        EditProject.Music m=project.music;LinearLayout form=form();form.addView(note(m.name));
        EditText in=field(form,"Source in (seconds)",seconds(m.inMs)),out=field(form,"Source out (seconds)",seconds(m.outMs));
        EditText start=field(form,"Start on timeline (seconds)",seconds(m.startMs)),volume=field(form,"Music volume: 0 to 1",String.valueOf(m.volume));
        CheckBox loop=new CheckBox(this);loop.setText("Loop trimmed music to end of project");loop.setTextColor(TEXT);loop.setChecked(m.loop);form.addView(loop);
        dialog("Music track",form,()->{long a=parseMs(in.getText().toString()),b=parseMs(out.getText().toString()),s=parseMs(start.getText().toString());float v=parseFloat(volume);
            if(a<0||b>m.sourceDurationMs||b-a<100||s<0||v<0||v>1)throw new IllegalArgumentException("Choose a valid audio range and volume.");
            remember();m.inMs=a;m.outMs=b;m.startMs=s;m.volume=v;m.loop=loop.isChecked();changed("Music updated");
        },()->{remember();project.music=null;changed("Music removed");});
    }
    void createFromDialog(EditProject created){io.execute(()->{try{store.save(created);main.post(()->openProject(created.id));}catch(Exception error){main.post(()->tell(error.getMessage()));}});}
    void projectsMenu() {
        if(!editable())return;new com.blackice.bc1.TraceDialogBuilder(this).setTitle("BLACK ICE projects").setItems(new String[]{"New project","Recent projects","Rename project","Save project","Undo","Redo"},(d,index)->{
            if(index==0)NewProjectDialog.show(this,this::createFromDialog);
            if(index==1){saveNow();io.execute(()->{java.util.List<ProjectStore.Entry> recent=store.recent();main.post(()->{if(isDestroyed())return;
                if(recent.isEmpty()){tell("No saved projects yet.");return;}
                new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Recent projects").setItems(recent.stream().map(e->e.name).toArray(String[]::new),(x,i)->openProject(recent.get(i).id)).show();});});}
            if(index==2)numberDialog("Project name",project.name,name->{if(name.isBlank()||name.length()>120)throw new IllegalArgumentException("Use a name from 1 to 120 characters.");remember();project.name=name;changed("Project renamed");});
            if(index==3){saveNow();tell("Saving project…");}if(index==4)undo(false);if(index==5)undo(true);
        }).show();
    }
    void openProject(String id){if(projectSession!=null){projectSession.model=project;projectSession.save(()->{projectSession.finish();releasePreview();undo.clear();redo.clear();clearTimelineSelection();loadSession(id);});}else loadSession(id);}
    void chooseMode(){if(uiLocked){tell("Unlock to change workspace layout");return;}new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Workspace layout").setSingleChoiceItems(BlackIceDialog.choiceAdapter(this,"Workspace layout",new String[]{"Auto • phone / tablet / DeX","Phone portrait workspace","Wide tablet / DeX workspace"}),mode.ordinal(),(d,i)->{mode=LayoutPolicy.Preference.values()[i];getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("mode",mode.name()).apply();d.dismiss();buildWorkspace();}).show();}
    void openMediaBrowser(){
        if(!editable())return;
        if(mediaBrowser==null||!mediaBrowser.isShown()){tab=0;addDrawer.category=0;if(mobile!=null)mobile.dismissed=false;renderInspector();}
        mediaImportWindow.restoreOpen=true;
        getWindow().getDecorView().post(()->{if(mediaImportWindow.restoreOpen)mediaImportWindow.show();});
    }
    void pick(int request,String type) {
        if(!editable())return;if(request==OVERLAY&&project.regularOverlayCount()>=20){tell("This preview supports up to 20 overlays.");return;}Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(request==IMPORT){intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"video/*","image/*","audio/*"});intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);}
        try{startActivityForResult(intent,request);}catch(ActivityNotFoundException e){tell("No document picker is installed.");}
    }
    UniversalColorPicker.Pending pickerRequest;
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==6373){UniversalColorPicker.result(this,result,data);return;}
        if(GradePanel.onActivityResult(this,request,result,data))return;
        if (request == ReverseTool.LOCATE) {
            reverseTool.located(result == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if (request == SpeechProvision.REQUEST) {
            if(result == RESULT_OK && data != null && data.getData() != null) SpeechProvision.install(this, data.getData());
            return;
        }
        if (request == ExportDestination.PICK_FOLDER) {
            ExportDestination.picked(this, result == RESULT_OK ? data : null);
            return;
        }
        if (request == IceExchange.REQUEST) {
            exportPickerPending = false;
            if (result != RESULT_OK || data == null || data.getData() == null) {
                IceExchange.clear(this);
                ExportDestination.reopen(this);
                return;
            }
            IceExchange.picked(this, result == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if(mediaImportWindow!=null&&mediaImportWindow.onActivityResult(request,result,data))return;if(request==EXPORT){exportPickerPending=false;if(result!=RESULT_OK||data==null||data.getData()==null){ExportDestination.reopen(this);return;}}if(result!=RESULT_OK||data==null){
            if(request==SUBTITLE_EXPORT&&pendingSubtitleExport!=null){new java.io.File(pendingSubtitleExport).delete();pendingSubtitleExport=null;}return;}
        if(request==SUBTITLE_EXPORT){
            String snapshot=pendingSubtitleExport;pendingSubtitleExport=null;Uri target=data.getData();
            if(target==null||snapshot==null){if(snapshot!=null)new java.io.File(snapshot).delete();tell("Open subtitle export again to retry.");return;}
            io.execute(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(target,"wt")){
                if(out==null)throw new java.io.IOException("Cannot open the selected destination");
                java.nio.file.Files.copy(new java.io.File(snapshot).toPath(),out);main.post(()->tell("Subtitles saved"));
            }catch(Exception e){main.post(()->tell("Subtitle export failed: "+e.getMessage()));}finally{new java.io.File(snapshot).delete();}});return;
        }

        if(request==CrashLogs.EXPORT){io.execute(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(CrashLogs.report(this).getBytes(java.nio.charset.StandardCharsets.UTF_8));main.post(()->tell("Diagnostic report exported"));}catch(Exception e){main.post(()->tell("Report export failed: "+e.getClass().getSimpleName()));}});return;}
        if(request==BACKUP||request==RESTORE){if(data.getData()!=null)bundle(request,data.getData());return;}
        if(request==EXPORT){if(data.getData()!=null){
            try{getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(SecurityException ignored){/* Some providers grant access for the current task only. */}
            startExport(data.getData());}return;}
        if(request==REPLACE){if(data.getData()!=null)replaceMedia(data.getData());return;}
        if(request!=IMPORT&&request!=MUSIC&&request!=OVERLAY&&request!=AUDIO_LAYER)return;
        java.util.List<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());
        importUris(uris,request);
    }
    /** Confirmed Import Media selections commit to the pool once, including after recreation. */
    void importUris(java.util.List<Uri> uris,int request,java.util.function.Consumer<MediaImportResult> completion){
        if(completion==null){importUris(uris,request);return;}
        if(request!=IMPORT){completion.accept(new MediaImportResult(Collections.emptyList(),Collections.singletonList("This selection must be added to Project Media.")));return;}
        MediaPoolImport.begin(this,uris,completion);
    }
    /** Copies media into the app. Video, pictures and audio layers go to Project Media, ready to drag onto
     * the timeline; music and overlay pictures are placed directly. One undo step. */
    void importUris(java.util.List<Uri> uris,int request){
        if(uris.isEmpty()||!editable())return;ActionTrace.Span batchTrace=ActionTrace.begin("media_import_batch");CrashLogs.operation("Imported");importing=true;tell("Importing media copies…");long at=addDrawer.insertTime();
        io.execute(()->{batchTrace.started();
            java.util.List<EditProject.Clip> imported=new ArrayList<>();java.util.List<String> errors=new ArrayList<>();
            String parentTrace=ActionTrace.enter(batchTrace);try{for(Uri uri:uris)try{imported.add(new MediaImporter(this).importClip(uri,(request==MUSIC||request==AUDIO_LAYER),request==OVERLAY?1024:2048));}catch(Exception e){CrashLogs.record("Media import failed",e);errors.add(e.getMessage());}}finally{ActionTrace.leave(parentTrace);}
            main.post(()->{importing=false;if(isDestroyed()){batchTrace.end("cancelled");return;}remember();long cursor=at;
                int binned=0;
                for(EditProject.Clip c:imported){
                    if(request==IMPORT||request==AUDIO_LAYER){if(project.libraryIndex(c.uri)>=0)continue;if(project.library.size()>=EditProject.LIBRARY_LIMIT){errors.add("Project Media holds up to "+EditProject.LIBRARY_LIMIT+" items.");continue;}project.library.add(EditProject.asset(c));binned++;}
                    else if(request==MUSIC){EditProject.Music m=new EditProject.Music();m.uri=c.uri;m.name=c.name;m.sourceDurationMs=c.sourceDurationMs;m.outMs=c.outMs;m.startMs=at;project.music=m;}
                    else if(request==OVERLAY){EditProject.Overlay o=new EditProject.Overlay();o.imageUri=c.uri;o.startMs=cursor;o.endMs=Math.max(o.startMs+100,Math.min(Math.max(project.durationMs(),o.startMs+3000),o.startMs+3000));project.overlays.add(o);selected=-1;selectedOverlay=project.overlays.size()-1;}
                }
                if(request!=IMPORT&&request!=AUDIO_LAYER&&(selected>=0||selectedOverlay>=0))tab=1;
                if(binned>0){mediaKind=MediaFilter.Kind.ALL;favoritesOnly=false;mediaQuery="";}
                changed(!errors.isEmpty()?"Import issue: "+String.join("; ",errors):request==IMPORT||request==AUDIO_LAYER?"Added "+binned+" item(s) to Project Media • drag onto the timeline":"Imported "+imported.size()+" item(s)");
                batchTrace.end(errors.isEmpty()?"success":"partial_or_failure");if(!errors.isEmpty())new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Import result").setMessage(message).setPositiveButton("OK",null).show();
            });
        });
    }
    /** Places a copy of a Project Media item on a track at a time (from a drop or Add at playhead).
     * An occupied layer falls back to another free layer of the same kind. */
    void quickInsert(EditProject.Clip asset,long capturedPlayhead){
        long start=QuickInsertion.start(capturedPlayhead,asset.durationMs());int first=asset.audioOnly?EditProject.AUDIO_FIRST:1,last=asset.audioOnly?EditProject.AUDIO_LAST:EditProject.LAST_LAYER;
        for(int t=first;t<=last;t++)if(!project.tracks[t].locked&&LayerOps.free(project,t,start,start+asset.durationMs(),-1)){dropMedia(asset,t,start);return;}tell("No free layer at this time. Move a clip or choose another time.");
    }
    void dropMedia(EditProject.Clip asset,int track,long start){
        if(!editable())return;if(project.clips.size()>=100){tell("The 100-clip project limit was reached.");return;}
        edit("Added "+asset.name+" to the timeline",()->{
            selected=TimelineEdits.insertMedia(project,asset,track,start);
            selectedOverlay=-1;multiClips.clear();multiOverlays.clear();tab=1;
        });
        if(project.clips.size()>0&&clip()!=null&&clip().track>=EditProject.AUDIO_FIRST)loadWaveform(clip(),true);
    }
    void exportMenu() {
        CrashLogs.operation("Dialog");
        if(exporting()){ExportWorkspace.progress(this);return;}
        if(loading||importing)return;
        exportRange=false;pendingRangeStart=pendingRangeEnd=-1;
        exportProjectTab=false;exportAdvanced=false;
        exportDraftName=iceDraftName=null;
        ExportWorkspace.show(this);
    }

    /** Requested export size and rate; the device check at export start may step this down. */
    String exportSummary(){
        android.content.SharedPreferences prefs=getSharedPreferences(ExportService.PREFS,MODE_PRIVATE);
        int edge=prefs.getInt(com.blackice.bc1.core.ExportPlanner.PREF_RESOLUTION,1080);
        com.blackice.bc1.core.ExportPlanner.Plan plan=ExportOptions.plan(project,prefs);
        return plan.width+" × "+plan.height+" • "+plan.describe()+" + AAC • "+(plan.bitrate/1_000_000)+" Mb/s"
                +String.format(java.util.Locale.US,"\nAbout %.2f GB",plan.estimatedBytes(project.durationMs())/1e9);
    }
    void startExport(Uri destination) {
        if(exporting()){tell("An export is already running.");return;}saveNow();releasePreview();main.removeCallbacks(warmPreview);previewProxy.cancel();if(live!=null)live.releaseDecoders();exportLaunching=true;
        EditProject snapshot=ProjectStore.snapshot(project);
        long rangeStart=pendingRangeStart, rangeEnd=pendingRangeEnd;
        pendingRangeStart=pendingRangeEnd=-1;
        io.execute(()->{try{
            File file=new File(getCacheDir(),"export-project-"+System.currentTimeMillis()+".json");try(FileOutputStream out=new FileOutputStream(file)){out.write(ProjectStore.encode(snapshot).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            main.post(()->{exportLaunching=false;try{getSharedPreferences(ExportService.PREFS,MODE_PRIVATE).edit().putBoolean("running",true).putBoolean("success",false).putInt("percent",-1).putLong("outputBytes",0).putLong("startedAt",System.currentTimeMillis()).putString("status","Preparing export…").apply();startForegroundService(new Intent(this,ExportService.class).putExtra("project",file.getAbsolutePath()).putExtra("destination",destination.toString()).putExtra(ExportService.IN_MS,rangeStart).putExtra(ExportService.OUT_MS,rangeEnd));message="Export started";ExportWorkspace.progress(this);}catch(Exception e){file.delete();getSharedPreferences(ExportService.PREFS,MODE_PRIVATE).edit().putBoolean("running",false).putString("status","Could not start export").apply();tell("Cannot start export: "+e.getMessage());}});
        }catch(Exception e){main.post(()->{exportLaunching=false;tell("Cannot prepare export: "+e.getMessage());});}});
    }
    void saveAndProjects(){
        if(loading||importing||projectSession==null)return;cancelLiveAdjust();pausePlayback();leavingAfterSave=true;projectSession.model=project;projectSession.save(()->{if(isDestroyed())return;leavingAfterSave=false;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("last-project",project.id).apply();workClock.checkpoint();projectSession.finish();returnHome();});
    }
    /** System gesture Back follows the same state hierarchy as the toolbar and keyboard. */
    boolean keyboardVisible(){
        View decor=getWindow().getDecorView();
        WindowInsets insets=decor.getRootWindowInsets();
        if(Build.VERSION.SDK_INT>=30&&insets!=null)return insets.isVisible(WindowInsets.Type.ime());
        android.graphics.Rect visible=new android.graphics.Rect();
        decor.getWindowVisibleDisplayFrame(visible);
        return getCurrentFocus() instanceof EditText&&decor.getHeight()-visible.height()>dp(110);
    }
    boolean hideEditorKeyboard(){
        if(!keyboardVisible())return false;
        android.view.inputmethod.InputMethodManager ime=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(ime==null)return false;
        ime.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(),0);
        return true;
    }
    @SuppressWarnings("deprecation") @Override public void onBackPressed(){
        if(hideEditorKeyboard())return;
        if(effectCatalog.showing){effectCatalog.back();return;}
        if(mediaImportWindow.showing()){mediaImportWindow.close();return;}
        if(fullscreenPreview){fullscreenPreview=false;buildWorkspace();return;}
        if(mobile!=null){mobile.back();return;}
        if(panels.showing()){panels.back();return;}
        if(clip()!=null||overlay()!=null||multiCount()>0){deselect();return;}
        if(tab!=1){tab=1;renderInspector();return;}
        saveAndProjects();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode();View focus=getCurrentFocus();
        if(focus instanceof WorkspaceDivider&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)){
            focus.dispatchKeyEvent(event);return true;
        }
        return mappedInput.key(this,event)||super.dispatchKeyEvent(event);
    }
    private final com.blackice.bc1.menu.RightSwipe edgeBack=new com.blackice.bc1.menu.RightSwipe();
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            edgeBack.cancel();
            if(portraitPhone()&&event.getX()<dp(20)&&event.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER)
                edgeBack.start(event.getX(),event.getY(),ViewConfiguration.get(this).getScaledTouchSlop());
        }else if(action==MotionEvent.ACTION_MOVE&&event.getPointerCount()==1){
            boolean captured=edgeBack.claimed();
            if(edgeBack.move(event.getX(),event.getY())){
                if(!captured){
                    MotionEvent cancel=MotionEvent.obtain(event);
                    try{cancel.setAction(MotionEvent.ACTION_CANCEL);phoneDrawerDismiss.reset();mappedInput.reset();super.dispatchTouchEvent(cancel);}
                    finally{cancel.recycle();}
                }
                return true;
            }
        }else if(action==MotionEvent.ACTION_UP){
            boolean captured=edgeBack.claimed();
            if(edgeBack.finish(event.getX(),event.getY(),dp(64)))onBackPressed();
            if(captured)return true;
        }else if(action==MotionEvent.ACTION_CANCEL||event.getPointerCount()>1)edgeBack.cancel();
        return phoneDrawerDismiss.handle(event)||mappedInput.touch(this,event)||super.dispatchTouchEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){return phoneDrawerDismiss.handle(event)||mappedInput.motion(this,event)||super.dispatchGenericMotionEvent(event);}
    @Override public boolean onKeyDown(int key,KeyEvent event){
        if(key==KeyEvent.KEYCODE_BACK){if(event.getRepeatCount()==0)onBackPressed();return true;}
        // Inspector rebuilds can replace the focused View during key dispatch. Route the focused
        // trackpad's arrows before global frame-stepping shortcuts, including the fallback path.
        if(getCurrentFocus() instanceof com.blackice.bc1.menu.PositionTrackpadView&&
                (key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN))
            return ((com.blackice.bc1.menu.PositionTrackpadView)getCurrentFocus()).onKeyDown(key,event);
        if(getCurrentFocus() instanceof EditText)return super.onKeyDown(key,event);
        if(Shortcuts.dispatch(this,event))return true;
        return super.onKeyDown(key,event);
    }
    /** Duplicate at the same timeline position. Duplicate After is a separate explicit action. */
    void duplicateSelected(){if(multiCount()>1){multiAction("Duplicate");return;}duplicate(true);}
    void duplicate(boolean above){EditProject.Clip c=clip();EditProject.Overlay o=overlay();if(c==null&&o==null||!layerEditable())return;
        if(c!=null)edit(above?"Duplicated above":"Clip duplicated",()->{selected=above?LayerOps.duplicateInPlace(project,selected):LayerOps.duplicateSafe(project,selected);});
        else edit(above?"Duplicated above":"Layer duplicated",()->selectedOverlay=LayerOps.duplicateOverlay(project,selectedOverlay,!above));}
    void placementDialog(){EditProject.Clip c=clip();if(c==null||!editable())return;LinearLayout f=form();EditText track=field(f,"0: main sequence · 1–"+EditProject.LAST_LAYER+": video layers · "+EditProject.AUDIO_FIRST+"–"+EditProject.AUDIO_LAST+": audio",String.valueOf(c.track)),start=field(f,"Timeline start (seconds)",seconds(project.placements().get(selected).startMs));dialog("Layer placement",f,()->{int t=Integer.parseInt(track.getText().toString());long ms=parseMs(start.getText().toString());edit("Layer placement updated",()->selected=TimelineEdits.place(project,selected,t,ms));},null);}
    void fadeDialog(){EditProject.Clip c=clip();LinearLayout f=form();EditText in=field(f,"Fade in (seconds)",seconds(c.fadeInMs)),out=field(f,"Fade out (seconds)",seconds(c.fadeOutMs));dialog("Audio fades",f,()->{long a=parseMs(in.getText().toString()),b=parseMs(out.getText().toString());if(a<0||b<0||a>c.durationMs()||b>c.durationMs())throw new IllegalArgumentException("Fades must fit inside the clip");remember();c.fadeInMs=a;c.fadeOutMs=b;changed("Audio fades updated");},null);}
    void extractAudio(boolean muteOriginal){EditProject.Clip source=clip();if(source==null||source.image||!layerEditable())return;
        {long start=project.placements().get(selected).startMs;importing=true;io.execute(()->{try{if(!AudioWaveform.hasAudio(this,source.uri))throw new IllegalArgumentException("This source has no audio track");main.post(()->{importing=false;if(isDestroyed())return;try{if(project.clips.size()>=100)throw new IllegalArgumentException("The 100-clip limit was reached");EditProject.Clip audio=source.copy();audio.name=source.name+" • audio";audio.track=project.freeAudioTrack(start,audio.durationMs());audio.startMs=start;audio.transition=-1;remember();project.clips.add(audio);if(muteOriginal&&source.unmutedVolume<0)ClipAudio.toggleMute(source);audio.fadeInMs=0;audio.fadeOutMs=0;selected=project.clips.size()-1;panels.reset();changed("Audio extracted independently");loadWaveform(audio);}catch(Exception e){tell(e.getMessage());}});}catch(Exception e){main.post(()->{importing=false;tell(e.getMessage());});}});}
    }
    final java.util.Set<String> waveformsLoading=new java.util.HashSet<>();
    void loadWaveform(EditProject.Clip c){loadWaveform(c,false);}
    /** Audio layers show real PCM waveforms; decoding runs once per source on the worker thread. */
    void loadWaveform(EditProject.Clip c,boolean quiet){if(waveforms.containsKey(c.uri)||!waveformsLoading.add(c.uri))return;if(!quiet)tell("Decoding audio waveform…");String uri=c.uri;long duration=c.sourceDurationMs;io.execute(()->{try{float[] peaks=AudioWaveform.read(this,uri,duration);main.post(()->{waveformsLoading.remove(uri);waveforms.put(uri,peaks);if(timeline!=null)timeline.invalidate();if(!quiet)tell("Waveform ready");});}catch(Exception e){main.post(()->{waveformsLoading.remove(uri);if(!quiet)tell("Waveform: "+e.getMessage());});}});}
    void bundle(int request,Uri uri){ IceExchange.transfer(this, request, uri, null); }
    void chromaDialog(){panels.runTool("Chroma Key");}
    void transformDialog(){EditProject.Clip c=clip();if(c==null||!editable())return;new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Transform & motion").setItems(new String[]{"Static transform","Keyframes"},(d,i)->{
        if(c!=clip())return;
        if(i==1){motionDialog(c.motion,panels.motionTime(),c.sourceDurationMs,panels.currentPose(),true);return;}
        LinearLayout f=form();EditText x=field(f,"X: −2 to 2",String.valueOf(c.x)),y=field(f,"Y: −2 to 2",String.valueOf(c.y)),scale=field(f,"Scale factor: 0.05 to 100",String.valueOf(c.scale)),rotation=field(f,"Rotation (degrees)",String.valueOf(c.rotation));dialog("Transform",f,()->{float a=parseFloat(x),b=parseFloat(y),z=parseFloat(scale),r=parseFloat(rotation);if(!Motion.allowed(0,a)||!Motion.allowed(1,b)||!Motion.allowed(2,z)||!Motion.allowed(3,r))throw new IllegalArgumentException("Transform out of range");remember();c.x=a;c.y=b;c.scale=z;c.rotation=r;changed("Transform updated");},null);
    }).show();}
    void motionDialog(Motion motion,long current,long limit,float[] defaults,boolean effects){String[] properties=effects?java.util.Arrays.copyOf(Motion.PROPERTIES,Math.min(defaults.length,Motion.COUNT)):java.util.Arrays.copyOf(Motion.PROPERTIES,5);new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Animate property").setItems(properties,(d,property)->{
        java.util.List<Motion.Key> keys=motion.curves.get(property);String[] choices=new String[keys.size()+1];choices[0]="+ Key at playhead";for(int n=0;n<keys.size();n++)choices[n+1]=Keyframes.seconds(keys.get(n).timeMs)+" s → "+keys.get(n).value;
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle(properties[property]+" • source-time keys").setItems(choices,(dialog,index)->keyDialog(motion,property,index==0?new Motion.Key(current,motion.value(property,current,defaults[property])):keys.get(index-1).copy(),limit,index==0?null:keys.get(index-1))).show();
    }).show();}
    void keyDialog(Motion motion,int property,Motion.Key key,long limit,Motion.Key existing){LinearLayout f=form();EditText time=field(f,"Source time (seconds)",Keyframes.seconds(key.timeMs)),value=field(f,Motion.PROPERTIES[property]+" value",String.valueOf(key.value));
        LinearLayout curves=column();EditText x1=field(curves,"Curve X1 (0–1)",String.valueOf(key.x1)),y1=field(curves,"Curve Y1 (0–1)",String.valueOf(key.y1)),x2=field(curves,"Curve X2 (0–1)",String.valueOf(key.x2)),y2=field(curves,"Curve Y2 (0–1)",String.valueOf(key.y2));
        Motion.Key[] before={key.copy()};Runnable sync=()->{x1.setText(String.valueOf(key.x1));y1.setText(String.valueOf(key.y1));x2.setText(String.valueOf(key.x2));y2.setText(String.valueOf(key.y2));};
        com.blackice.bc1.menu.CurveEditorView graph=new com.blackice.bc1.menu.CurveEditorView(this,new com.blackice.bc1.menu.CurveEditorView.Model(){public com.blackice.bc1.menu.CubicBezier curve(){return CurveEdits.seed(key);}public boolean editable(){return true;}public String intervalLabel(){return Motion.PROPERTIES[property];}public double progressAt(double u){return CurveEdits.progress(key,u);}},new com.blackice.bc1.menu.CurveEditorView.Edits(){public void begin(){before[0]=key.copy();}public void preview(com.blackice.bc1.menu.CubicBezier curve){CurveEdits.write(key,curve);sync.run();}public void commit(){}public void cancel(){Motion.Key old=before[0];key.easingToNext=old.easingToNext;key.x1=old.x1;key.y1=old.y1;key.x2=old.x2;key.y2=old.y2;sync.run();}});curves.addView(graph);
        boolean keyed=!motion.curves.get(property).isEmpty();
        if(keyed){com.blackice.bc1.menu.CollapsibleSection section=new com.blackice.bc1.menu.CollapsibleSection(this,"key-dialog:"+property,easingControls.expanded,"Easing Curve Editor",curves,()->{});section.context(Motion.PROPERTIES[property]);f.addView(section);}
        dialog(keyed?"Keyframe / curve":"Add keyframe",f,()->{
            if(motion!=selectedMotion())throw new IllegalArgumentException("Select the original layer again.");
            long t=parseMs(time.getText().toString());
            if(t>limit)throw new IllegalArgumentException("Key must fit inside the source");
            Keyframes.checkDestination(motion,property,existing,t);
            Motion.Key candidate=new Motion.Key(t,parseFloat(value));
            if(existing!=null)candidate.id=existing.id;
            candidate.easingToNext=-1;
            candidate.x1=parseFloat(x1);candidate.y1=parseFloat(y1);candidate.x2=parseFloat(x2);candidate.y2=parseFloat(y2);
            if(existing!=null&&candidate.x1==existing.x1&&candidate.y1==existing.y1&&candidate.x2==existing.x2&&candidate.y2==existing.y2)
                candidate.easingToNext=existing.easingToNext;
            Motion check=motion.copy();
            if(existing!=null)check.curves.get(property).removeIf(k->k.timeMs==existing.timeMs);
            check.put(property,candidate);check.validate();
            remember();
            if(existing!=null)motion.curves.get(property).remove(existing);
            motion.put(property,candidate);changed("Keyframe saved");
        },existing==null?null:()->{
            if(motion!=selectedMotion()||!motion.curves.get(property).contains(existing))return;
            remember();motion.curves.get(property).remove(existing);changed("Keyframe removed");
        });
    }


    void toggleLock(){uiLocked=!uiLocked;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("ui-locked",uiLocked).apply();renderInspector();tell(uiLocked?"UI locked • playback and seeking remain available":"UI unlocked");}
    void renderMediaBrowser(){
        if(portraitPhone()){mobile.portrait.refreshLibrary();return;}
        if(mediaBrowser==null)return;
        if(effectCatalog.showing&&wideLayout){effectCatalog.render(mediaBrowser);return;}
        mediaBrowser.removeAllViews();mediaFilterButtons.clear();
        boolean shapeShelf=mobile!=null&&tab==0&&addDrawer.category==3;
        LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);LinearLayout titles=column();titles.addView(label(shapeShelf?"Shapes":"Project Media",15,TEXT,true));titles.addView(label(shapeShelf?"Hold and drag onto a visual timeline row.":"Import, then drag media onto the timeline.",10,MUTED,false));title.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        title.addView(headerIcon("Sort","Sort media",v->new com.blackice.bc1.TraceDialogBuilder(this).setTitle("Sort media").setSingleChoiceItems(new String[]{"Import order","Name","Duration"},mediaSort,(d,n)->{mediaSort=n;d.dismiss();renderMediaGrid();}).show()));
        mediaBrowser.addView(title);

        if(!shapeShelf){
        TextView importButton=button("Import Media",v->openMediaBrowser());importButton.setContentDescription("+ Import media");importButton.setCompoundDrawables(icon("Add",TEXT),null,null,null);importButton.setCompoundDrawablePadding(dp(8));importButton.setTextSize(13);
        importButton.setMinHeight(dp(48));importButton.setMaxLines(3);LinearLayout.LayoutParams importLp=new LinearLayout.LayoutParams(-1,-2);importLp.topMargin=dp(10);importLp.bottomMargin=dp(8);mediaBrowser.addView(importButton,importLp);
        MediaFilterGrid filters=new MediaFilterGrid(this);
        String[] names={"All","Video","Audio","Image","Shapes"};
        for(MediaFilter.Kind kind:MediaFilter.Kind.values()){
            TextView filter=button(names[kind.ordinal()],v->{mediaKind=kind;renderMediaGrid();});
            filter.setTextSize(11);filter.setSingleLine(true);filter.setHorizontallyScrolling(false);filter.setEllipsize(null);filter.setPadding(dp(4),0,dp(4),0);filter.setCompoundDrawables(icon(new String[]{"Grid","Video","Audio","Image","Shapes"}[kind.ordinal()],TEXT),null,null,null);filter.setCompoundDrawablePadding(dp(4));
            filter.setContentDescription("Filter media: "+names[kind.ordinal()]);
            mediaFilterButtons.add(filter);filters.addView(filter);
        }
        TextView textTool=button("Text",v->openTextSettings());
        textTool.setTextSize(11);textTool.setSingleLine(true);textTool.setPadding(dp(4),0,dp(4),0);
        textTool.setCompoundDrawables(icon("Text",TEXT),null,null,null);textTool.setCompoundDrawablePadding(dp(4));
        textTool.setTag("text-settings");textTool.setContentDescription("Text settings");filters.addView(textTool);
        mediaBrowser.addView(filters);
        }
        LinearLayout searchRow=row();searchRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextSize(12);
        search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setHint("Search media…");
        search.setContentDescription("Search project media");search.setText(mediaQuery);
        search.setPadding(dp(10),0,dp(8),0);search.setBackground(buttonBackground(false));search.setCompoundDrawables(icon("Search",MUTED),null,null,null);search.setCompoundDrawablePadding(dp(8));
        LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(0,dp(42),1);searchRow.addView(search,searchLp);
        TextView layout=headerIcon(mediaList?"Grid":"List",mediaList?"Grid / List: show grid":"Grid / List: show list",v->{mediaList=!mediaList;mediaColumns=mediaList?1:mediaGridColumns;renderMediaBrowser();});LinearLayout.LayoutParams layoutLp=new LinearLayout.LayoutParams(dp(44),dp(42));layoutLp.leftMargin=dp(6);searchRow.addView(layout,layoutLp);
        // Keep shared spacing outside the centered row so both controls fit its measured height.
        LinearLayout.LayoutParams searchRowLp=new LinearLayout.LayoutParams(-1,-2);searchRowLp.topMargin=dp(8);mediaBrowser.addView(searchRow,searchRowLp);
        mediaCount=note("");mediaCount.setTextSize(10);mediaBrowser.addView(mediaCount);
        mediaGrid=column();mediaGrid.setContentDescription("Project media grid");mediaBrowser.addView(mediaGrid);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){mediaQuery=s.toString();mediaGrid.removeCallbacks(mediaRefresh);mediaGrid.postOnAnimation(mediaRefresh);}
            public void afterTextChanged(android.text.Editable value){}
        });
        renderMediaGrid();
    }
    final Runnable mediaRefresh=()->renderMediaGrid();
    int mediaGridColumns=3;
    void renderMediaGrid(){
        if(portraitPhone()){mobile.portrait.refreshLibrary();return;}
        if(effectCatalog.showing&&wideLayout)return;
        if(mediaGrid==null)return;
        mediaGrid.removeAllViews();
        if(loading){mediaGrid.addView(note("Loading project media…"));return;}
        for(int i=0;i<mediaFilterButtons.size();i++){
            TextView filter=mediaFilterButtons.get(i);boolean chosen=i==mediaKind.ordinal();
            BlackIceTheme.styleControl(filter,chosen);
        }

        ArrayList<EditProject.Clip> matches=new ArrayList<>();
        for(EditProject.Clip asset:project.library)if((!favoritesOnly||favoriteMedia.contains(asset.uri))&&MediaFilter.matches(asset,mediaKind,mediaQuery))matches.add(asset);
        if(mediaSort==1)matches.sort((a,b)->a.name.compareToIgnoreCase(b.name));else if(mediaSort==2)matches.sort((a,b)->Long.compare(a.durationMs(),b.durationMs()));
        ArrayList<Integer> shapeIds=new ArrayList<>();
        if(mediaKind==MediaFilter.Kind.SHAPES){
            for(int shape:ShapeCatalog.ids())if(EditProject.SHAPES[shape].toLowerCase(Locale.ROOT).contains(mediaQuery.trim().toLowerCase(Locale.ROOT)))shapeIds.add(shape);
            if(mediaSort==1)shapeIds.sort((x,y)->EditProject.SHAPES[x].compareToIgnoreCase(EditProject.SHAPES[y]));
        }
        mediaCount.setText((matches.size()+shapeIds.size())+" / "+(mediaKind==MediaFilter.Kind.SHAPES?ShapeCatalog.ids().length:project.library.size())+" items");
        if(matches.isEmpty()&&shapeIds.isEmpty()){mediaGrid.addView(note(project.library.isEmpty()&&mediaKind==MediaFilter.Kind.ALL&&mediaQuery.isBlank()&&!favoritesOnly?"No imported media yet. Use Import Media to browse files.":"No matching media"));return;}
        mediaRows(mediaGrid,matches,mediaColumns,mediaList);
        for(int start=0;start<shapeIds.size();start+=mediaColumns){
            LinearLayout row=row();row.setBaselineAligned(false);
            for(int col=0;col<mediaColumns;col++){
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(mediaList?64:mediaColumns>=3?104:124),1);if(col>0)cell.leftMargin=dp(8);
                row.addView(start+col<shapeIds.size()?shapeCard(shapeIds.get(start+col)):new View(this),cell);
            }
            LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,-2);line.bottomMargin=dp(10);mediaGrid.addView(row,line);
        }
    }
    int lastShape=-1;long lastShapeTap;String selectedMediaUri,lastMediaTapUri;long lastMediaTap;
    View shapeCard(int shape){return shapeCard(shape,mediaList);}
    View shapeCard(int shape,boolean list){
        LinearLayout card=list?row():column();card.setBackground(buttonBackground(false));card.setPadding(dp(8),dp(6),dp(8),dp(6));card.setFocusable(true);card.setClickable(true);
        View preview=new View(this){final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);@Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float r=Math.max(1,Math.min(getWidth(),getHeight())*.42f);paint.setColor(CYAN);canvas.save();canvas.translate(getWidth()/2f,getHeight()/2f);canvas.drawPath(ShapePaths.create(shape,r,Math.max(1,r*.035f)),paint);canvas.restore();}};
        FrameLayout shapeFrame=new FrameLayout(this);shapeFrame.addView(preview,new FrameLayout.LayoutParams(-1,-1));card.addView(shapeFrame,list?new LinearLayout.LayoutParams(dp(88),-1):new LinearLayout.LayoutParams(-1,0,1));
        TextView name=label(EditProject.SHAPES[shape],11,TEXT,false);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER_VERTICAL);card.addView(name,list?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,portraitPhone()?Math.max(dp(32),name.getLineHeight()*2):dp(32)));
        card.setContentDescription("Insert shape: "+EditProject.SHAPES[shape]);card.setTooltipText("Drag onto the timeline; tap to insert centered at the playhead");
        card.setOnClickListener(v->{long now=android.os.SystemClock.uptimeMillis();if(lastShape==shape&&now-lastShapeTap<ViewConfiguration.getDoubleTapTimeout())return;lastShape=shape;lastShapeTap=now;addShapeAt(shape,QuickInsertion.start(project.playheadMs,3000),project.overlays.size());});
        ShapeDragSession gesture=new ShapeDragSession();
        java.util.function.BooleanSupplier drag=()->gesture.start(()->{
            if(!editable()||!card.isAttachedToWindow())return false;
            View shadow=preview.getWidth()>0&&preview.getHeight()>0?preview:card;
            boolean accepted=card.startDragAndDrop(ClipData.newPlainText("shape",EditProject.SHAPES[shape]),new View.DragShadowBuilder(shadow),new ShapeCatalog.Drag(shape,project.id),0);
            android.util.Log.i("ShapeDrag","native start shape="+shape+" accepted="+accepted);
            if(accepted)tell("Drop "+EditProject.SHAPES[shape]+" on a visual timeline row");
            return accepted;
        });
        card.setOnLongClickListener(v->drag.getAsBoolean());
        card.setOnTouchListener(new View.OnTouchListener(){
            float x,y;
            public boolean onTouch(View v,MotionEvent e){
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){x=e.getX();y=e.getY();gesture.down();return false;}
                if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                    boolean consumed=gesture.started();gesture.end();
                    if(v.getParent()!=null)v.getParent().requestDisallowInterceptTouchEvent(false);
                    return consumed;
                }
                if(action==MotionEvent.ACTION_MOVE&&wideLayout&&gesture.active()){
                    if(gesture.started())return true;
                    float dx=e.getX()-x,dy=e.getY()-y;
                    boolean mouse=e.getToolType(0)==MotionEvent.TOOL_TYPE_MOUSE;
                    if(Math.hypot(dx,dy)>ViewConfiguration.get(EditorActivity.this).getScaledTouchSlop()&&(mouse||Math.abs(dx)>Math.abs(dy))){
                        v.cancelLongPress();
                        if(v.getParent()!=null)v.getParent().requestDisallowInterceptTouchEvent(true);
                        boolean accepted=drag.getAsBoolean();
                        if(!accepted&&v.getParent()!=null)v.getParent().requestDisallowInterceptTouchEvent(false);
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }
    void addShapeAt(int shape,long at,int index){
        if(!editable())return;if(project.regularOverlayCount()>=20){tell("Up to 20 text, shape and image layers.");return;}
        edit(EditProject.SHAPES[shape]+" added",()->{EditProject.Overlay o=ShapeCatalog.create(shape,at);if(shape==ShapeCatalog.CINEMA&&project.durationMs()-at>=EditProject.MIN_CLIP_MS)o.endMs=project.durationMs();int slot=Math.max(0,Math.min(index,project.overlays.size()));project.overlays.add(slot,o);selected=-1;selectedOverlay=slot;tab=1;panels.reset();});
    }
    /** Media cards in rows; shared by the desktop browser and the Add panel. */
    void mediaRows(LinearLayout into,java.util.List<EditProject.Clip> items,int columns,boolean list){
        for(int start=0;start<items.size();start+=columns){
            LinearLayout row=row();row.setBaselineAligned(false);
            for(int column=0;column<columns;column++){
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(list?64:columns>=3?104:124),1);
                if(column>0)cell.leftMargin=dp(8);
                if(start+column<items.size())row.addView(mediaCard(items.get(start+column),columns,list),cell);
                else row.addView(new View(this),cell);
            }
            LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,-2);line.bottomMargin=dp(10);into.addView(row,line);
        }
    }
    boolean onTimeline(EditProject.Clip asset){for(EditProject.Clip c:project.clips)if(c.uri.equals(asset.uri))return true;return false;}
    /** A Project Media card: thumbnail with duration badge and name. Long-press and drag it onto a timeline
     * row; single tap selects the bin item and double activation inserts one independent clip. */
    View mediaCard(EditProject.Clip asset,int columns,boolean list){
        LinearLayout card=list?row():column();card.setPadding(0,0,0,0);
        card.setTag(asset);boolean chosen=asset.uri.equals(selectedMediaUri);
        card.setSelected(chosen);
        FrameLayout frame=new FrameLayout(this);GradientDrawable frameBg=new GradientDrawable();frameBg.setColor(0xFF0B1826);frameBg.setCornerRadius(dp(6));frameBg.setStroke(dp(chosen?2:1),chosen?CYAN:BlackIceTheme.BORDER);frame.setBackground(frameBg);frame.setClipToOutline(true);
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setTag(asset);
        boolean audio=asset.audioOnly;
        if(audio){image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);image.setImageDrawable(new Waveform(asset.uri));}
        else{image.setImageDrawable(new V1Icon("Media",MUTED));Bitmap thumb=thumbnails.get(asset,mediaThumbnailsReady);if(thumb!=null)image.setImageBitmap(thumb);}
        frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView badge=label(asset.image?"IMG":clockShort(asset.durationMs()),9,TEXT,true);badge.setPadding(dp(5),dp(1),dp(5),dp(1));GradientDrawable badgeBg=new GradientDrawable();badgeBg.setColor(0xCC050B14);badgeBg.setCornerRadius(dp(3));badge.setBackground(badgeBg);
        FrameLayout.LayoutParams badgeLp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);badgeLp.setMargins(dp(4),dp(4),dp(4),dp(4));frame.addView(badge,badgeLp);
        if(onTimeline(asset)){View dot=new View(this);GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(CYAN);dot.setBackground(d);FrameLayout.LayoutParams dotLp=new FrameLayout.LayoutParams(dp(7),dp(7),Gravity.TOP|Gravity.START);dotLp.setMargins(dp(6),dp(6),0,0);frame.addView(dot,dotLp);}
        if(favoriteMedia.contains(asset.uri)){TextView star=label("★",11,0xFFFFC145,true);FrameLayout.LayoutParams starLp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);starLp.setMargins(0,dp(2),dp(5),0);frame.addView(star,starLp);}
        card.addView(frame,list?new LinearLayout.LayoutParams(dp(88),-1):new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout details=list?column():card;if(list){details.setPadding(dp(10),0,0,0);details.setGravity(Gravity.CENTER_VERTICAL);card.addView(details,new LinearLayout.LayoutParams(0,-1,1));}
        TextView name=label(asset.name,11,chosen?CYAN:TEXT,false);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);name.setPadding(list?0:dp(2),dp(4),0,0);details.addView(name);
        if(list){TextView detail=label((audio?"Audio":asset.image?"Image":"Video")+" · "+clock(asset.durationMs()),10,MUTED,false);detail.setSingleLine(true);details.addView(detail);}
        card.setFocusable(true);card.setContentDescription("Media "+asset.name);card.setTooltipText(asset.name+" • long-press and drag onto the timeline");
        card.setOnLongClickListener(v->{if(uiLocked){tell("UI locked • unlock editing in Settings");return true;}
            v.startDragAndDrop(ClipData.newPlainText("media",asset.name),new View.DragShadowBuilder(frame),asset,0);tell("Drop "+asset.name+" on a timeline row");return true;});
        if(wideLayout){card.setTooltipText(asset.name+" • drag onto the timeline");
            card.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean started;
                public boolean onTouch(View v,MotionEvent e){
                    if(e.getActionMasked()==MotionEvent.ACTION_DOWN){x=e.getX();y=e.getY();started=false;return false;}
                    if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&!started){float dx=e.getX()-x,dy=e.getY()-y;int slop=ViewConfiguration.get(EditorActivity.this).getScaledTouchSlop();boolean mouse=e.getToolType(0)==MotionEvent.TOOL_TYPE_MOUSE;
                        if(Math.hypot(dx,dy)>slop&&(mouse||Math.abs(dx)>Math.abs(dy))){if(!editable())return true;v.getParent().requestDisallowInterceptTouchEvent(true);started=v.startDragAndDrop(ClipData.newPlainText("media",asset.name),new View.DragShadowBuilder(frame),asset,0);return started;}}
                    if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL){v.getParent().requestDisallowInterceptTouchEvent(false);return started;}return started;
                }});
        }
        TextView more=compactButton("⋮","Media actions: "+asset.name,v->{lastMediaTap=0;mediaActionsMenu(asset);});FrameLayout.LayoutParams moreLp=new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.TOP|Gravity.END);frame.addView(more,moreLp);
        card.setOnClickListener(v->{long now=android.os.SystemClock.uptimeMillis();boolean twice=asset.uri.equals(lastMediaTapUri)&&lastMediaTap>0&&now-lastMediaTap<=ViewConfiguration.getDoubleTapTimeout();selectedMediaUri=asset.uri;lastMediaTapUri=asset.uri;lastMediaTap=twice?0:now;if(twice)quickInsert(asset,project.playheadMs);else refreshBinSelection();});
        return card;
    }
    /** Keep bin selection separate from timeline selection and insertion. */
    void refreshBinSelection(){renderMediaGrid();if(!wideLayout&&!portraitPhone()&&binGrid!=null)renderInspector();}
    void mediaActions(EditProject.Clip asset){selectedMediaUri=asset.uri;refreshBinSelection();}
    void mediaActionsMenu(EditProject.Clip asset){

        java.util.List<String> items=new ArrayList<>();int used=-1;for(int i=0;i<project.clips.size()&&used<0;i++)if(project.clips.get(i).uri.equals(asset.uri))used=i;
        if(used>=0)items.add("Select timeline instance");
        items.add(asset.audioOnly?"Add to an audio layer at playhead":"Add to main sequence at playhead");if(!asset.audioOnly)items.add("Add as new layer at playhead");
        items.add(favoriteMedia.contains(asset.uri)?"Remove favorite":"Add favorite");if(used<0)items.add("Remove from Project Media");
        String[] names=items.toArray(new String[0]);
        new com.blackice.bc1.TraceDialogBuilder(this).setTitle(asset.name).setMessage("Tip: long-press and drag media onto any timeline row.").setItems(names,(d,n)->mediaAction(asset,names[n])).setNegativeButton("Close",null).show();
    }
    void mediaAction(EditProject.Clip asset,String action){
        long at=project.playheadMs;
        if(action.equals("Select timeline instance")){for(int i=0;i<project.clips.size();i++)if(project.clips.get(i).uri.equals(asset.uri)){selectClip(i,false);return;}}
        if(action.startsWith("Add to")){dropMedia(asset,asset.audioOnly?(timeline==null?4:timeline.dropTrackFor(asset,-1,at)):0,at);return;}
        if(action.startsWith("Add as new layer")){int track=-1;for(int t=1;t<=EditProject.LAST_LAYER&&track<0;t++)if(LayerOps.free(project,t,at,at+asset.durationMs(),-1))track=t;if(track<0){tell("No free video layer at "+seconds(at)+" s.");return;}dropMedia(asset,track,at);return;}
        if(action.contains("favorite")){if(!favoriteMedia.remove(asset.uri))favoriteMedia.add(asset.uri);getSharedPreferences(PREFS,MODE_PRIVATE).edit().putStringSet("favorite-media",new java.util.HashSet<>(favoriteMedia)).apply();renderMediaBrowser();if(tab==0)renderInspector();return;}
        if(action.startsWith("Remove"))edit("Removed "+asset.name+" from Project Media",()->{int i=project.libraryIndex(asset.uri);if(i>=0)project.library.remove(i);});
    }
    /** Placeholder waveform for audio cards (real peaks once decoded). */
    final class Waveform extends android.graphics.drawable.Drawable{final String uri;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Waveform(String uri){this.uri=uri;}
        public void draw(Canvas c){Rect b=getBounds();float[] peaks=waveforms.get(uri);p.setColor(CYAN);p.setStrokeWidth(Math.max(1,dp(1.5f)));int bars=Math.max(8,b.width()/dp(3));for(int i=0;i<bars;i++){float v=peaks!=null?peaks[(int)((long)i*peaks.length/bars)]:(float)(.25+.6*Math.abs(Math.sin(i*.7)*Math.cos(i*.23)));float x=b.left+(i+.5f)*b.width()/bars,h=Math.max(dp(2),v*b.height()*.7f);c.drawLine(x,b.centerY()-h/2,x,b.centerY()+h/2,p);}}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}}
    void updateMediaSelection(){
        if(mediaGrid==null)return;
        EditProject.Clip c=clip();
        for(int row=0;row<mediaGrid.getChildCount();row++)if(mediaGrid.getChildAt(row) instanceof ViewGroup){
            ViewGroup cells=(ViewGroup)mediaGrid.getChildAt(row);
            for(int i=0;i<cells.getChildCount();i++){
                View card=cells.getChildAt(i);if(!(card.getTag() instanceof EditProject.Clip))continue;
                boolean chosen=((EditProject.Clip)card.getTag()).uri.equals(selectedMediaUri);
                if(card.isSelected()!=chosen){renderMediaGrid();return;}
            }
        }
    }
    /** The Add panel's copy of Project Media (phone and compact windows). */
    LinearLayout binGrid;
    void refreshMediaThumbnails(){if(!isDestroyed()){if(portraitPhone())mobile.portrait.refreshThumbnails();refreshMediaThumbnails(mediaGrid);refreshMediaThumbnails(binGrid);}}
    void refreshMediaThumbnails(LinearLayout grid){
        if(grid==null)return;
        // Update current images in place; decoding must not recreate cards, focus or scroll state.
        for(int row=0;row<grid.getChildCount();row++)if(grid.getChildAt(row) instanceof ViewGroup){
            ViewGroup cells=(ViewGroup)grid.getChildAt(row);
            for(int i=0;i<cells.getChildCount();i++)if(cells.getChildAt(i) instanceof ViewGroup){
                ViewGroup card=(ViewGroup)cells.getChildAt(i);
                if(card.getChildCount()==0||!(card.getChildAt(0) instanceof FrameLayout))continue;
                FrameLayout frame=(FrameLayout)card.getChildAt(0);if(frame.getChildCount()==0||!(frame.getChildAt(0) instanceof ImageView))continue;
                ImageView image=(ImageView)frame.getChildAt(0);
                if(!(image.getTag() instanceof EditProject.Clip))continue;
                EditProject.Clip asset=(EditProject.Clip)image.getTag();if(asset.audioOnly)continue;
                Bitmap bitmap=thumbnails.peek(asset);if(bitmap!=null&&(!(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)||((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap()!=bitmap))image.setImageBitmap(bitmap);
            }
        }
    }
    static String clockShort(long ms){return String.format(Locale.US,"%02d:%02d",ms/60000,(ms/1000)%60);}
    void tell(String text){message=text==null?"Something went wrong.":text;if(status!=null)status.setText(message);if(portraitPhone())android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show();}
    int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    TextView label(String text,float size,int color,boolean bold){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    TextView note(String text){TextView v=label(text,12,MUTED,false);v.setPadding(0,dp(7),0,dp(10));return v;}
    TextView button(String title,View.OnClickListener listener){TextView b=label(title,12,TEXT,true);UiGuardian.standardAction(b);b.setPadding(dp(8),dp(4),dp(8),dp(4));b.setMinWidth(dp(48));b.setMinHeight(dp(BlackIceTheme.CONTROL));b.setMaxLines(2);b.setFocusable(true);b.setContentDescription(title);BlackIceTheme.styleControl(b,title.startsWith("● "));b.setTooltipText(title);b.setOnClickListener(listener);return b;}
    TextView iconButton(String name,View.OnClickListener action){TextView view=button(name,action);view.setTextSize(10);view.setTypeface(Typeface.DEFAULT);view.setPadding(dp(6),dp(3),dp(6),dp(3));V1Icon icon=new V1Icon(name,BlackIceTheme.ICE);icon.setBounds(0,0,dp(22),dp(22));view.setCompoundDrawables(null,icon,null,null);view.setCompoundDrawablePadding(dp(3));return view;}
    android.graphics.drawable.Drawable navBackground(boolean selected){return BlackIceTheme.controlSurface(getResources().getDisplayMetrics().density,getResources().getConfiguration().fontScale,selected);}
    GradientDrawable buttonBackground(boolean selected){return BlackIceTheme.surface(getResources().getDisplayMetrics().density,selected); }
    void addAction(String title,Runnable action){TextView b=button(title,v->action.run());if(tab==4){b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setCompoundDrawables(icon(BlackIceDialog.iconFor(title),CYAN),null,null,null);b.setCompoundDrawablePadding(dp(12));}if(tab==1&&!title.startsWith("Duration:")){if(contextualRow==null||contextualCount%2==0){contextualRow=row();LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);rowParams.topMargin=dp(6);inspector.addView(contextualRow,rowParams);}LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(56),1);cell.rightMargin=dp(4);contextualRow.addView(b,cell);contextualCount++;return;}LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(6);inspector.addView(b,params);}
    interface IndexAction{void apply(int index);}
    interface ValueAction{void apply(float value);}
    interface TextAction{void apply(String text);}
    void select(String label,String[] values,int current,IndexAction action){addAction(label+": "+values[current],()->BlackIceDialog.choices(this,label,values,current,i->{if(editable())action.apply(i);}));}
    void slider(String name,float value,ValueAction action){double[] current={value},before={value};inspector.addView(new com.blackice.bc1.menu.RulerView(this,name+" percent",0,100,1,new com.blackice.bc1.menu.RulerView.Binding(){public double value(){return current[0]*100;}public void begin(){before[0]=current[0];pausePlayback();}public void preview(double n){current[0]=n/100;}public void commit(){if(editable())action.apply((float)current[0]);}public void cancel(){current[0]=before[0];}}));}
    LinearLayout form(){LinearLayout l=column();l.setPadding(dp(18),dp(8),dp(18),dp(10));return l;}
    EditText field(LinearLayout form,String title,String value){form.addView(note(title));EditText e=new EditText(this);e.setText(value);e.setTextColor(TEXT);e.setSingleLine(false);e.setMinHeight(dp(48));form.addView(e);return e;}
    void dialog(String title,LinearLayout form,Runnable apply,Runnable delete){CrashLogs.operation("Dialog");ScrollView scroll=new ScrollView(this);scroll.addView(form);AlertDialog.Builder b=new com.blackice.bc1.TraceDialogBuilder(this).setTitle(title).setView(scroll).setPositiveButton("Apply",null).setNegativeButton("Cancel",null);if(delete!=null)b.setNeutralButton("Remove",(d,w)->{if(editable())delete.run();});AlertDialog dialog=b.create();dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(!editable())return;try{apply.run();dialog.dismiss();}catch(Exception e){Toast.makeText(this,e.getMessage()==null?"Check the entered values.":e.getMessage(),Toast.LENGTH_LONG).show();}}));dialog.show();}
    void numberDialog(String title,String value,TextAction action){LinearLayout form=form();EditText input=field(form,title,value);dialog(title,form,()->action.apply(input.getText().toString().trim()),null);}
    static long parseMs(String value){double seconds=Double.parseDouble(value);if(!Double.isFinite(seconds)||Math.abs(seconds)>7_200_000)throw new IllegalArgumentException("Enter a valid time in seconds.");return Math.round(seconds*1000);}
    static float parseFloat(EditText field){float value=Float.parseFloat(field.getText().toString());if(!Float.isFinite(value))throw new IllegalArgumentException("Enter a finite number.");return value;}
    static String seconds(long ms){return String.format(Locale.US,"%.2f",ms/1000d);}
    static String clock(long ms){return String.format(Locale.US,"%02d:%02d.%02d",ms/60000,(ms/1000)%60,(ms%1000)/10);}
}
