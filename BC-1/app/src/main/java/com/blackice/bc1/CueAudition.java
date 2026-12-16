package com.blackice.bc1;

import android.media.MediaPlayer;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** A short source audition, independent of editing playback, playhead and history. */
final class CueAudition {
    private final EditorActivity a;
    private final String uri;
    private final long start,in,out;
    private final float speed;
    private final List<Long> proposed;
    private TextView label,previous,next,listen;
    private int index;
    private MediaPlayer player;
    private long target;

    CueAudition(EditorActivity activity,String uri,long start,long in,long out,float speed,List<Long> proposed){
        a=activity;this.uri=uri;this.start=start;this.in=in;this.out=out;this.speed=speed;this.proposed=proposed;
    }

    View controls(String summary){
        LinearLayout content=a.form();
        content.addView(a.note(summary+" Listen to the source around each proposed cue before adding it."));
        label=a.note("");content.addView(label);
        LinearLayout row=a.row();
        previous=a.button("Previous",v->move(-1));
        listen=a.button("Listen",v->{if(player==null)play();else stop();});
        next=a.button("Next",v->move(1));
        for(TextView b:new TextView[]{previous,listen,next})
            row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(row);
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        move(0);
        return scroll;
    }

    private void move(int delta){
        boolean resume=player!=null;
        stop();
        index=Math.max(0,Math.min(proposed.size()-1,index+delta));
        previous.setEnabled(index>0);next.setEnabled(index+1<proposed.size());
        target=com.blackice.bc1.editor.Beats.auditionTime(proposed.get(index),start,in,out,speed);
        if(resume)play();
    }

    private void play(){
        try{
            MediaPlayer p=new MediaPlayer();
            player=p;
            p.setOnErrorListener((mp,what,extra)->{if(mp==player)failed();return true;});
            p.setOnCompletionListener(mp->{if(mp==player)stop();});
            p.setOnPreparedListener(mp->{
                if(mp!=player)return;
                try{mp.seekTo(Math.max(in,target-350),MediaPlayer.SEEK_CLOSEST);}
                catch(RuntimeException bad){failed();}
            });
            p.setOnSeekCompleteListener(mp->{
                if(mp!=player)return;
                try{mp.start();a.main.post(tick);}
                catch(RuntimeException bad){failed();}
            });
            p.setDataSource(a,Uri.parse(uri));
            p.prepareAsync();
            listen.setText("Stop");listen.setContentDescription("Stop source audition");
            label.setText(title()+" · Loading…");
        }catch(Exception bad){failed();}
    }

    private String title(){
        return (index+1)+" of "+proposed.size()+" · "+EditorActivity.clock(proposed.get(index));
    }

    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(player==null)return;
            if(!a.active||a.isDestroyed()){stop();return;}
            try{
                long at=player.getCurrentPosition();
                if(at>=Math.min(out,target+1150)){stop();return;}
                boolean cue=at>=target&&at<target+180;
                label.setText(title()+(cue?"   ● CUE":"   Playing"));
                label.setTextColor(cue?EditorActivity.CYAN:EditorActivity.TEXT);
                a.main.postDelayed(this,40);
            }catch(RuntimeException bad){failed();}
        }
    };

    private void failed(){
        stop();
        label.setText(title()+" · Source audition unavailable");
    }

    void stop(){
        a.main.removeCallbacks(tick);
        MediaPlayer p=player;player=null;
        if(p!=null)p.release();
        listen.setText("Listen");listen.setContentDescription("Listen to proposed cue");
        label.setText(title());label.setTextColor(EditorActivity.TEXT);
    }
}
