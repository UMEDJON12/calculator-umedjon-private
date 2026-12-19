package tj.umedjon.calculator;

import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.IntSupplier;

/** Modes: 0 standard, 1 hover entry, 2 lift inside. Focus changes never type. */
public final class LiftToTypeListener implements View.OnHoverListener {
    private final IntSupplier mode;
    private View active;
    private boolean wasClickable;
    private int activeMode;

    public LiftToTypeListener(IntSupplier mode) { this.mode=mode; }

    public void cancel() {
        if(active!=null) { active.setClickable(wasClickable); active=null; }
    }

    @Override public boolean onHover(View view, MotionEvent event) {
        int selected=mode.getAsInt();
        if(selected==0 || !view.isEnabled()
                || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            cancel(); return false;
        }
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_HOVER_ENTER) {
            cancel(); active=view; activeMode=selected; wasClickable=view.isClickable();
            // Retain native hover announcements while preventing double-tap during exploration.
            view.setClickable(false);
            if(selected==1)view.performClick();
        }
        boolean activate=selected==2 && activeMode==selected && action==MotionEvent.ACTION_HOVER_EXIT && active==view
                && event.getX()>=0 && event.getY()>=0
                && event.getX()<view.getWidth() && event.getY()<view.getHeight();
        view.onHoverEvent(event);
        if(action==MotionEvent.ACTION_HOVER_EXIT) {
            cancel();
            if(activate) view.performClick();
        }
        return true;
    }
}
