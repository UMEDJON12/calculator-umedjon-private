package tj.umedjon.calculator.tests;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;

/** Native regression tests and a separate actual announcement-event capture. */
public final class AccessibilitySmoke extends Instrumentation {
    private volatile Activity activity;
    private int checks;
    private Bundle arguments;
    @Override public void onCreate(Bundle b){super.onCreate(b);arguments=b;start();}
    @Override public void callActivityOnResume(Activity a){super.callActivityOnResume(a);if("tj.umedjon.calculator".equals(a.getPackageName()))activity=a;}
    private void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private void collect(View v,ArrayList<View> all){all.add(v);if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),all);}}
    private View root(){return activity.getWindow().getDecorView();}
    private View find(View root,String label){ArrayList<View> all=new ArrayList<>();collect(root,all);for(View v:all)if(label.equals(String.valueOf(v.getContentDescription())))return v;for(View v:all)if(v instanceof TextView && label.contentEquals(((TextView)v).getText()))return v;throw new AssertionError("Missing: "+label);}
    private View find(String label){return find(root(),label);}
    private void click(String label){runOnMainSync(()->find(label).performClick());waitForIdleSync();}
    private Object field(String name){try{java.lang.reflect.Field f=activity.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(activity);}catch(Exception e){throw new AssertionError(e);}}
    private void invoke(String name){try{Method m=activity.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new AssertionError(e);}}
    private void mainCheck(Runnable block){final Throwable[] error={null};runOnMainSync(()->{try{block.run();}catch(Throwable t){error[0]=t;}});if(error[0]!=null)throw new AssertionError(error[0]);}
    private void nativeChecks(){
        click("Очистить всё");click("7");click("Плюс");click("7");
        mainCheck(()->{
            check(find("Предварительный результат: 14")!=null,"Preview missing");
            check(((TextView)field("statusView")).getAccessibilityLiveRegion()==View.ACCESSIBILITY_LIVE_REGION_NONE,"Duplicate live-region speech");
            ArrayList<View> all=new ArrayList<>();collect(root(),all);int buttons=0;
            for(View v:all)if(v instanceof Button){buttons++;check(v.isFocusable(),"Unfocusable button");check(v.getContentDescription()!=null,"Unlabelled button");check(v.getMinimumHeight()>=48*activity.getResources().getDisplayMetrics().density,"Small target");}
            check(find("Голосовой ввод")!=null,"Voice button missing");
            check(buttons==22,"Main screen must have only 22 controls, found "+buttons);
            check(find("Настройки")!=null,"Settings button missing");
            ViewGroup heading=(ViewGroup)find("Настройки").getParent();
            check(heading.indexOfChild(find("Настройки"))==heading.getChildCount()-1,"Settings not at right end of header");
            check(find("Плюс").getParent() instanceof ViewGroup,"Operations missing");
            String[] labels={"1","2","3","4","5","6","7","8","9","0"};
            for(int i=1;i<labels.length;i++)check(find(labels[i]).getAccessibilityTraversalAfter()==find(labels[i-1]).getId(),"Digit order changed");
        });
        click("Равно, вычислить результат");mainCheck(()->check(find("Результат: 14")!=null,"7+7 result missing"));
        click("Настройки");
        mainCheck(()->{
            AlertDialog dialog=(AlertDialog)field("settingsDialog");View settings=dialog.getWindow().getDecorView();
            SharedPreferences p=activity.getSharedPreferences("calculator",0);
            CheckBox sound=(CheckBox)find(settings,"Звук кнопок"),vibration=(CheckBox)find(settings,"Вибрация кнопок");
            boolean oldSound=sound.isChecked(),oldVibration=vibration.isChecked();
            sound.setChecked(false);vibration.setChecked(true);
            check(!p.getBoolean("digit_sound",true)&&p.getBoolean("button_vibration",false),"Vibration-only mode failed");
            sound.setChecked(true);vibration.setChecked(false);
            check(p.getBoolean("digit_sound",false)&&!p.getBoolean("button_vibration",true),"Sound-only mode failed");
            sound.setChecked(true);vibration.setChecked(true);check(p.getBoolean("digit_sound",false)&&p.getBoolean("button_vibration",false),"Combined mode failed");
            sound.setChecked(false);vibration.setChecked(false);check(!p.getBoolean("digit_sound",true)&&!p.getBoolean("button_vibration",true),"Silent mode failed");
            sound.setChecked(oldSound);vibration.setChecked(oldVibration);
            String[] names={"Громкость щелчков","Сила вибрации"};String[] keys={"click_volume","vibration_strength"};
            for(int i=0;i<names.length;i++){
                SeekBar slider=(SeekBar)find(settings,names[i]);int old=slider.getProgress();
                AccessibilityNodeInfo node=slider.createAccessibilityNodeInfo();
                check(node.getRangeInfo()!=null,"Slider lacks accessible range");
                Bundle value=new Bundle();value.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,40f);
                check(slider.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),value),"Screen-reader progress action failed");
                check(slider.getProgress()==40 && p.getInt(keys[i],-1)==40,"Slider value not saved");
                find(settings,"Увеличить "+(i==0?"громкость щелчков":"силу вибрации")+" на 10 процентов").performClick();check(slider.getProgress()==50,"Plus level button failed");
                find(settings,"Уменьшить "+(i==0?"громкость щелчков":"силу вибрации")+" на 10 процентов").performClick();check(slider.getProgress()==40,"Minus level button failed");
                slider.setProgress(old);
            }
            for(String heading:new String[]{"Общие","Обновления","Звуки и вибрация","Внешний вид","Управление"})
                check(find(settings,heading)!=null,"Settings group missing: "+heading);
            check(find(settings,"История вычислений")!=null&&find(settings,"Копировать число")!=null,"Actions missing from settings");
            float density=activity.getResources().getDisplayMetrics().density;
            check(find(settings,"История вычислений").getMinimumHeight()>=48*density,"Settings row below the 48dp touch target");
            check(find(settings,"История вычислений").getMinimumHeight()<60*density,"Settings rows should be compact");
            check(find(settings,"Как пользоваться калькулятором")!=null,"Help missing from settings");
            check(find(settings,"Способ ввода клавиш: Как обычно, через скринридер")!=null,"Input preference missing");
            check(find(settings,"Порядок цифр: По возрастанию")!=null,"Layout preference missing");
            dialog.dismiss();
            for(int layout:new int[]{1,0}){
                p.edit().putInt("digit_order",layout).commit();invoke("buildScreen");invoke("updateDisplay");
                String[] expected=layout==1?new String[]{"7","8","9","4","5","6","1","2","3","0"}:new String[]{"1","2","3","4","5","6","7","8","9","0"};
                for(int j=1;j<expected.length;j++)check(find(expected[j]).getAccessibilityTraversalAfter()==find(expected[j-1]).getId(),"Layout traversal failed");
                check(((ViewGroup)find("0").getParent()).indexOfChild(find("0"))==1,"Zero is not centered");
            }
        });
        digitSoundChecks();
    }
    /** 1.0.12: digit sound choice — preview applies nothing, «Применить» saves, «Отмена» keeps the old one. */
    private void digitSoundChecks() {
        final SharedPreferences p=activity.getSharedPreferences("calculator",0);
        p.edit().putInt("digit_sound_sample",0).commit();
        mainCheck(()->invoke("showSettings"));
        waitForIdleSync();
        mainCheck(()->{
            AlertDialog settings=(AlertDialog)field("settingsDialog");
            check(settings!=null&&settings.isShowing(),"Settings dialog missing");
            check(find(settings.getWindow().getDecorView(),"Звук нажатия цифр: Стандартный")!=null,"Digit sound row missing");
            find(settings.getWindow().getDecorView(),"Звук нажатия цифр: Стандартный").performClick();
        });
        waitForIdleSync();
        View dialog=soundDialogView();
        String[] names={"Стандартный","Капля 1","Капля 2","Капля 3","Капля 4"};
        for(String name:names)check(find(dialog,name)!=null,"Variant missing: "+name);
        for(int i=1;i<=4;i++)check(find(dialog,"Прослушать: Капля "+i)!=null,"Preview button missing: Капля "+i);
        check(find(dialog,"Применить")!=null&&find(dialog,"Отмена")!=null,"Confirm and cancel buttons missing");
        check(find(dialog,"Стандартный")!=null&&names.length==5,"Exactly five variants expected");
        final String[] before={""};
        mainCheck(()->before[0]=((TextView)field("numberView")).getText().toString()+"|"+((TextView)field("expressionView")).getText().toString());
        clickIn(dialog,"Прослушать: Капля 1");
        clickIn(dialog,"Прослушать: Капля 1");
        mainCheck(()->{
            String now=((TextView)field("numberView")).getText().toString()+"|"+((TextView)field("expressionView")).getText().toString();
            check(before[0].equals(now),"Preview changed the expression");
            check(p.getInt("digit_sound_sample",0)==0,"Preview changed the stored choice");
        });
        clickIn(dialog,"Капля 2");
        mainCheck(()->check(p.getInt("digit_sound_sample",0)==0,"Choice applied before «Применить»"));
        clickIn(dialog,"Применить");
        mainCheck(()->{
            check(p.getInt("digit_sound_sample",0)==2,"«Применить» did not save the choice");
            check(field("digitSoundDialog")==null,"Dialog field not cleared after applying");
            AlertDialog settings=(AlertDialog)field("settingsDialog");
            check(settings!=null&&settings.isShowing(),"Settings closed by the sound dialog");
            check("Звук нажатия цифр: Капля 2".contentEquals(((TextView)field("digitSoundRow")).getText()),"Settings row did not refresh");
            find(settings.getWindow().getDecorView(),"Звук нажатия цифр: Капля 2").performClick();
        });
        waitForIdleSync();
        View second=soundDialogView();
        clickIn(second,"Капля 3");
        mainCheck(()->check(p.getInt("digit_sound_sample",0)==2,"Candidate changed the stored choice"));
        clickIn(second,"Отмена");
        mainCheck(()->{
            check(p.getInt("digit_sound_sample",0)==2,"«Отмена» changed the stored choice");
            check(field("digitSoundDialog")==null,"Dialog field not cleared after cancel");
            check("Звук нажатия цифр: Капля 2".contentEquals(((TextView)field("digitSoundRow")).getText()),"Row changed after cancel");
            ((AlertDialog)field("settingsDialog")).dismiss();
            p.edit().putInt("digit_sound_sample",0).commit();
        });
        waitForIdleSync();
    }
    private View soundDialogView() {
        final View[] out=new View[1];
        runOnMainSync(()->{
            AlertDialog dialog=(AlertDialog)field("digitSoundDialog");
            check(dialog!=null&&dialog.isShowing(),"Digit sound dialog missing");
            out[0]=dialog.getWindow().getDecorView();
        });
        waitForIdleSync();
        return out[0];
    }
    private void clickIn(final View root,final String label){runOnMainSync(()->find(root,label).performClick());waitForIdleSync();}
    private void announcements() throws Exception {
        UiAutomation automation=getUiAutomation();android.accessibilityservice.AccessibilityServiceInfo service=automation.getServiceInfo();service.eventTypes=AccessibilityEvent.TYPES_ALL_MASK;service.notificationTimeout=0;automation.setServiceInfo(service);
        android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)activity.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        for(int i=0;i<50&&!manager.isEnabled();i++)android.os.SystemClock.sleep(100);
        check(manager.isEnabled(),"Accessibility service not connected");
        automation.executeAndWaitForEvent(()->{click("Очистить всё");click("7");click("Плюс");click("7");},event->event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT && event.getText().contains("Предварительный результат: 14"),15000);
        check(true,"Preview announcement received before equals");
        for(int press=0;press<2;press++){
            automation.executeAndWaitForEvent(()->click("Равно, вычислить результат"),event->event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT && event.getText().contains("Результат: 14"),15000);
            check(true,"Result announcement received");
        }
        final ArrayList<String> events=new ArrayList<>();final long[] cutoff={0};
        automation.setOnAccessibilityEventListener(event->{if(event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT)synchronized(events){if(event.getEventTime()>=cutoff[0])events.add(event.getText().toString());}});
        automation.executeAndWaitForEvent(()->runOnMainSync(()->{find("Очистить всё").performClick();find("2").performClick();find("Плюс").performClick();find("2").performClick();find("2").performClick();}),event->event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT && event.getText().contains("Предварительный результат: 24"),15000);
        check(true,"Rapid multi-digit preview received");
        synchronized(events){check(!events.contains("[Предварительный результат: 4]"),"Intermediate preview interrupted typing");events.clear();}
        automation.executeAndWaitForEvent(()->runOnMainSync(()->{find("Удалить последний символ").performClick();synchronized(events){cutoff[0]=SystemClock.uptimeMillis();events.clear();}find("Равно, вычислить результат").performClick();}),event->event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT && event.getText().contains("Результат: 4"),15000);SystemClock.sleep(1200);
        synchronized(events){for(String text:events)check(!text.startsWith("[Предварительный результат:"),"Stale preview followed equals");}
        mainCheck(()->activity.getSharedPreferences("calculator",0).edit().putBoolean("speak_preview",false).commit());
        synchronized(events){cutoff[0]=SystemClock.uptimeMillis();events.clear();}
        click("Очистить всё");click("2");click("Плюс");click("2");SystemClock.sleep(1200);
        synchronized(events){for(String text:events)check(!text.startsWith("[Предварительный результат:"),"Disabled preview announced");}
        automation.executeAndWaitForEvent(()->click("Равно, вычислить результат"),event->event.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT && event.getText().contains("Результат: 4"),15000);
        check(true,"Equals still announces with preview disabled");
        mainCheck(()->activity.getSharedPreferences("calculator",0).edit().putBoolean("speak_preview",true).commit());
        automation.setOnAccessibilityEventListener(null);
    }
    private void voice(String phrase){mainCheck(()->{try{Method m=activity.getClass().getDeclaredMethod("acceptVoice",String.class);m.setAccessible(true);m.invoke(activity,phrase);}catch(Exception e){throw new AssertionError(e);}});}
    private Intent voiceResult(String phrase){Intent data=new Intent();ArrayList<String> matches=new ArrayList<>();matches.add(phrase);data.putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,matches);return data;}
    private void voiceChecks()throws Exception {
        UiAutomation automation=getUiAutomation();AccessibilityServiceInfo service=automation.getServiceInfo();service.eventTypes=AccessibilityEvent.TYPES_ALL_MASK;service.notificationTimeout=0;automation.setServiceInfo(service);
        AccessibilityManager manager=(AccessibilityManager)activity.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        for(int i=0;i<50&&!manager.isEnabled();i++)SystemClock.sleep(100);
        check(manager.isEnabled(),"Voice announcement service not connected");
        automation.executeAndWaitForEvent(()->voice("двадцать два плюс два равно"),e->e.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT&&e.getText().contains("Результат: 24"),15000);
        mainCheck(()->check(find("Результат: 24")!=null,"Voice equals did not compute"));
        automation.executeAndWaitForEvent(()->voice("ноль запятая ноль пять плюс 0,15"),e->e.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT&&e.getText().contains("Предварительный результат: 0,2"),15000);
        mainCheck(()->check(find("Предварительный результат: 0,2")!=null,"Voice preview missing"));
        voice("два кота плюс два");mainCheck(()->check(find("Предварительный результат: 0,2")!=null,"Invalid phrase changed expression"));
        automation.executeAndWaitForEvent(()->voice("2 2 + 2 ="),e->e.getEventType()==AccessibilityEvent.TYPE_ANNOUNCEMENT&&e.getText().contains("Результат: 24"),15000);
        check(true,"Dictated digits accepted on Android");
    }
    private void swipeChecks() {
        click("Очистить всё");
        click("7");
        click("Плюс");
        click("7");
        mainCheck(()->{
            View area = root().findViewWithTag("clear_swipe_area");
            check(area != null, "Swipe starting area missing");
            ViewGroup page = (ViewGroup) area.getParent();
            View utilityRow = (View) find("Очистить всё").getParent();
            check(page.indexOfChild(utilityRow) == page.indexOfChild(area) + 1,
                    "Swipe area must be immediately above the clear button row");
            area.requestRectangleOnScreen(new android.graphics.Rect(0, 0, area.getWidth(), area.getHeight()), true);
            int[] location = new int[2];
            area.getLocationOnScreen(location);
            float x = location[0] + area.getWidth() / 2f;
            float y = location[1] + area.getHeight() / 2f;
            float density = activity.getResources().getDisplayMetrics().density;
            float distance = 120 * density;
            float shortDistance = 12 * density;
            check(area.getHeight() > 0 && area.isShown(), "Swipe area not laid out");
            swipe(x, y, x, y, MotionEvent.ACTION_UP);
            check(find("Предварительный результат: 14") != null, "Tap cleared expression");
            swipe(x, y, x, y + shortDistance, MotionEvent.ACTION_UP);
            check(find("Предварительный результат: 14") != null, "Short motion cleared expression");
            swipe(x, y, x + distance, y + shortDistance, MotionEvent.ACTION_UP);
            check(find("Предварительный результат: 14") != null, "Horizontal swipe cleared expression");
            swipe(x, y, x, y + distance, MotionEvent.ACTION_CANCEL);
            check(find("Предварительный результат: 14") != null, "Cancelled swipe cleared expression");
            float outsideY = location[1] + area.getHeight() + 4 * density;
            swipe(x, outsideY, x, outsideY + distance, MotionEvent.ACTION_UP);
            check(find("Предварительный результат: 14") != null, "Swipe outside area cleared expression");
            Instrumentation.ActivityMonitor voiceMonitor = addMonitor(new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                    new Instrumentation.ActivityResult(Activity.RESULT_OK, voiceResult("пять минус три равно")), true);
            swipe(x, y, x, y - distance, MotionEvent.ACTION_UP);
            check(voiceMonitor.getHits() == 1, "Upward swipe did not request voice input");
            swipe(x, y, x, y + distance, MotionEvent.ACTION_UP);
            check(find("Число: 0") != null, "Swipe did not clear expression");
            check(find("Очищено. Число: 0") != null, "Swipe did not use clear feedback");
            View hint = root().findViewWithTag("clear_swipe_hint");
            check(hint != null && hint.isFocusable(), "Gesture hint must have accessibility focus");
            find("7").performClick();
            long down = SystemClock.uptimeMillis();
            float spacing = 24 * density;
            pointer(down, MotionEvent.ACTION_DOWN, x, y);
            twoPointers(down, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    x, y, x + spacing, y);
            twoPointers(down, MotionEvent.ACTION_MOVE, x, y + distance, x + spacing, y + distance);
            twoPointers(down, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    x, y + distance, x + spacing, y + distance);
            check(find("Число: 7") != null, "Two-finger swipe cleared before the last finger was lifted");
            pointer(down, MotionEvent.ACTION_UP, x, y + distance);
            check(find("Число: 0") != null, "Two-finger swipe did not clear");
        });
        waitForIdleSync();
        check(find("Результат: 2") != null, "Upward swipe did not apply voice result");
        click("8");
        click("Очистить всё");
        mainCheck(()->check(find("Число: 0") != null, "Clear button stopped working"));
        for (int attempt = 0; attempt < 50 && !Boolean.TRUE.equals(field("clearSoundLoaded")); attempt++) {
            SystemClock.sleep(100);
            waitForIdleSync();
        }
        mainCheck(()->check(Boolean.TRUE.equals(field("clearSoundReady")), "Clear sound did not load"));
    }
    private void swipe(float x, float y, float endX, float endY, int terminalAction) {
        long down = SystemClock.uptimeMillis();
        pointer(down, MotionEvent.ACTION_DOWN, x, y);
        pointer(down, MotionEvent.ACTION_MOVE, (x + endX) / 2, (y + endY) / 2);
        pointer(down, terminalAction, endX, endY);
    }
    private void hoverChecks() throws Exception {
        UiAutomation automation = getUiAutomation();
        AccessibilityServiceInfo info = automation.getServiceInfo();
        int previousFlags = info.flags;
        info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
        automation.setServiceInfo(info);
        try {
            AccessibilityManager manager = activity.getSystemService(AccessibilityManager.class);
            for (int i = 0; i < 50 && !manager.isTouchExplorationEnabled(); i++) {
                SystemClock.sleep(100);
            }
            check(manager.isTouchExplorationEnabled(), "Test service cannot enable touch exploration");
            click("Очистить всё");
            click("7");
            SharedPreferences prefs = activity.getSharedPreferences("calculator", 0);
            int oldMode = prefs.getInt("input_mode", 0);
            prefs.edit().putInt("input_mode", 1).commit();
            try {
                mainCheck(()->{
                    View strip = root().findViewWithTag("clear_swipe_hint");
                    int[] location = new int[2];
                    strip.getLocationOnScreen(location);
                    float x = location[0] + strip.getWidth() / 2f;
                    float y = location[1] + strip.getHeight() / 2f;
                    float distance = 120 * activity.getResources().getDisplayMetrics().density;
                    long down = SystemClock.uptimeMillis();
                    pointer(down, MotionEvent.ACTION_HOVER_ENTER, x, y);
                    pointer(down, MotionEvent.ACTION_HOVER_MOVE, x, y + distance);
                    check(find("Число: 7") != null, "Exploration swipe typed before clearing");
                    pointer(down, MotionEvent.ACTION_HOVER_EXIT, x, y + distance);
                    check(find("Число: 0") != null, "Exploration swipe did not clear");
                    Instrumentation.ActivityMonitor hoverVoice = addMonitor(new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                            new Instrumentation.ActivityResult(Activity.RESULT_OK, voiceResult("восемь")), true);
                    long upStart = SystemClock.uptimeMillis();
                    pointer(upStart, MotionEvent.ACTION_HOVER_ENTER, x, y);
                    pointer(upStart, MotionEvent.ACTION_HOVER_MOVE, x, y - distance);
                    check(find("Число: 0") != null, "Exploration upward swipe typed before voice");
                    pointer(upStart, MotionEvent.ACTION_HOVER_EXIT, x, y - distance);
                    check(hoverVoice.getHits() == 1, "Exploration upward swipe did not request voice input");
                });
            } finally {
                prefs.edit().putInt("input_mode", oldMode).commit();
            }
            waitForIdleSync();
            check(find("Введено голосом: 8") != null, "Exploration upward swipe did not apply voice result");
        } finally {
            info.flags = previousFlags;
            automation.setServiceInfo(info);
        }
    }
    private void pointer(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        dispatchPointer(event);
    }
    private void twoPointers(long down, int action, float x1, float y1, float x2, float y2) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int index = 0; index < 2; index++) {
            properties[index] = new MotionEvent.PointerProperties();
            properties[index].id = index;
            properties[index].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[index] = new MotionEvent.PointerCoords();
            coords[index].x = index == 0 ? x1 : x2;
            coords[index].y = index == 0 ? y1 : y2;
        }
        dispatchPointer(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 2,
                properties, coords, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0));
    }
    private void dispatchPointer(MotionEvent event) {
        int action = event.getActionMasked();
        int[] window = new int[2];
        root().getLocationOnScreen(window);
        event.offsetLocation(-window[0], -window[1]);
        try {
            if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE
                    || action == MotionEvent.ACTION_HOVER_EXIT) {
                activity.dispatchGenericMotionEvent(event);
            } else {
                activity.dispatchTouchEvent(event);
            }
        } finally {
            event.recycle();
        }
    }
    @Override public void onStart(){Bundle out=new Bundle();try{
        getTargetContext().getSharedPreferences("calculator",0).edit().putBoolean("updates_auto_check",false).putBoolean("speak_preview",true).commit();
        Intent i=new Intent();i.setClassName("tj.umedjon.calculator","tj.umedjon.calculator.MainActivity");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);Activity launched=startActivitySync(i);if(activity==null)activity=launched;waitForIdleSync();
        String phase=arguments==null?null:arguments.getString("phase");
        if(phase==null || "native".equals(phase))nativeChecks();
        if(phase==null || "announcements".equals(phase))announcements();
        if(phase==null || "swipe".equals(phase))swipeChecks();
        if("hover".equals(phase))hoverChecks();
        if("voice".equals(phase))voiceChecks();
        out.putString("stream","PASS: "+checks+" checks; phase="+phase+"\n");finish(Activity.RESULT_OK,out);
    }catch(Throwable t){out.putString("stream","FAIL after "+checks+" checks: "+t+"\n");finish(Activity.RESULT_CANCELED,out);}}
}
