package com.blackice.bc1;
import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
/** Preserve native dialog behavior while tracing and styling its separate input window. */
public final class TraceDialogBuilder extends AlertDialog.Builder {
 private static final int[] BUTTONS={AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL};
 public TraceDialogBuilder(Context context){super(context);}
 public TraceDialogBuilder(Context context,int theme){super(context,theme);}
 @Override public AlertDialog create(){AlertDialog dialog=super.create();Window window=dialog.getWindow();ActionTrace.install(window);if(window!=null)installTemplate(dialog,window);return dialog;}
 /** Do not replace callers' OnShowListener, validation, adapters, or native check/radio state. */
 private static void installTemplate(AlertDialog dialog,Window window){
  View decor=window.getDecorView();
  decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   private boolean windowStyled;
   private final ViewTreeObserver.OnPreDrawListener paint=()->{
    boolean nativeContent=false,rowsChanged=false;
    for(int id:BUTTONS){Button button=dialog.getButton(id);if(button==null||button.getVisibility()!=View.VISIBLE)continue;nativeContent=true;if(!(button.getBackground() instanceof BlackIceTheme.CompactSurface)){BlackIceTheme.styleControl(button,button.isSelected());button.setAllCaps(false);}}
    ListView list=dialog.getListView();
    if(list!=null){
     nativeContent=true;int width=list.getWidth()-list.getListPaddingLeft()-list.getListPaddingRight();
     for(int i=0;i<list.getChildCount();i++){
      View child=list.getChildAt(i);
      if(child instanceof TextView){
       TextView row=(TextView)child;
       if(!(row.getBackground() instanceof BlackIceTheme.CompactSurface))BlackIceTheme.styleControl(row,row.isSelected());
       // Native text1 choice rows must fill their ListView, even when the dialog's
       // cached AT_MOST measure spec would let MATCH_PARENT shrink to the label.
       // Restrict this to direct native rows; footer buttons and custom layouts
       // retain their geometry. Recycled rows and resized windows use live bounds.
       ViewGroup.LayoutParams params=row.getLayoutParams();
       if(row.getId()==android.R.id.text1&&params!=null&&width>0&&params.width!=width){
        params.width=width;row.setLayoutParams(params);rowsChanged=true;
       }
      }
     }
    }
    if(nativeContent&&!windowStyled){windowStyled=true;window.setBackgroundDrawable(BlackIceTheme.surface(decor.getResources().getDisplayMetrics().density,false));}
    return !rowsChanged;
   };
   @Override public void onViewAttachedToWindow(View view){view.getViewTreeObserver().addOnPreDrawListener(paint);}
   @Override public void onViewDetachedFromWindow(View view){if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(paint);}
  });
 }
}
