package com.blackice.bc1;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.OverlayPainter;
import com.blackice.bc1.editor.TitleDemoProject;
import java.io.IOException;

/** First motion exercise: write one title, choose its entrance, and play it. */
public final class TitleDemoActivity extends Activity {
    static final String PREFS="black-ice-title-demo";
    private static final int BG=0xFF071014, TEXT=0xFFF3F0E7, MUTED=0xFFA2B4B9,
            GREEN=0xFF35DEA1, LINE=0xFF395259, FIELD=0xFF101F24;
    private static final String TEXT_KEY="title", ANIMATION_KEY="animation";
    EditProject project;
    long previewMs=TitleDemoProject.ENTRANCE_MS;
    boolean playing;
    EditText titleInput;
    Preview preview;
    private SharedPreferences preferences;
    private Button fade,slide,play;
    private int animation=TitleDemoProject.FADE;
    private long startedAt;
    private LinearLayout content;

    private final Runnable frame=new Runnable(){
        @Override public void run(){
            if(!playing||isFinishing()||isDestroyed())return;
            previewMs=Math.min(TitleDemoProject.DURATION_MS,SystemClock.uptimeMillis()-startedAt);
            project.playheadMs=Math.min(previewMs,TitleDemoProject.DURATION_MS-1);
            preview.invalidate();
            if(previewMs>=TitleDemoProject.DURATION_MS){playing=false;updateButtons();}
            else preview.postOnAnimation(this);
        }
    };

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                |WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        preferences=getSharedPreferences(PREFS,MODE_PRIVATE);
        String words=state==null?preferences.getString(TEXT_KEY,"YOUR STORY"):state.getString(TEXT_KEY,"YOUR STORY");
        animation=state==null?preferences.getInt(ANIMATION_KEY,TitleDemoProject.FADE):state.getInt(ANIMATION_KEY,TitleDemoProject.FADE);
        if(animation!=TitleDemoProject.SLIDE)animation=TitleDemoProject.FADE;
        project=TitleDemoProject.create(words,animation);
        build(words);
    }

    private void build(String words){
        FrameLayout safe=new FrameLayout(this);
        safe.setBackgroundColor(BG);safe.setFitsSystemWindows(true);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        safe.addView(scroll,new FrameLayout.LayoutParams(-1,-1));

        FrameLayout center=new FrameLayout(this);
        scroll.addView(center,new ScrollView.LayoutParams(-1,-1));
        content=new LinearLayout(this){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int width=Math.min(MeasureSpec.getSize(widthSpec),dp(900));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),heightSpec);
            }
        };
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(20),dp(20),dp(24));
        content.setFocusableInTouchMode(true);
        FrameLayout.LayoutParams centered=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        center.addView(content,centered);

        TextView brand=label("BLACK ICE  ·  DEMO",12,GREEN,true);
        brand.setLetterSpacing(.10f);content.addView(brand);
        TextView heading=label("Your first animated title",23,TEXT,true);
        add(heading,8,14,-2);

        preview=new Preview(this);
        preview.setContentDescription("Animation preview");
        content.addView(preview,new LinearLayout.LayoutParams(-1,-2));

        add(label("Your title",13,MUTED,true),18,6,-2);
        titleInput=new EditText(this);
        titleInput.setContentDescription("Your title");
        titleInput.setHint("Type your title");
        titleInput.setHintTextColor(MUTED);titleInput.setTextColor(TEXT);titleInput.setTextSize(17);
        titleInput.setSingleLine(true);titleInput.setSelectAllOnFocus(true);
        titleInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        titleInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        titleInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TitleDemoProject.MAX_TITLE_LENGTH)});
        titleInput.setPadding(dp(14),dp(8),dp(14),dp(8));
        titleInput.setBackground(surface(FIELD,LINE));
        titleInput.setText(words);content.addView(titleInput,new LinearLayout.LayoutParams(-1,dp(52)));
        titleInput.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            public void onTextChanged(CharSequence value,int start,int before,int count){updateScene();}
            public void afterTextChanged(Editable value){}
        });
        titleInput.setOnEditorActionListener((view,action,event)->{
            if(action==EditorInfo.IME_ACTION_DONE){hideKeyboard();content.requestFocus();return true;}
            return false;
        });

        LinearLayout choices=new LinearLayout(this);choices.setOrientation(LinearLayout.HORIZONTAL);
        fade=button("Fade",()->choose(TitleDemoProject.FADE));
        slide=button("Slide",()->choose(TitleDemoProject.SLIDE));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,dp(50),1);left.rightMargin=dp(5);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(50),1);right.leftMargin=dp(5);
        choices.addView(fade,left);choices.addView(slide,right);add(choices,12,0,-2);
        play=button("Play",this::togglePlayback);add(play,12,0,dp(54));

        setContentView(safe);content.requestFocus();updateButtons();
    }

    private void updateScene(){
        stopPlayback();
        String words=titleInput.getText().toString();
        project=TitleDemoProject.create(words,animation);
        previewMs=TitleDemoProject.ENTRANCE_MS;
        preferences.edit().putString(TEXT_KEY,words).putInt(ANIMATION_KEY,animation).apply();
        preview.invalidate();updateButtons();
    }

    private void choose(int choice){
        animation=choice;hideKeyboard();content.requestFocus();updateScene();
    }

    private void togglePlayback(){
        hideKeyboard();content.requestFocus();
        if(playing){stopPlayback();return;}
        if(TitleDemoProject.sanitizeTitle(titleInput.getText().toString()).isEmpty())return;
        previewMs=0;project.playheadMs=0;startedAt=SystemClock.uptimeMillis();playing=true;
        updateButtons();preview.invalidate();preview.postOnAnimation(frame);
    }

    private void stopPlayback(){
        playing=false;if(preview!=null)preview.removeCallbacks(frame);updateButtons();
    }

    private void updateButtons(){
        if(fade==null||slide==null||play==null)return;
        styleChoice(fade,animation==TitleDemoProject.FADE);
        styleChoice(slide,animation==TitleDemoProject.SLIDE);
        boolean canPlay=!TitleDemoProject.sanitizeTitle(titleInput.getText().toString()).isEmpty();
        play.setEnabled(canPlay);
        play.setText(playing?"Stop":"Play");play.setContentDescription(playing?"Stop":"Play");
        play.setTextColor(canPlay?BG:MUTED);
        play.setBackground(surface(canPlay?GREEN:FIELD,canPlay?GREEN:LINE));
    }

    private void styleChoice(Button button,boolean selected){
        button.setSelected(selected);button.setTextColor(selected?GREEN:TEXT);
        button.setBackground(surface(selected?0xFF153B30:FIELD,selected?GREEN:LINE));
    }

    private void hideKeyboard(){
        InputMethodManager input=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(input!=null&&titleInput!=null)input.hideSoftInputFromWindow(titleInput.getWindowToken(),0);
    }

    @Override protected void onPause(){stopPlayback();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        out.putString(TEXT_KEY,titleInput.getText().toString());out.putInt(ANIMATION_KEY,animation);
        super.onSaveInstanceState(out);
    }
    @Override protected void onDestroy(){
        if(preview!=null){preview.removeCallbacks(frame);preview.painter.release();}
        super.onDestroy();
    }

    private Button button(String title,Runnable action){
        Button button=new Button(this);button.setText(title);button.setContentDescription(title);
        button.setAllCaps(false);button.setTextSize(16);button.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        button.setBackgroundTintList(null);button.setStateListAnimator(null);
        button.setMinHeight(dp(48));button.setPadding(dp(10),0,dp(10),0);
        button.setOnClickListener(view->action.run());return button;
    }
    private TextView label(String text,int size,int color,boolean bold){
        TextView label=new TextView(this);label.setText(text);label.setTextSize(size);label.setTextColor(color);
        if(bold)label.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return label;
    }
    private void add(View view,int top,int bottom,int height){
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,height);
        layout.topMargin=dp(top);layout.bottomMargin=dp(bottom);content.addView(view,layout);
    }
    private GradientDrawable surface(int color,int border){
        GradientDrawable background=new GradientDrawable();background.setColor(color);
        background.setCornerRadius(dp(12));background.setStroke(dp(1),border);return background;
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}

    final class Preview extends View {
        final OverlayPainter painter;
        private final Paint border=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint placeholder=new Paint(Paint.ANTI_ALIAS_FLAG);
        Preview(Context context){super(context);painter=new OverlayPainter(context);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int width=MeasureSpec.getSize(widthSpec);
            int height=Math.max(dp(100),Math.min(dp(380),Math.round(width*9f/16f)));
            setMeasuredDimension(width,height);
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float width=Math.min(getWidth()-2f,getHeight()*16f/9f-2),height=width*9f/16f;
            RectF frame=new RectF((getWidth()-width)/2,(getHeight()-height)/2,(getWidth()+width)/2,(getHeight()+height)/2);
            Path clip=new Path();clip.addRoundRect(frame,dp(12),dp(12),Path.Direction.CW);
            canvas.save();canvas.clipPath(clip);canvas.drawColor(TitleDemoProject.BACKGROUND_COLOR);
            canvas.translate(frame.left,frame.top);
            long time=Math.max(0,Math.min(TitleDemoProject.DURATION_MS-1,previewMs));
            // The background is fixed; only the title needs the editor's shared text renderer.
            try{painter.draw(canvas,Math.round(width),Math.round(height),project.overlays.get(1),time);}
            catch(IOException exception){throw new IllegalStateException("Cannot draw the demo title",exception);}
            if(TitleDemoProject.sanitizeTitle(titleInput==null?"":titleInput.getText().toString()).isEmpty()){
                placeholder.setColor(MUTED);placeholder.setTextSize(dp(15));placeholder.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("Your title appears here",width/2,height/2,placeholder);
            }
            canvas.restore();border.setStyle(Paint.Style.STROKE);border.setStrokeWidth(dp(1));border.setColor(LINE);
            canvas.drawRoundRect(frame,dp(12),dp(12),border);
        }
    }
}
