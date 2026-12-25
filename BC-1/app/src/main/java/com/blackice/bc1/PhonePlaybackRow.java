package com.blackice.bc1;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Stable phone transport: Undo, Redo, Backward, Play/Pause, Forward, Add Marker. */
final class PhonePlaybackRow extends ViewGroup {
    private final MobileChrome mobile;
    private final EditorActivity a;
    final TextView undo,redo,backward,forward,marker;
    final PlaybackButton play;

    PhonePlaybackRow(MobileChrome owner){
        super(owner.a);mobile=owner;a=owner.a;setTag("phone-transport");
        undo=action("Undo","Undo",()->a.undo(false),"undo");
        redo=action("Redo","Redo",()->a.undo(true),"redo");
        backward=action("SkipStart","Previous edit point",()->mobile.boundary(false),"backward");
        play=a.playbackButton();play.setTag("phone-transport-play");addView(play);a.play=play;
        forward=action("SkipEnd","Next edit point",()->mobile.boundary(true),"forward");
        marker=action("Flag","Add Marker",a::toggleMarker,"marker");
        marker.setTooltipText("Add marker at playhead. Long press to manage markers.");
        marker.setOnLongClickListener(v->{LandmarkControls.show(a);return true;});
        backward.setTooltipText("Previous edit point. Long press for frame and jump controls.");
        forward.setTooltipText("Next edit point. Long press for frame and jump controls.");
        backward.setOnLongClickListener(v->{seekOptions(false);return true;});
        forward.setOnLongClickListener(v->{seekOptions(true);return true;});
        play.setTooltipText("Play / pause (Space). Long press for frame and jump controls.");
        play.setOnLongClickListener(v->{navigationOptions();return true;});
        a.jumpStart=a.jumpEnd=null;mobile.undo=undo;mobile.redo=redo;sync();
    }

    private TextView action(String icon,String label,Runnable run,String name){
        TextView control=mobile.control(icon,label,v->run.run());
        control.setTag("phone-transport-"+name);control.setPadding(dp(13),0,dp(13),0);
        addView(control);return control;
    }

    private int dp(float n){return a.dp(n);}
    int requiredHeightForWidth(int width){
        return PhoneTransportGeometry.height(width,dp(48),dp(54));
    }

    void sync(){
        boolean editable=!a.uiLocked&&!a.loading&&!a.importing&&!a.captionApplying&&!a.exporting();
        EditorActivity.dim(undo,editable&&!a.undo.isEmpty());
        EditorActivity.dim(redo,editable&&!a.redo.isEmpty());
        boolean available=!a.loading&&a.project.durationMs()>0;
        EditorActivity.dim(play,available);
        EditorActivity.dim(backward,available&&a.project.playheadMs>0);
        EditorActivity.dim(forward,available&&a.project.playheadMs<a.project.durationMs());
        EditorActivity.dim(marker,editable&&available);
        a.syncPlayButton();
    }

    private void seekOptions(boolean next){
        String destination=a.clip()!=null||a.overlay()!=null?"selected clip":"project";
        String[] labels={next?"Next frame":"Previous frame",next?"Next edit point":"Previous edit point",
            (next?"Jump to end of ":"Jump to beginning of ")+destination};
        new TraceDialogBuilder(a).setTitle(next?"Forward":"Backward").setItems(labels,(d,index)->{
            if(index==0)a.stepFrames(next?1:-1);
            else if(index==1)mobile.boundary(next);
            else a.jump(next);
        }).setNegativeButton("Back",null).show();
    }

    private void navigationOptions(){
        String destination=a.clip()!=null||a.overlay()!=null?"selected clip":"project";
        String[] labels={"Previous frame","Next frame","Previous edit point","Next edit point",
            "Jump to beginning of "+destination,"Jump to end of "+destination};
        new TraceDialogBuilder(a).setTitle("Playback navigation").setItems(labels,(d,index)->{
            if(index<2)a.stepFrames(index==1?1:-1);
            else if(index<4)mobile.boundary(index==3);
            else a.jump(index==5);
        }).setNegativeButton("Back",null).show();
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);
        if(MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED)width=dp(280);
        for(int i=0;i<getChildCount();i++)getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(dp(48),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(48),MeasureSpec.EXACTLY));
        setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(requiredHeightForWidth(width),heightSpec));
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int width=r-l,target=dp(48),rows=PhoneTransportGeometry.rows(width,target);
        int rowHeight=Math.max(dp(54),(b-t)/rows);
        PhoneTransportGeometry.Layout layout=PhoneTransportGeometry.arrange(width,target,rowHeight,dp(8));
        for(int i=0;i<getChildCount();i++){
            PhoneTransportGeometry.Bounds box=layout.controls[i];
            View view=getChildAt(i);view.layout(box.left,box.top,box.right,box.bottom);
        }
    }
}
