package tj.umedjon.calculator;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.ScrollView;

/** Recognizes gestures that begin in the area above the keys: down clears, up opens voice input. */
final class ClearSwipeScrollView extends ScrollView {
    private final AccessibilityManager accessibility;
    private final float minDrop;
    private final Runnable clear;
    private final Runnable voice;
    private final Finger first = new Finger();
    private final Finger second = new Finger();
    private View area;
    private View hint;
    private boolean trackingTouch;
    private boolean trackingHover;
    private boolean rejected;

    ClearSwipeScrollView(Context context, Runnable clear, Runnable voice) {
        super(context);
        this.clear = clear;
        this.voice = voice;
        accessibility = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        minDrop = 42 * getResources().getDisplayMetrics().density;
    }

    void setClearArea(View area, View hint) {
        this.area = area;
        this.hint = hint;
    }

    private boolean begin(MotionEvent event, View target) {
        if (event.getPointerCount() != 1 || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                || !inside(target, event.getRawX(), event.getRawY())) {
            return false;
        }
        first.begin(event, 0);
        second.id = -1;
        rejected = false;
        return true;
    }

    private static boolean inside(View target, float rawX, float rawY) {
        Rect visible = new Rect();
        if (target == null || !target.getLocalVisibleRect(visible)) {
            return false;
        }
        int[] location = new int[2];
        target.getLocationOnScreen(location);
        float x = rawX - location[0];
        float y = rawY - location[1];
        return x >= visible.left && x < visible.right && y >= visible.top && y < visible.bottom;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            trackingHover = false;
            trackingTouch = begin(event, area);
        }
        if (!trackingTouch) {
            return super.dispatchTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            trackingTouch = false;
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            int index = event.getActionIndex();
            if (event.getPointerCount() != 2 || second.id != -1
                    || !inside(area, rawX(event, index), rawY(event, index))) {
                rejected = true;
            } else {
                second.begin(event, index);
            }
        }
        first.update(event);
        second.update(event);
        if (action == MotionEvent.ACTION_UP) {
            trackingTouch = false;
            if (!rejected && first.swipedDown(minDrop)
                    && (second.id == -1 || second.swipedDown(minDrop))) {
                clear.run();
            } else if (!rejected && first.swipedUp(minDrop)
                    && (second.id == -1 || second.swipedUp(minDrop))) {
                voice.run();
            }
        }
        return true;
    }

    @Override protected boolean dispatchHoverEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_ENTER) {
            trackingHover = !trackingTouch && accessibility != null
                    && accessibility.isTouchExplorationEnabled() && begin(event, hint);
            // Let the hint itself receive accessibility focus.
            return super.dispatchHoverEvent(event) || trackingHover;
        }
        if (!trackingHover) {
            return super.dispatchHoverEvent(event);
        }
        first.update(event);
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            trackingHover = false;
            super.dispatchHoverEvent(event);
            if (first.swipedDown(minDrop)) {
                clear.run();
            } else if (first.swipedUp(minDrop)) {
                voice.run();
            }
        }
        // Do not pass this sequence into digit views when lift-to-type is enabled.
        return true;
    }

    private static float rawX(MotionEvent event, int index) {
        if (Build.VERSION.SDK_INT >= 29) {
            return event.getRawX(index);
        }
        return event.getRawX() + event.getX(index) - event.getX();
    }

    private static float rawY(MotionEvent event, int index) {
        if (Build.VERSION.SDK_INT >= 29) {
            return event.getRawY(index);
        }
        return event.getRawY() + event.getY(index) - event.getY();
    }

    private static final class Finger {
        int id = -1;
        float startX;
        float startY;
        float x;
        float y;

        void begin(MotionEvent event, int index) {
            id = event.getPointerId(index);
            startX = x = rawX(event, index);
            startY = y = rawY(event, index);
        }

        void update(MotionEvent event) {
            if (id == -1) {
                return;
            }
            int index = event.findPointerIndex(id);
            if (index >= 0) {
                x = rawX(event, index);
                y = rawY(event, index);
            }
        }

        boolean swipedDown(float threshold) {
            float drop = y - startY;
            return drop >= threshold && Math.abs(x - startX) <= drop * 0.75f;
        }

        boolean swipedUp(float threshold) {
            float drop = startY - y;
            return drop >= threshold && Math.abs(x - startX) <= drop * 0.75f;
        }
    }
}
