package com.blackice.bc1;

import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.widget.TextView;

/** Shared presentation tokens. No rendering or project state belongs in this class. */
public final class BlackIceTheme {
    private BlackIceTheme(){}
    public static final int SPACE=8,CONTROL=48,RADIUS=8;
    public static final int BACKGROUND=0xFF07111B,PRIMARY=0xFF0C1825,SECONDARY=0xFF0C1825,
        ELEVATED=0xFF101E2C,ACCENT=0xFF48E59F,ICE=0xFF7CD5F3,
        ON_ACCENT=0xFF03130D,DISABLED=0xFF748499,TEXT=0xFFF2F6FA,MUTED=0xFF97A8BA,BORDER=0xFF213548;
    public static final int TAB_TITLE=ACCENT;
    /** The compact layer-menu template, shared by controls without changing their hit targets. */
    public static final String CONTROL_STYLE_ID="black-ice-compact-v1513";
    public static final int CONTROL_FILL=PRIMARY,CONTROL_SELECTED_FILL=0xFF103A35,
        CONTROL_HOVER_FILL=0xFF122536,CONTROL_PRESSED_FILL=0xFF16394A,
        CONTROL_BORDER=0xFF4D6A82,CONTROL_SELECTED_BORDER=ACCENT,CONTROL_DISABLED_BORDER=0xFF192B3A,
        CONTROL_WAVE=0x0C42BAFF;
    // Opaque colors keep enabled labels >=11.25:1 and icons >=7.37:1 on every
    // interaction fill. The idle outline is 3.15:1; disabled labels retain 4.69:1.
    // Selection keeps its green fill while the border reports pointer/keyboard input.
    private static final ColorStateList CONTROL_TEXT_COLORS=new ColorStateList(new int[][]{
        new int[]{-android.R.attr.state_enabled},new int[]{}
    },new int[]{DISABLED,TEXT});
    private static final ColorStateList CONTROL_ICON_COLORS=new ColorStateList(new int[][]{
        new int[]{-android.R.attr.state_enabled},new int[]{}
    },new int[]{DISABLED,ICE});
    public static ColorStateList controlTextColors(){return CONTROL_TEXT_COLORS;}
    public static ColorStateList controlIconColors(){return CONTROL_ICON_COLORS;}
    public static ColorStateList tabTextColors(){return controlTextColors();}
    public static void styleTab(android.widget.TextView view,boolean selected){
        // Keep the caller's placement and painted/touch geometry. Only panel headings are green.
        view.setTextColor(controlTextColors());view.setCompoundDrawableTintList(controlIconColors());view.setSelected(selected);
    }
    /** Explicit creation-time styling; callers can still apply primary/danger roles afterwards. */
    public static void styleControl(TextView view,boolean selected){
        view.setBackgroundTintList(null);view.setStateListAnimator(null);view.setElevation(0);
        view.setTextColor(controlTextColors());view.setCompoundDrawableTintList(controlIconColors());view.setSelected(selected);
        view.setBackground(controlSurface(view.getResources().getDisplayMetrics().density,
            view.getResources().getConfiguration().fontScale,false));
    }
    /** Full-bound surface for panels, numeric fields and already-inset painted control children. */
    public static GradientDrawable surface(float density,boolean active){
        return new CompactSurface(density,1f,active,false);
    }
    /** Compact painted frame inside the existing native touch/focus bounds. */
    public static GradientDrawable controlSurface(float density,float fontScale,boolean active){
        return new CompactSurface(density,fontScale,active,true);
    }
    /**
     * A solid GradientDrawable-compatible frame with cached static wave paths. It does not animate,
     * modify layout, clip text, or retain a view. The drawable callback is consulted only to leave
     * enough painted space for measured multiline text or compound icons.
     */
    public static final class CompactSurface extends GradientDrawable {
        private final float density,fontScale;
        private final boolean insetControl;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF frame=new RectF();
        private final Path outline=new Path(),waves=new Path();
        private ColorStateList fillColors,strokeColors;
        private float radius,strokeWidth,dashWidth,dashGap;
        private DashPathEffect strokeDash;
        private float[] cornerRadii;
        private boolean geometryDirty=true;
        private float lastInset=-1;
        CompactSurface(float density,float fontScale,boolean active,boolean insetControl){
            this.density=Math.max(.1f,density);this.fontScale=Math.max(1f,fontScale);this.insetControl=insetControl;
            setColor(new ColorStateList(new int[][]{
                new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_selected},
                new int[]{android.R.attr.state_checked},new int[]{android.R.attr.state_activated},
                new int[]{android.R.attr.state_pressed},new int[]{android.R.attr.state_hovered},new int[]{}
            },new int[]{CONTROL_FILL,CONTROL_SELECTED_FILL,CONTROL_SELECTED_FILL,CONTROL_SELECTED_FILL,
                active?CONTROL_SELECTED_FILL:CONTROL_PRESSED_FILL,active?CONTROL_SELECTED_FILL:CONTROL_HOVER_FILL,
                active?CONTROL_SELECTED_FILL:CONTROL_FILL}));
            setStroke(Math.max(1,Math.round(this.density)),new ColorStateList(new int[][]{
                new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_pressed},
                new int[]{android.R.attr.state_focused},new int[]{android.R.attr.state_hovered},
                new int[]{android.R.attr.state_selected},new int[]{android.R.attr.state_checked},new int[]{android.R.attr.state_activated},new int[]{}
            },new int[]{CONTROL_DISABLED_BORDER,TEXT,ICE,ICE,CONTROL_SELECTED_BORDER,CONTROL_SELECTED_BORDER,CONTROL_SELECTED_BORDER,active?CONTROL_SELECTED_BORDER:CONTROL_BORDER}));
            setCornerRadius(RADIUS*this.density);
        }
        public String styleId(){return CONTROL_STYLE_ID;}
        public float radiusPx(){return radius;}
        public float strokeWidthPx(){return strokeWidth;}
        public boolean wavesEnabled(){return true;}
        public boolean isInsetControl(){return insetControl;}
        public int fillColorForState(int[] state){return fillColors==null?CONTROL_FILL:fillColors.getColorForState(state,fillColors.getDefaultColor());}
        public int borderColorForState(int[] state){return strokeColors==null?CONTROL_BORDER:strokeColors.getColorForState(state,strokeColors.getDefaultColor());}
        public float verticalInsetPx(){
            if(!insetControl)return 0;
            float minimum=32*density*fontScale,maxInset=6*density*fontScale;
            if(getCallback() instanceof TextView){
                TextView text=(TextView)getCallback();
                android.text.Layout layout=text.getLayout();
                float lineHeight=layout==null?text.getPaint().getFontMetricsInt(null):layout.getHeight();
                minimum=Math.max(minimum,lineHeight+text.getCompoundPaddingTop()+text.getCompoundPaddingBottom()+2*density);
                // The control glyphs are square. Compound extents include their width without
                // allocating TextView.getCompoundDrawables()'s four-element array each frame.
                int side=Math.max(text.getCompoundPaddingLeft()-text.getPaddingLeft(),text.getCompoundPaddingRight()-text.getPaddingRight());
                int iconSide=Math.max(0,side-text.getCompoundDrawablePadding());
                minimum=Math.max(minimum,iconSide+text.getPaddingTop()+text.getPaddingBottom()+2*density);
                // Vertical compound icons stay at their edge padding even with centered text.
                // Keep that anchored content inside the painted frame without moving the view.
                if(text.getCompoundPaddingTop()>text.getPaddingTop())maxInset=Math.min(maxInset,text.getPaddingTop());
                if(text.getCompoundPaddingBottom()>text.getPaddingBottom())maxInset=Math.min(maxInset,text.getPaddingBottom());
            }
            return Math.max(0,Math.min(maxInset,(getBounds().height()-minimum)/2f));
        }
        /** A copy in drawable coordinates, including the stroke's outside edge. */
        public RectF paintedBounds(){Rect b=getBounds();float inset=verticalInsetPx();return new RectF(b.left,b.top+inset,b.right,b.bottom-inset);}
        @Override public void setColor(int color){setColor(ColorStateList.valueOf(color));}
        @Override public void setColor(ColorStateList colors){super.setColor(colors);fillColors=colors;invalidateSelf();}
        @Override public void setStroke(int width,int color){setStroke(width,ColorStateList.valueOf(color),0,0);}
        @Override public void setStroke(int width,ColorStateList colors){setStroke(width,colors,0,0);}
        @Override public void setStroke(int width,int color,float dashWidth,float dashGap){setStroke(width,ColorStateList.valueOf(color),dashWidth,dashGap);}
        @Override public void setStroke(int width,ColorStateList colors,float dashWidth,float dashGap){
            super.setStroke(width,colors,dashWidth,dashGap);strokeWidth=width;strokeColors=colors;this.dashWidth=dashWidth;this.dashGap=dashGap;strokeDash=dashWidth>0&&dashGap>0?new DashPathEffect(new float[]{dashWidth,dashGap},0):null;geometryDirty=true;invalidateSelf();
        }
        @Override public void setCornerRadius(float radius){super.setCornerRadius(radius);this.radius=Math.max(0,radius);cornerRadii=null;geometryDirty=true;invalidateSelf();}
        @Override public void setCornerRadii(float[] radii){super.setCornerRadii(radii);cornerRadii=radii==null?null:radii.clone();geometryDirty=true;invalidateSelf();}
        @Override protected void onBoundsChange(Rect bounds){super.onBoundsChange(bounds);geometryDirty=true;}
        private void geometry(){
            float inset=verticalInsetPx();if(!geometryDirty&&inset==lastInset)return;
            geometryDirty=false;lastInset=inset;Rect b=getBounds();float half=strokeWidth/2f;
            frame.set(b.left+half,b.top+inset+half,b.right-half,b.bottom-inset-half);
            outline.reset();if(cornerRadii==null)outline.addRoundRect(frame,radius,radius,Path.Direction.CW);else outline.addRoundRect(frame,cornerRadii,Path.Direction.CW);
            // Keep the quiet template detail in the bottom 6dp, below the label's
            // main reading area. Its position never changes with interaction state.
            waves.reset();float height=Math.min(frame.height()*.18f,6*density*fontScale),top=frame.bottom-height,width=frame.width();
            for(int i=0;i<2;i++){float y=top+height*(.25f+i*.4f);waves.moveTo(frame.left,y);waves.cubicTo(frame.left+width*.35f,y-height*.16f,frame.left+width*.5f,y+height*.2f,frame.right,y);}
        }
        private int alphaColor(int color){return (color&0x00ffffff)|(Math.round(Color.alpha(color)*(getAlpha()/255f))<<24);}
        @Override public void draw(Canvas canvas){
            geometry();if(frame.isEmpty())return;
            paint.setColorFilter(getColorFilter());paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);paint.setColor(alphaColor(fillColorForState(getState())));canvas.drawPath(outline,paint);
            int save=canvas.save();canvas.clipPath(outline);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(.5f,.6f*density));paint.setColor(alphaColor(CONTROL_WAVE));canvas.drawPath(waves,paint);canvas.restoreToCount(save);
            if(strokeWidth>0){paint.setStrokeWidth(strokeWidth);paint.setColor(alphaColor(borderColorForState(getState())));paint.setPathEffect(strokeDash);canvas.drawPath(outline,paint);}
        }
        @Override public void getOutline(Outline out){RectF bounds=paintedBounds();out.setRoundRect(Math.round(bounds.left),Math.round(bounds.top),Math.round(bounds.right),Math.round(bounds.bottom),radius);out.setAlpha(getAlpha()/255f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        // A base GradientDrawable constant-state clone would discard the static template decoration.
        @Override public ConstantState getConstantState(){return null;}
    }
    /** The single primary action (Export): restrained mint fill. */
    static GradientDrawable primary(float density){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFF48E59F,0xFF36D991});
        d.setCornerRadius(7*density);d.setStroke(Math.max(1,(int)density),ACCENT);return d;
    }
    static Drawable tab(float density,boolean active){
        return new Drawable(){final Paint p=new Paint(3);
            public void draw(Canvas c){Rect b=getBounds();p.setColor(active?0x1248E59F:0x00000000);c.drawRect(b,p);if(active){p.setColor(ACCENT);c.drawRect(b.left+8*density,b.bottom-2*density,b.right-8*density,b.bottom,p);}}
            public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    /** Static decoration only on workspace chrome, never on top of preview or clips. */
    static Drawable backdrop(){return new Drawable(){final Paint p=new Paint(3);
        public void draw(Canvas c){Rect b=getBounds();p.setShader(new LinearGradient(0,0,b.width(),b.height(),new int[]{BACKGROUND,0xFF122338,BACKGROUND},null,Shader.TileMode.CLAMP));c.drawRect(b,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(0x107CD5F3);float x=b.width()*.72f,y=b.height()*.12f;for(int i=0;i<3;i++)c.drawCircle(x,y,b.width()*(.12f+i*.045f),p);p.setStyle(Paint.Style.FILL);}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.OPAQUE;}
    };}
}
