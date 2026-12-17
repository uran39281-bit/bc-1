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
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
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
import com.blackice.bc1.editor.TitleDemoHighlight;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

/** Small motion exercise: write one title, choose an animation, and play it. */
public final class TitleDemoActivity extends Activity {
    static final String PREFS="black-ice-title-demo";
    private static final int BG=0xFF071014, TEXT=0xFFF3F0E7, MUTED=0xFFA2B4B9,
            GREEN=0xFF35DEA1, LINE=0xFF395259, FIELD=0xFF101F24;
    private static final String TEXT_KEY="title", ANIMATION_KEY="animation", WORD_KEY="highlight-word";
    EditProject project;
    long previewMs=TitleDemoProject.ENTRANCE_MS;
    boolean playing;
    EditText titleInput;
    Preview preview;
    private SharedPreferences preferences;
    private Button fade,slide,highlight,play;
    private TextView highlightHint;
    int animation=TitleDemoProject.FADE;
    int selectedWord=-1;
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
        selectedWord=state==null?preferences.getInt(WORD_KEY,-1):state.getInt(WORD_KEY,-1);
        if(animation!=TitleDemoProject.SLIDE&&animation!=TitleDemoProject.HIGHLIGHT)animation=TitleDemoProject.FADE;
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
        highlightHint=label("Tap a word above to highlight it.",13,MUTED,false);
        add(highlightHint,8,0,-2);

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
        highlight=button("Highlight",()->choose(TitleDemoProject.HIGHLIGHT));
        Button[] modes={fade,slide,highlight};
        for(int i=0;i<modes.length;i++){
            Button mode=modes[i];mode.setSingleLine(true);mode.setTextSize(15);
            mode.setPadding(dp(4),0,dp(4),0);
            LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,dp(50),1);
            if(i>0)layout.leftMargin=dp(4);if(i<modes.length-1)layout.rightMargin=dp(4);
            choices.addView(mode,layout);
        }
        add(choices,12,0,-2);
        play=button("Play",this::togglePlayback);add(play,12,0,dp(54));

        setContentView(safe);content.requestFocus();updateButtons();
    }

    private void updateScene(){
        stopPlayback();
        String words=titleInput.getText().toString();
        project=TitleDemoProject.create(words,animation);
        previewMs=TitleDemoProject.ENTRANCE_MS;
        preferences.edit().putString(TEXT_KEY,words).putInt(ANIMATION_KEY,animation).putInt(WORD_KEY,selectedWord).apply();
        preview.invalidate();updateButtons();
    }

    private void choose(int choice){
        animation=choice;hideKeyboard();content.requestFocus();updateScene();
    }

    void selectWord(int index){
        if(animation!=TitleDemoProject.HIGHLIGHT)return;
        String[] words=TitleDemoProject.words(titleInput.getText().toString());
        if(index<0||index>=words.length)return;
        selectedWord=index;hideKeyboard();preview.requestFocus();updateScene();
    }

    private void stepWord(int direction){
        String title=titleInput.getText().toString();
        int count=TitleDemoProject.words(title).length;
        if(count==0)return;
        int current=TitleDemoProject.resolveWordIndex(title,selectedWord);
        selectWord((current+direction+count)%count);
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
        if(fade==null||slide==null||highlight==null||play==null)return;
        styleChoice(fade,animation==TitleDemoProject.FADE);
        styleChoice(slide,animation==TitleDemoProject.SLIDE);
        boolean highlighting=animation==TitleDemoProject.HIGHLIGHT;
        styleChoice(highlight,highlighting);
        highlightHint.setVisibility(highlighting?View.VISIBLE:View.GONE);
        boolean canPlay=!TitleDemoProject.sanitizeTitle(titleInput.getText().toString()).isEmpty();
        preview.setClickable(highlighting&&canPlay);
        preview.setFocusable(highlighting&&canPlay);
        preview.setFocusableInTouchMode(highlighting&&canPlay);
        if(Build.VERSION.SDK_INT>=30){
            String[] words=TitleDemoProject.words(titleInput.getText().toString());
            int index=TitleDemoProject.resolveWordIndex(titleInput.getText().toString(),selectedWord);
            preview.setStateDescription(highlighting&&index>=0?"Highlighted word: "+words[index]:null);
        }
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
        out.putString(TEXT_KEY,titleInput.getText().toString());out.putInt(ANIMATION_KEY,animation);out.putInt(WORD_KEY,selectedWord);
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
        private final int touchSlop;
        private float downX,downY;
        private int touchWord=-1,clickedWord=-1;
        private boolean moved;
        Preview(Context context){super(context);painter=new OverlayPainter(context);touchSlop=ViewConfiguration.get(context).getScaledTouchSlop();}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int width=MeasureSpec.getSize(widthSpec);
            int height=Math.max(dp(100),Math.min(dp(380),Math.round(width*9f/16f)));
            setMeasuredDimension(width,height);
        }
        RectF frameBounds(){
            float width=Math.min(getWidth()-2f,getHeight()*16f/9f-2),height=width*9f/16f;
            return new RectF((getWidth()-width)/2,(getHeight()-height)/2,(getWidth()+width)/2,(getHeight()+height)/2);
        }
        List<TitleDemoHighlight.WordBox> wordBounds(){
            RectF frame=frameBounds();
            if(frame.width()<=0||frame.height()<=0)return Collections.emptyList();
            return TitleDemoHighlight.wordBounds(project,titleInput.getText().toString(),Math.round(frame.width()),Math.round(frame.height()));
        }
        private int wordAt(float x,float y){
            RectF frame=frameBounds();
            if(!frame.contains(x,y))return -1;
            return TitleDemoHighlight.hitTest(wordBounds(),x-frame.left,y-frame.top);
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            if(animation!=TitleDemoProject.HIGHLIGHT||!isClickable())return super.onTouchEvent(event);
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    touchWord=wordAt(event.getX(),event.getY());
                    if(touchWord<0)return false;
                    downX=event.getX();downY=event.getY();moved=false;setPressed(true);return true;
                case MotionEvent.ACTION_MOVE:
                    if(Math.abs(event.getX()-downX)>touchSlop||Math.abs(event.getY()-downY)>touchSlop){moved=true;setPressed(false);}
                    return touchWord>=0;
                case MotionEvent.ACTION_UP:
                    boolean activate=touchWord>=0&&!moved&&wordAt(event.getX(),event.getY())==touchWord;
                    clickedWord=activate?touchWord:-1;touchWord=-1;setPressed(false);
                    if(activate)performClick();
                    return activate;
                case MotionEvent.ACTION_CANCEL:
                    touchWord=-1;clickedWord=-1;setPressed(false);return true;
                default:return touchWord>=0;
            }
        }
        @Override public boolean performClick(){
            super.performClick();
            if(animation!=TitleDemoProject.HIGHLIGHT||!isClickable())return false;
            int index=clickedWord;clickedWord=-1;
            if(index>=0)selectWord(index);else stepWord(1);
            return true;
        }
        @Override public boolean onKeyDown(int key,KeyEvent event){
            if(animation==TitleDemoProject.HIGHLIGHT&&isClickable()){
                if(key==KeyEvent.KEYCODE_DPAD_LEFT){stepWord(-1);return true;}
                if(key==KeyEvent.KEYCODE_DPAD_RIGHT){stepWord(1);return true;}
                if(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_SPACE){
                    if(event.getRepeatCount()==0)setPressed(true);return true;
                }
            }
            return super.onKeyDown(key,event);
        }
        @Override public boolean onKeyUp(int key,KeyEvent event){
            if(animation==TitleDemoProject.HIGHLIGHT&&isClickable()
                    &&(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_SPACE)){
                boolean activate=isPressed()&&!event.isCanceled();setPressed(false);
                if(activate)performClick();return true;
            }
            return super.onKeyUp(key,event);
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            if(animation==TitleDemoProject.HIGHLIGHT&&isClickable()){
                info.setClassName(Button.class.getName());
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,"Next highlighted word"));
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                info.setScrollable(true);
                String[] words=TitleDemoProject.words(titleInput.getText().toString());
                int index=TitleDemoProject.resolveWordIndex(titleInput.getText().toString(),selectedWord);
                if(index>=0)info.setText("Highlighted word: "+words[index]);
            }
        }
        @Override public boolean performAccessibilityAction(int action,Bundle arguments){
            if(animation==TitleDemoProject.HIGHLIGHT&&isClickable()){
                if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD){stepWord(1);return true;}
                if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){stepWord(-1);return true;}
            }
            return super.performAccessibilityAction(action,arguments);
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            RectF frame=frameBounds();float width=frame.width(),height=frame.height();
            Path clip=new Path();clip.addRoundRect(frame,dp(12),dp(12),Path.Direction.CW);
            canvas.save();canvas.clipPath(clip);canvas.drawColor(TitleDemoProject.BACKGROUND_COLOR);
            canvas.translate(frame.left,frame.top);
            long time=Math.max(0,Math.min(TitleDemoProject.DURATION_MS-1,previewMs));
            // The background is fixed; only the title needs the editor's shared text renderer.
            try{
                if(animation==TitleDemoProject.HIGHLIGHT)
                    TitleDemoHighlight.draw(canvas,Math.round(width),Math.round(height),project,time,titleInput.getText().toString(),selectedWord,painter);
                else painter.draw(canvas,Math.round(width),Math.round(height),project.overlays.get(1),time);
            }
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
