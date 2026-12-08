package com.blackice.bc1;
import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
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
    boolean nativeContent=false;
    for(int id:BUTTONS){Button button=dialog.getButton(id);if(button==null||button.getVisibility()!=View.VISIBLE)continue;nativeContent=true;if(!(button.getBackground() instanceof BlackIceTheme.CompactSurface)){BlackIceTheme.styleControl(button,button.isSelected());button.setAllCaps(false);}}
    ListView list=dialog.getListView();
    if(list!=null){nativeContent=true;for(int i=0;i<list.getChildCount();i++){View child=list.getChildAt(i);if(child instanceof TextView&&!(child.getBackground() instanceof BlackIceTheme.CompactSurface)){TextView row=(TextView)child;BlackIceTheme.styleControl(row,row.isSelected());}}}
    if(nativeContent&&!windowStyled){windowStyled=true;window.setBackgroundDrawable(BlackIceTheme.surface(decor.getResources().getDisplayMetrics().density,false));}
    return true;
   };
   @Override public void onViewAttachedToWindow(View view){view.getViewTreeObserver().addOnPreDrawListener(paint);}
   @Override public void onViewDetachedFromWindow(View view){if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(paint);}
  });
 }
}
