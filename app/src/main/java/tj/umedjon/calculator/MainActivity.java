package tj.umedjon.calculator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.speech.RecognizerIntent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Vibrator;
import android.os.VibrationEffect;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.FrameLayout;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;

/** Native Android widgets provide semantics to Jieshuo, TalkMan, TalkBack and keyboards. */
public final class MainActivity extends Activity {
    private final CalculatorEngine engine=new CalculatorEngine();
    private final ArrayList<HistoryEntry> history=new ArrayList<>();
    private final ArrayList<View> readingOrder=new ArrayList<>();
    private SharedPreferences prefs;
    private SoundPool clickPool;
    private int clickSound;
    private int clearSound;
    private int clearSoundStream;
    private boolean clearSoundReady;
    private boolean clearSoundLoaded;
    private boolean clearSoundPending;
    private final int[] keySounds=new int[KeySound.Kind.values().length];
    private final boolean[] keySoundsReady=new boolean[KeySound.Kind.values().length];
    /** Drop recordings for the digit keys; index 0 is the original click, 1..4 are Капля 1..4. */
    private static final int[] DROP_RESOURCES={R.raw.drop_1,R.raw.drop_2,R.raw.drop_3,R.raw.drop_4};
    private final int[] dropSamples=new int[DROP_RESOURCES.length];
    private final boolean[] dropReady=new boolean[DROP_RESOURCES.length];
    private int dropStream;
    private int previewStream;
    private AlertDialog digitSoundDialog;
    private TextView digitSoundRow;
    private static final String DIGIT_SOUND_PREF="digit_sound_sample";
    private Runnable pendingAnnouncement;
    private Runnable pendingPreview;
    private boolean resumed;
    private String pendingVoice;
    private AppUpdates updates;
    private static final int VOICE_INPUT=2001;
    private AlertDialog settingsDialog;
    private ScrollView settingsScroll;
    private int settingsScrollY;
    private boolean reopenSettingsAfterRecreate;
    private Runnable pendingStatusReset;
    private boolean clickReady;
    private final ArrayList<LiftToTypeListener> digitHoverListeners=new ArrayList<>();
    private TextView expressionView, numberView, previewView, statusView;
    private boolean dark;
    private int background, surface, foreground, muted, key, action, accent, accentText, border, operator;
    private String status="";
    private static final String[] THEMES={"Как на телефоне", "Светлая", "Тёмная", "Тёмная с оранжевым"};
    private static final String[] INPUT_MODES={"Как обычно, через скринридер","При касании клавиши","При отрыве пальца"};
    private static final String[] DIGIT_ORDERS={"По возрастанию: 1–2–3, 4–5–6, 7–8–9","Как в обычном калькуляторе: 7–8–9, 4–5–6, 1–2–3"};

    @Override protected void attachBaseContext(Context base) {
        int theme=base.getSharedPreferences("calculator",MODE_PRIVATE).getInt("theme",0);
        if (theme==1 || theme==2 || theme==3) {
            Configuration c=new Configuration(base.getResources().getConfiguration());
            c.uiMode=(c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | (theme>=2?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
            base=base.createConfigurationContext(c);
        }
        super.attachBaseContext(base);
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=getSharedPreferences("calculator",MODE_PRIVATE);
        clickPool=new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        clickPool.setOnLoadCompleteListener((pool,sample,result)->{
            if(sample==clickSound)clickReady=result==0;
            for(int i=0;i<keySounds.length;i++) if(sample==keySounds[i]) keySoundsReady[i]=result==0;
            for(int i=0;i<dropSamples.length;i++) if(sample==dropSamples[i]) dropReady[i]=result==0;
            if (sample == clearSound) {
                clearSoundLoaded = true;
                clearSoundReady = result == 0;
                if (clearSoundPending) {
                    clearSoundPending = false;
                    float volume = clickVolume() / 100f;
                    if (canPlayButtonSound(volume)) {
                        playClearFeedback(volume);
                    }
                }
            }
        });
        clickSound=clickPool.load(this,R.raw.digit_click,1);
        clearSound=clickPool.load(this,R.raw.clear_confirmation,1);
        for(KeySound.Kind kind:KeySound.Kind.values()){
            int resource=soundResource(kind);
            if(resource!=0) keySounds[kind.ordinal()]=clickPool.load(this,resource,1);
        }
        for(int i=0;i<DROP_RESOURCES.length;i++) dropSamples[i]=clickPool.load(this,DROP_RESOURCES[i],1);
        clearSoundLoaded = clearSound == 0;
        engine.restore(saved!=null?saved.getString("engine"):prefs.getString("engine",null));
        if (saved!=null) status=saved.getString("status","");
        if (saved!=null) pendingVoice=saved.getString("pending_voice");
        if (saved!=null) settingsScrollY=saved.getInt("settings_scroll",0);
        if (saved!=null) reopenSettingsAfterRecreate=saved.getBoolean("reopen_settings",false);
        readHistory();
        dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        palette();
        // The orange theme needs the AOSP accent/window background overridden at runtime.
        if (prefs.getInt("theme",0)==3) getTheme().applyStyle(R.style.CalcAccentOrange,true);
        buildScreen(); updateDisplay();
        updates=new AppUpdates(this);
        if (reopenSettingsAfterRecreate){reopenSettingsAfterRecreate=false;showSettings();}
    }
    private void palette() {
        if (prefs.getInt("theme",0)==3) {
            // Near-black canvas, dark-grey keys, white digits, orange only for actions.
            background=color("#0B0B0C");
            surface=color("#17181A");
            foreground=color("#F5F5F5");
            muted=color("#B8B8B8");
            key=color("#2C2C2E");
            action=color("#2C2C2E");
            accent=color("#FF9F0A");
            accentText=color("#201305");
            border=color("#46464A");
            operator=accent;
            return;
        }
        background=color(dark?"#101A17":"#F4F7F5");
        surface=color(dark?"#1B2A24":"#FFFFFF");
        foreground=color(dark?"#EDF7F1":"#142A22");
        muted=color(dark?"#BCCEC3":"#4F655B");
        key=color(dark?"#24382E":"#FFFFFF");
        action=color(dark?"#314C3E":"#DDEBE3");
        accent=color(dark?"#95E6CA":"#006B5B");
        accentText=color(dark?"#063C2E":"#FFFFFF");
        border=color(dark?"#4F6C5C":"#C2D5C9"); // clearer key edges in both variants
        operator=foreground;
    }
    private int color(String c) { return Color.parseColor(c); }
    private int dp(float v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int fill,int radius,boolean stroke) {
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));
        if(stroke)d.setStroke(dp(1),border);return d;
    }
    private LinearLayout vertical() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return l; }
    private LinearLayout row() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return l; }
    private TextView text(String value,int size,int tint,boolean accessible) {
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(tint);
        t.setIncludeFontPadding(false);t.setImportantForAccessibility(accessible?View.IMPORTANT_FOR_ACCESSIBILITY_YES:View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(accessible){t.setFocusable(true);register(t);}return t;
    }
    private void register(View v) { v.setId(View.generateViewId());readingOrder.add(v); }
    private Button button(String value,String label,int fill,int tint,int size,View.OnClickListener click) {
        Button b=new Button(this);b.setText(value);b.setContentDescription(label);b.setTextSize(size);b.setAllCaps(false);
        b.setTextColor(tint);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(56));b.setMinimumHeight(dp(56));
        b.setPadding(dp(5),dp(10),dp(5),dp(10));b.setGravity(Gravity.CENTER);
        int ripple=prefs.getInt("theme",0)==3?0x40FF9F0A:(dark?0x30FFFFFF:0x18006B5B);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),shape(fill,18,true),null));
        b.setSoundEffectsEnabled(false);b.setHapticFeedbackEnabled(false);b.setOnClickListener(click);register(b);return b;
    }
    private void addWeighted(LinearLayout row,View v) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f);
        p.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(v,p);
    }
    /** Calculator keys share the selected touch mode; only the top service buttons stay standard. */
    private Button modeButton(String value,String label,int fill,int tint,int size,View.OnClickListener click) {
        Button b=button(value,label,fill,tint,size,click);
        AccessibilityManager manager=(AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
        LiftToTypeListener listener=new LiftToTypeListener(()->manager!=null && manager.isEnabled()
                && manager.isTouchExplorationEnabled()?inputMode():0);
        b.setOnHoverListener(listener);digitHoverListeners.add(listener);return b;
    }
    private Button digitButton(String digit) {
        return modeButton(digit,digit,key,foreground,27,v->perform(digit));
    }
    private int clickVolume(){return Math.max(0,Math.min(100,prefs.getInt("click_volume",100)));}
    private int vibrationStrength(){return Math.max(0,Math.min(100,prefs.getInt("vibration_strength",60)));}
    private int soundResource(KeySound.Kind kind) {
        switch (kind) {
            case COMMA: return R.raw.sound_comma;
            case PLUS: return R.raw.sound_plus;
            case MINUS: return R.raw.sound_minus;
            case MULTIPLY: return R.raw.sound_multiply;
            case DIVIDE: return R.raw.sound_divide;
            case EQUALS: return R.raw.sound_equals;
            case PERCENT: case SIGN: return R.raw.sound_quiet;
            case DELETE: return R.raw.sound_delete;
            default: return 0;
        }
    }

    private void playKeyFeedback(String key, float volume) {
        KeySound.Kind kind=KeySound.forKey(key);
        // Digits alone follow the selected digit sound; it ignores distinct_sounds on purpose.
        if (kind==KeySound.Kind.DIGIT) { playDigitFeedback(volume); return; }
        int index=kind.ordinal();
        if (prefs.getBoolean("distinct_sounds",true) && keySoundsReady[index]) {
            clickPool.play(keySounds[index],volume,volume,1,0,1f);
        } else if (clickReady) {
            clickPool.play(clickSound,volume,volume,1,0,1f);
        }
    }

    private int digitSoundIndex() { return DigitSound.normalize(prefs.getInt(DIGIT_SOUND_PREF,0)); }

    /** Digits 0-9 only. The selected drop restarts instead of queueing, so fast typing stays responsive. */
    private void playDigitFeedback(float volume) {
        int choice=digitSoundIndex();
        if (DigitSound.isDrop(choice)) {
            int drop=DigitSound.dropNumber(choice)-1;
            if (dropReady[drop] && dropSamples[drop]!=0) {
                if (dropStream!=0) clickPool.stop(dropStream);
                dropStream=clickPool.play(dropSamples[drop],volume,volume,1,0,1f);
                if (dropStream!=0) return;
            }
        }
        // Standard choice, sample still loading or playback refused: the original click, as before.
        if (clickReady) clickPool.play(clickSound,volume,volume,1,0,1f);
    }

    /** Preview in the settings dialog: plays a variant only, never touching the engine or the keys. */
    private void previewDigitSound(int choice) {
        float volume=clickVolume()/100f;
        if (!canPlayButtonSound(volume)) {
            announce(prefs.getBoolean("digit_sound",true)
                    ? "Звук не воспроизводится: громкость щелчков нулевая или телефон в беззвучном режиме."
                    : "Звук кнопок выключен. Включите флажок «Звук кнопок», чтобы прослушать варианты.");
            return;
        }
        int sample=choice==0?clickSound:dropSamples[DigitSound.dropNumber(choice)-1];
        boolean ready=choice==0?clickReady:dropReady[DigitSound.dropNumber(choice)-1];
        if (sample==0 || !ready) { announce("Звук ещё загружается. Повторите прослушивание."); return; }
        if (previewStream!=0) { clickPool.stop(previewStream); previewStream=0; }
        previewStream=clickPool.play(sample,volume,volume,1,0,1f);
        if (previewStream==0 && clickReady && sample!=clickSound) previewStream=clickPool.play(clickSound,volume,volume,1,0,1f);
    }

    private void refreshDigitSoundRow() {
        if (digitSoundRow!=null) {
            String title="Звук нажатия цифр: "+DigitSound.name(digitSoundIndex());
            digitSoundRow.setText(title);
            digitSoundRow.setContentDescription(title);
        }
    }

    private void buttonFeedback() {
        float volume = clickVolume() / 100f;
        if (canPlayButtonSound(volume) && clickReady) {
            clickPool.play(clickSound, volume, volume, 1, 0, 1f);
        }
        vibrateFeedback();
    }
    private boolean canPlayButtonSound(float volume) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        return prefs.getBoolean("digit_sound", true) && volume > 0 && clickPool != null
                && audio != null && audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL
                && audio.getStreamVolume(AudioManager.STREAM_SYSTEM) > 0;
    }

    private void playClearFeedback(float volume) {
        if (clearSoundReady) {
            if (clearSoundStream != 0) clickPool.stop(clearSoundStream);
            clearSoundStream = clickPool.play(clearSound, volume, volume, 2, 0, 1f);
        } else if (clickReady) {
            clickPool.play(clickSound, volume, volume, 1, 0, 1f);
        }
    }

    private void buttonFeedback(String key) {
        float volume = clickVolume() / 100f;
        if (canPlayButtonSound(volume)) {
            if ("clear".equals(key)) {
                if (clearSoundLoaded) {
                    playClearFeedback(volume);
                } else {
                    clearSoundPending = true;
                }
            } else {
                playKeyFeedback(key, volume);
            }
        }
        vibrateFeedback();
    }

    private void vibrateFeedback() {
        Vibrator vibrator=(Vibrator)getSystemService(VIBRATOR_SERVICE);
        int strength=vibrationStrength();
        if(prefs.getBoolean("button_vibration",false) && strength>0 && vibrator!=null && vibrator.hasVibrator()) {
            try {
                if(Build.VERSION.SDK_INT>=26 && vibrator.hasAmplitudeControl())
                    vibrator.vibrate(VibrationEffect.createOneShot(35,Math.max(1,Math.round(255f*strength/100f))));
                else if(Build.VERSION.SDK_INT>=26)
                    vibrator.vibrate(VibrationEffect.createOneShot(8+strength/2,VibrationEffect.DEFAULT_AMPLITUDE));
                else vibrator.vibrate(8+strength/2);
            } catch(SecurityException ignored) { /* No crash if vibration is denied by firmware. */ }
        }
    }
    private void buildScreen() {
        for(LiftToTypeListener listener:digitHoverListeners)listener.cancel();
        digitHoverListeners.clear();
        readingOrder.clear();
        getWindow().setStatusBarColor(background);getWindow().setNavigationBarColor(background);
        int flags=dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if(Build.VERSION.SDK_INT>=26 && !dark)flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        ClearSwipeScrollView scroll=new ClearSwipeScrollView(this,()->perform("clear"),()->startVoiceInput());
        scroll.setBackgroundColor(background);scroll.setFillViewport(true);
        scroll.setClipToPadding(false);scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout wrapper=vertical();wrapper.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        LinearLayout page=vertical();page.setPadding(dp(16),dp(12),dp(16),dp(16));
        int width=Math.min(getResources().getDisplayMetrics().widthPixels,dp(600));
        wrapper.addView(page,new LinearLayout.LayoutParams(width,LinearLayout.LayoutParams.MATCH_PARENT));
        scroll.addView(wrapper,new ScrollView.LayoutParams(-1,-2));setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController controller=getWindow().getInsetsController();
            if(controller!=null){int appearance=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;controller.setSystemBarsAppearance(dark?0:appearance,appearance);}
        }
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            int left,top,right,bottom;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());left=i.left;top=i.top;right=i.right;bottom=i.bottom;}
            else{left=insets.getSystemWindowInsetLeft();top=insets.getSystemWindowInsetTop();right=insets.getSystemWindowInsetRight();bottom=insets.getSystemWindowInsetBottom();}
            // API 30+ uses explicit edge-to-edge; earlier windows already exclude bars.
            if(Build.VERSION.SDK_INT>=30){v.setPadding(left,top,right,bottom);page.getLayoutParams().width=Math.min(getResources().getDisplayMetrics().widthPixels-left-right,dp(600));}
            return insets;
        });scroll.requestApplyInsets();

        LinearLayout heading=row();
        TextView title=text("Калькулятор",26,foreground,true);title.setTypeface(Typeface.create("sans-serif-medium",0));
        title.setContentDescription("Калькулятор UMEDJON");if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        title.setPadding(dp(5),dp(3),0,dp(8));heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button voice=button("🎤","Голосовой ввод",action,foreground,24,v->startVoiceInput());
        Button settings=button("⚙","Настройки",action,foreground,26,v->showSettings());
        for(Button b:new Button[]{voice,settings}){b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));heading.addView(b,new LinearLayout.LayoutParams(dp(56),-2));}page.addView(heading);

        LinearLayout card=vertical();card.setBackground(shape(surface,24,true));card.setPadding(dp(18),dp(16),dp(18),dp(14));
        card.setElevation(dp(3));
        LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(-1,-2);cardParams.setMargins(dp(4),dp(8),dp(4),dp(8));page.addView(card,cardParams);
        expressionView=text("",17,muted,true);expressionView.setGravity(Gravity.END);expressionView.setTextDirection(View.TEXT_DIRECTION_LTR);
        expressionView.setMaxLines(2);expressionView.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(expressionView);
        numberView=text("0",42,foreground,true);numberView.setTypeface(Typeface.create("sans-serif-medium",0));numberView.setGravity(Gravity.END);
        numberView.setTextDirection(View.TEXT_DIRECTION_LTR);numberView.setPadding(0,dp(8),0,dp(8));numberView.setMaxLines(1);card.addView(numberView);
        previewView=text("",17,muted,true);previewView.setPadding(0,dp(4),0,0);previewView.setMaxLines(2);
        previewView.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(previewView);
        // Explicit announcement events are dispatched after button events.
        // Disable live-region speech here to avoid duplicate result announcements.
        statusView=text(status,14,muted,true);statusView.setPadding(dp(6),dp(2),dp(6),dp(4));statusView.setMinHeight(0);statusView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);page.addView(statusView);
        FrameLayout clearArea = new FrameLayout(this);
        clearArea.setTag("clear_swipe_area");
        clearArea.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView clearHint = text("Вниз — очистка, вверх — голосовой ввод", 14, muted, true);
        clearHint.setTag("clear_swipe_hint");
        clearHint.setContentDescription("Область очистки и голосового ввода. Проведите двумя пальцами сверху вниз для очистки или снизу вверх для голосового ввода");
        clearHint.setGravity(Gravity.CENTER);
        clearHint.setMinHeight(dp(48));
        clearArea.addView(clearHint, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        page.addView(clearArea, new LinearLayout.LayoutParams(-1, dp(64), 1f));
        scroll.setClearArea(clearArea, clearHint);

        LinearLayout utility=row();
        for(View v:new View[]{
            button("AC","Очистить всё",action,operator,19,v1->perform("clear")),
            button("⌫","Удалить последний символ",action,operator,23,v1->perform("delete")),
            modeButton("%","Процент",action,operator,23,v1->perform("percent")),
            modeButton("±","Сменить знак числа",action,operator,23,v1->perform("sign"))}){v.setMinimumHeight(dp(62));addWeighted(utility,v);}
        page.addView(utility);
        for(int r=0;r<3;r++){
            LinearLayout digits=row();
            for(int c=1;c<=3;c++){final String d=Integer.toString((prefs.getInt("digit_order",0)==1?2-r:r)*3+c);Button b=digitButton(d);b.setMinHeight(dp(62));b.setMinimumHeight(dp(62));addWeighted(digits,b);}
            page.addView(digits);
        }
        LinearLayout zero=row();
        // Register 0 first to preserve the screen-reader sequence 1...9,0.
        Button zeroButton=digitButton("0");
        Button decimalButton=modeButton(",","Десятичная запятая",key,foreground,27,v->perform("decimal"));
        Button equalsButton=modeButton("=","Равно, вычислить результат",accent,accentText,29,v->perform("equals"));
        for(View v:new View[]{decimalButton,zeroButton,equalsButton})v.setMinimumHeight(dp(62));
        addWeighted(zero,decimalButton);
        addWeighted(zero,zeroButton);
        addWeighted(zero,equalsButton);page.addView(zero);
        LinearLayout operations=row();
        String[] symbols={"+","−","×","÷"};String[] labels={"Плюс","Минус","Умножить","Разделить"};
        for(int i=0;i<symbols.length;i++){final String op=symbols[i];Button b=modeButton(op,labels[i],action,operator,27,v->perform(op));b.setMinHeight(dp(62));b.setMinimumHeight(dp(62));addWeighted(operations,b);}page.addView(operations);
        for(int i=0;i<readingOrder.size();i++){
            View current=readingOrder.get(i);
            if(i>0){current.setAccessibilityTraversalAfter(readingOrder.get(i-1).getId());current.setNextFocusUpId(readingOrder.get(i-1).getId());}
            if(i+1<readingOrder.size()){current.setNextFocusForwardId(readingOrder.get(i+1).getId());current.setNextFocusDownId(readingOrder.get(i+1).getId());}
        }
    }
    private String spoken(String s) { return s.replace("−"," минус ").replace("-"," минус ").replace("+"," плюс ").replace("×"," умножить на ").replace("÷"," разделить на ").replace("%"," процентов").replace("="," равно"); }
    private void updateDisplay() {
        // Empty state: expression, number and preview would all read "0"/"—".
        // The lines keep their space (no layout jump) but stay out of sight and
        // out of the screen-reader traversal; the number still announces "Число: 0".
        boolean empty=!engine.isFinished() && "0".equals(engine.expression());
        expressionView.setText(engine.expression());expressionView.setContentDescription("Выражение: "+spoken(engine.expression()));
        expressionView.setVisibility(empty?View.INVISIBLE:View.VISIBLE);
        numberView.setText(engine.display());numberView.setContentDescription((engine.isFinished()?"Результат: ":"Число: ")+spoken(engine.display()));
        // Long results shrink step by step instead of being cut off.
        int length=engine.display().length();
        numberView.setTextSize(length<=10?42f:length<=13?36f:length<=17?30f:26f);
        String preview=engine.preview();
        String previewText=preview==null?"Предварительный результат: —":"Предварительный результат: "+preview.replace('.',',');
        previewView.setText(previewText);previewView.setContentDescription(preview==null?"Предварительный результат недоступен. Завершите или исправьте выражение":spoken(previewText));
        previewView.setVisibility(empty?View.INVISIBLE:View.VISIBLE);
    }
    private void feedback(String message) {
        status=message;statusView.setText(message);
        announce(message);
        scheduleStatusReset();
    }
    /** Temporary messages ("Голосовой ввод отменён" …) return to the neutral empty state. */
    private void scheduleStatusReset() {
        cancelStatusReset();
        View decor=getWindow().getDecorView();
        pendingStatusReset=()->{pendingStatusReset=null;status="";if(statusView!=null)statusView.setText("");};
        decor.postDelayed(pendingStatusReset,4000);
    }
    private void cancelStatusReset() {
        if(pendingStatusReset!=null){getWindow().getDecorView().removeCallbacks(pendingStatusReset);pendingStatusReset=null;}
    }
    private void cancelPreview() {
        if(pendingPreview!=null){statusView.removeCallbacks(pendingPreview);pendingPreview=null;}
    }
    private void schedulePreview() {
        cancelPreview();
        String result=engine.preview(), expression=engine.expression();
        if(!prefs.getBoolean("speak_preview",true)||engine.isFinished()||result==null
                ||expression.endsWith(",")||!expression.matches(".*[+−×÷%].*"))return;
        final String state=engine.save();
        pendingPreview=()->{
            pendingPreview=null;
            if(resumed&&hasWindowFocus()&&state.equals(engine.save())&&prefs.getBoolean("speak_preview",true))
                feedback("Предварительный результат: "+spoken(result.replace('.',',')));
        };
        statusView.postDelayed(pendingPreview,700);
    }
    private void announce(String message) {
        if(pendingAnnouncement!=null)statusView.removeCallbacks(pendingAnnouncement);
        pendingAnnouncement=()->{
            pendingAnnouncement=null;
            AccessibilityManager manager=(AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
            if(manager!=null && manager.isEnabled() && !isFinishing()) {
                // Jieshuo may ignore live regions. Send the complete text explicitly,
                // after native TYPE_VIEW_CLICKED so the button label cannot replace it.
                AccessibilityEvent event=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT);
                event.setPackageName(getPackageName());event.setClassName(TextView.class.getName());
                event.setSource(statusView);event.setEnabled(true);event.getText().add(message);
                manager.sendAccessibilityEvent(event);
            }
        };
        statusView.post(pendingAnnouncement);
    }
    private void perform(String key) {
        cancelPreview();
        if(pendingAnnouncement!=null){statusView.removeCallbacks(pendingAnnouncement);pendingAnnouncement=null;}
        buttonFeedback(key);
        try {
            switch(key){
                case "clear":engine.clear();feedback("Очищено. Число: 0");break;
                case "delete":engine.delete();feedback("После удаления: "+spoken(engine.expression()));break;
                case "decimal":engine.decimal();break;
                case "percent":engine.percent();feedback("Процент: "+spoken(engine.display()));break;
                case "sign":engine.sign();feedback("Число: "+spoken(engine.display()));break;
                case "equals":
                    String before=engine.expression();boolean already=engine.isFinished();String result=engine.calculate();
                    if(!already){history.add(0,new HistoryEntry(before,result));while(history.size()>50)history.remove(history.size()-1);}
                    feedback("Результат: "+spoken(result.replace('.',',')));break;
                case "+":case "−":case "×":case "÷":engine.operation(key);break;
                default: if(key.length()==1){engine.digit(key.charAt(0));}break;
            }
            updateDisplay();persist();
            if(!key.equals("equals")&&!key.equals("clear"))schedulePreview();
        }catch(IllegalArgumentException e){updateDisplay();feedback("Ошибка. "+e.getMessage());}
    }
    private void startVoiceInput() {
        pendingVoice=null;cancelPreview();buttonFeedback();
        Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT,"Скажите: два плюс два. Добавьте «равно», чтобы вычислить итог.");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        try {startActivityForResult(intent,VOICE_INPUT);}
        catch(ActivityNotFoundException|SecurityException e){feedback("Голосовой ввод недоступен. Установите или включите службу распознавания речи в настройках телефона.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=VOICE_INPUT)return;
        if(result!=RESULT_OK){feedback("Голосовой ввод отменён");return;}
        ArrayList<String> matches=data==null?null:data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if(matches==null||matches.isEmpty()){feedback("Не удалось распознать выражение. Попробуйте ещё раз.");return;}
        pendingVoice=matches.get(0);deliverPendingVoice();
    }
    private void deliverPendingVoice(){if(pendingVoice!=null&&resumed&&hasWindowFocus()){String phrase=pendingVoice;pendingVoice=null;acceptVoice(phrase);}}
    private void acceptVoice(String text) {
        cancelPreview();
        try {
            VoiceExpression.Parsed parsed=VoiceExpression.parse(text);
            engine.restore(parsed.state);updateDisplay();persist();
            if(parsed.equals)perform("equals");
            else {buttonFeedback();feedback("Введено голосом: "+spoken(engine.expression()));schedulePreview();}
        }catch(IllegalArgumentException e){feedback("Не удалось ввести выражение. "+e.getMessage());}
    }
    private void copyNumber() {
        if(engine.display().equals("Ошибка")){feedback("Нет числа для копирования");return;}
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Число",engine.display()));feedback("Скопировано: "+spoken(engine.display()));
    }
    private void showTheme() {
        showChoice("Тема оформления",THEMES,prefs.getInt("theme",0),which->{
            persist();prefs.edit().putInt("theme",which).apply();
            reopenSettingsAfterRecreate=true;
            recreate();
        });
    }

    /** Rounded window background in the active theme for every dialog of the app. */
    AlertDialog styleDialog(AlertDialog dialog){return Dialogs.apply(dialog,background,dp(20));}
    private int withAlpha(int color,float factor){
        int alpha=Math.max(0,Math.min(255,Math.round(Color.alpha(color)*factor)));
        return (color&0x00FFFFFF)|(alpha<<24);
    }
    /** Group heading of the settings: small, accent-coloured, an accessibility heading. */
    private TextView groupHeader(String title){
        TextView header=new TextView(this);
        header.setText(title);header.setContentDescription(title);
        header.setTextColor(accent);header.setTextSize(13.5f);
        header.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        header.setPadding(dp(4),dp(16),dp(4),dp(6));
        header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        header.setFocusable(true);
        if(Build.VERSION.SDK_INT>=28)header.setAccessibilityHeading(true);
        return header;
    }
    private LinearLayout groupCard(){
        LinearLayout card=vertical();
        card.setBackground(shape(surface,16,true));
        return card;
    }
    private LinearLayout.LayoutParams cardParams(){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin=dp(2);params.bottomMargin=dp(8);
        return params;
    }
    private void divider(LinearLayout parent){
        View line=new View(this);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.setBackgroundColor(border);
        parent.addView(line,new LinearLayout.LayoutParams(-1,Math.max(1,Math.round(getResources().getDisplayMetrics().density))));
    }
    private void addCardRow(LinearLayout card,View view){
        if(card.getChildCount()>0)divider(card);
        card.addView(view,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
    }
    /** Compact settings row: 48dp target, ripple feedback, full spoken name. */
    private TextView settingsRow(String title,View.OnClickListener click){
        TextView rowView=new TextView(this);
        rowView.setText(title);rowView.setContentDescription(title);
        rowView.setTextColor(foreground);rowView.setTextSize(16);
        rowView.setGravity(Gravity.CENTER_VERTICAL);
        rowView.setMinHeight(dp(48));rowView.setMinimumHeight(dp(48));rowView.setPadding(dp(14),dp(10),dp(14),dp(10));
        rowView.setFocusable(true);rowView.setClickable(true);rowView.setOnClickListener(click);
        rowView.setSoundEffectsEnabled(false);rowView.setHapticFeedbackEnabled(false);
        int ripple=prefs.getInt("theme",0)==3?0x33FF9F0A:(dark?0x28FFFFFF:0x1A006B5B);
        rowView.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),null,null));
        return rowView;
    }
    private CheckBox settingsCheck(LinearLayout card,String title,boolean checked,CompoundButton.OnCheckedChangeListener listener){
        CheckBox box=new CheckBox(this);
        box.setText(title);box.setTextColor(foreground);box.setTextSize(16);
        box.setMinHeight(dp(48));box.setPadding(dp(10),dp(6),dp(14),dp(6));
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setChecked(checked);box.setOnCheckedChangeListener(listener);
        addCardRow(card,box);
        return box;
    }
    private Button compactButton(String title,int fill,int tint,int size,View.OnClickListener click){
        Button b=button(title,title,fill,tint,size,click);
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(8),dp(6),dp(8),dp(6));
        readingOrder.remove(b);
        return b;
    }
    /** Section header + paragraph used by both instruction dialogs. */
    private void addSection(LinearLayout content,String header,String body){
        TextView title=new TextView(this);
        title.setText(header);title.setContentDescription(header);
        title.setTextColor(accent);title.setTextSize(14.5f);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        title.setPadding(dp(4),dp(14),dp(4),dp(4));
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        title.setFocusable(true);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        content.addView(title,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView paragraph=new TextView(this);
        paragraph.setText(body);
        paragraph.setTextColor(foreground);paragraph.setTextSize(15);
        paragraph.setLineSpacing(dp(3),1f);
        paragraph.setPadding(dp(4),dp(2),dp(4),dp(6));
        paragraph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        paragraph.setFocusable(true);
        content.addView(paragraph,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
    }
    /** Single choice dialog shared by theme, digit order and input mode: compact
     *  radio rows, the selected row tinted with the accent, «Закрыть» to cancel.
     *  The settings window underneath stays open, so its scroll position survives. */
    private void showChoice(String title,String[] labels,int selected,java.util.function.IntConsumer onPick){
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=vertical();content.setPadding(dp(8),dp(6),dp(8),dp(8));
        scroll.addView(content);
        final ArrayList<RadioButton> radios=new ArrayList<>();
        final ArrayList<LinearLayout> lines=new ArrayList<>();
        final AlertDialog[] holder=new AlertDialog[1];
        for(int i=0;i<labels.length;i++){
            final int index=i;
            final LinearLayout line=row();
            line.setPadding(dp(10),dp(2),dp(10),dp(2));
            if(i==selected)line.setBackground(shape(withAlpha(accent,0.16f),12,false));
            line.setOnClickListener(v->{
                for(int j=0;j<radios.size();j++){
                    boolean on=j==index;
                    radios.get(j).setChecked(on);
                    lines.get(j).setBackground(on?shape(withAlpha(accent,0.16f),12,false):null);
                }
                if(holder[0]!=null)holder[0].dismiss();
                onPick.accept(index);
            });
            RadioButton option=new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(labels[i]);option.setTextColor(foreground);option.setTextSize(16);
            option.setMinHeight(dp(48));option.setMinimumHeight(dp(48));
            option.setPadding(dp(4),dp(6),dp(6),dp(6));
            option.setSoundEffectsEnabled(false);option.setHapticFeedbackEnabled(false);
            option.setChecked(i==selected);
            option.setContentDescription(labels[i]);
            option.setOnClickListener(v->line.performClick());
            radios.add(option);lines.add(line);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f);
            params.setMargins(dp(4),dp(2),dp(4),dp(2));
            line.addView(option,params);
            if(content.getChildCount()>0)divider(content);
            content.addView(line,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        holder[0]=styleDialog(new AlertDialog.Builder(this).setTitle(title).setView(scroll).setNegativeButton("Закрыть",null).create());
        holder[0].show();
    }

    private void showSettings() {
        cancelPreview();
        for(LiftToTypeListener listener:digitHoverListeners)listener.cancel();
        ScrollView scroll=new ScrollView(this);
        settingsScroll=scroll;
        scroll.setOnScrollChangeListener((view,x,y,oldX,oldY)->settingsScrollY=y);
        LinearLayout content=vertical();content.setPadding(dp(16),dp(8),dp(16),dp(16));
        scroll.addView(content);

        content.addView(groupHeader("Общие"));
        LinearLayout general=groupCard();
        addCardRow(general,settingsRow("Как пользоваться калькулятором",v->showHelp()));
        addCardRow(general,settingsRow("История вычислений",v->showHistory()));
        addCardRow(general,settingsRow("Копировать число",v->copyNumber()));
        settingsCheck(general,"Озвучивать предварительный результат",prefs.getBoolean("speak_preview",true),
            (button,checked)->{prefs.edit().putBoolean("speak_preview",checked).apply();if(!checked)cancelPreview();});
        content.addView(general,cardParams());

        content.addView(groupHeader("Обновления"));
        LinearLayout updatesCard=groupCard();
        settingsCheck(updatesCard,"Проверять обновления при входе",prefs.getBoolean(AppUpdates.AUTO,true),
            (button,checked)->{prefs.edit().putBoolean(AppUpdates.AUTO,checked).apply();updates.preferenceChanged();});
        addCardRow(updatesCard,settingsRow("Проверить обновления",v->updates.check(true)));
        addCardRow(updatesCard,settingsRow("Установить скачанное обновление",v->updates.installSaved()));
        TextView installed=new TextView(this);
        installed.setText("Установленная версия: "+versionName());
        installed.setTextColor(muted);installed.setTextSize(14);
        installed.setPadding(dp(14),dp(10),dp(14),dp(12));
        installed.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        installed.setFocusable(true);
        addCardRow(updatesCard,installed);
        content.addView(updatesCard,cardParams());

        content.addView(groupHeader("Звуки и вибрация"));
        LinearLayout sounds=groupCard();
        settingsCheck(sounds,"Звук кнопок",prefs.getBoolean("digit_sound",true),
            (button,checked)->prefs.edit().putBoolean("digit_sound",checked).apply());
        settingsCheck(sounds,"Разные звуки для действий",prefs.getBoolean("distinct_sounds",true),
            (button,checked)->prefs.edit().putBoolean("distinct_sounds",checked).apply());
        digitSoundRow=settingsRow("Звук нажатия цифр: "+DigitSound.name(digitSoundIndex()),v->showDigitSound());
        addCardRow(sounds,digitSoundRow);
        Vibrator motor=(Vibrator)getSystemService(VIBRATOR_SERVICE);boolean hasMotor=motor!=null&&motor.hasVibrator();
        CheckBox vibration=settingsCheck(sounds,"Вибрация кнопок",prefs.getBoolean("button_vibration",false),
            (button,checked)->prefs.edit().putBoolean("button_vibration",checked).apply());
        vibration.setEnabled(hasMotor);
        addLevel(sounds,"Громкость щелчков","click_volume",100);
        addLevel(sounds,"Сила вибрации","vibration_strength",60);
        addCardRow(sounds,settingsRow("Проверить звук и вибрацию",v->buttonFeedback()));
        TextView note=new TextView(this);
        note.setTextColor(muted);note.setTextSize(13);
        note.setLineSpacing(dp(2),1f);
        note.setPadding(dp(14),dp(8),dp(14),dp(12));
        note.setText(!hasMotor?"В устройстве нет вибромотора. Громкость щелчков зависит также от системной громкости телефона.":Build.VERSION.SDK_INT>=26 && motor.hasAmplitudeControl()?"Оба флажка независимы: можно оставить звук, вибрацию, оба отклика или отключить всё. Громкость зависит также от системной громкости телефона.":"Телефон не поддерживает точное изменение амплитуды: сила вибрации регулируется длительностью импульса. Звук и вибрация включаются независимо.");
        note.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        note.setFocusable(true);
        addCardRow(sounds,note);
        content.addView(sounds,cardParams());

        content.addView(groupHeader("Внешний вид"));
        LinearLayout appearance=groupCard();
        addCardRow(appearance,settingsRow("Тема: "+THEMES[Math.max(0,Math.min(THEMES.length-1,prefs.getInt("theme",0)))],v->showTheme()));
        content.addView(appearance,cardParams());

        content.addView(groupHeader("Управление"));
        LinearLayout control=groupCard();
        addCardRow(control,settingsRow("Способ ввода клавиш: "+INPUT_MODES[inputMode()],v->showInputMode()));
        addCardRow(control,settingsRow("Порядок цифр: "+(prefs.getInt("digit_order",0)==1?"Как в обычном калькуляторе":"По возрастанию"),v->showDigitOrder()));
        addCardRow(control,settingsRow("Описание способов ввода",v->showInputHelp()));
        content.addView(control,cardParams());

        settingsDialog=styleDialog(new AlertDialog.Builder(this).setTitle("Настройки").setView(scroll).setPositiveButton("Готово",null).create());
        settingsDialog.show();
        if(settingsScrollY>0)scroll.post(()->scroll.scrollTo(0,settingsScrollY));
    }

    /**
     * Digit sound choice with preview: listening changes nothing, the stored
     * choice changes only through «Применить», and closing the window any other
     * way keeps the previous selection. Every control has a spoken name and the
     * chosen option carries the native checked state for TalkBack/Jieshuo/TalkMan.
     */
    private void showDigitSound() {
        cancelPreview();
        final int original=digitSoundIndex();
        final int[] candidate={original};
        final boolean[] applied={false};
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=vertical();content.setPadding(dp(12),dp(6),dp(12),dp(12));
        scroll.addView(content);
        TextView hint=new TextView(this);
        hint.setText("Прослушайте любой вариант кнопкой «Прослушать» и отметьте его переключателем. Звук клавиш изменится только после «Применить»; «Отмена» и возврат назад сохраняют прежний выбор.");
        hint.setTextColor(muted);hint.setTextSize(13.5f);hint.setLineSpacing(dp(2),1f);
        hint.setPadding(dp(6),dp(4),dp(6),dp(10));
        hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        content.addView(hint,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        final ArrayList<RadioButton> options=new ArrayList<>();
        final ArrayList<LinearLayout> lines=new ArrayList<>();
        for(int i=0;i<DigitSound.COUNT;i++){
            final int index=i;
            final LinearLayout line=row();
            line.setPadding(dp(8),dp(2),dp(8),dp(2));
            if(i==original)line.setBackground(shape(withAlpha(accent,0.16f),12,false));
            line.setOnClickListener(v->{
                candidate[0]=index;
                for(int j=0;j<lines.size();j++){
                    boolean on=j==index;
                    options.get(j).setChecked(on);
                    lines.get(j).setBackground(on?shape(withAlpha(accent,0.16f),12,false):null);
                }
            });
            RadioButton option=new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(DigitSound.name(i));
            option.setTextColor(foreground);option.setTextSize(16);
            option.setMinHeight(dp(48));option.setMinimumHeight(dp(48));
            option.setPadding(dp(4),dp(6),dp(6),dp(6));
            option.setSoundEffectsEnabled(false);option.setHapticFeedbackEnabled(false);
            option.setChecked(i==original);
            option.setContentDescription(DigitSound.name(i));
            option.setOnClickListener(v->line.performClick());
            options.add(option);lines.add(line);
            LinearLayout.LayoutParams optionParams=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f);
            optionParams.setMargins(dp(2),dp(2),dp(6),dp(2));
            line.addView(option,optionParams);
            line.addView(previewButton(index));
            if(content.getChildCount()>1)divider(content);
            content.addView(line,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        digitSoundDialog=styleDialog(new AlertDialog.Builder(this)
            .setTitle("Звук нажатия цифр")
            .setView(scroll)
            .setPositiveButton("Применить",(dialog,which)->{
                applied[0]=true;
                prefs.edit().putInt(DIGIT_SOUND_PREF,candidate[0]).apply();
            })
            .setNegativeButton("Отмена",null)
            .create());
        digitSoundDialog.setOnDismissListener(dialog->{
            digitSoundDialog=null;
            refreshDigitSoundRow();
            announce((applied[0]?"Звук нажатия цифр: ":"Выбор не изменён. Звук нажатия цифр: ")+DigitSound.name(digitSoundIndex()));
        });
        digitSoundDialog.show();
    }

    private Button previewButton(int index) {
        Button b=button("Прослушать","Прослушать: "+DigitSound.name(index),key,foreground,15,v->previewDigitSound(index));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(10),dp(6),dp(10),dp(6));
        readingOrder.remove(b);
        return b;
    }

    private void addLevel(LinearLayout parent,String label,String preference,int defaultValue) {
        LinearLayout block=vertical();
        block.setPadding(dp(14),dp(8),dp(14),dp(4));
        TextView value=new TextView(this);value.setTextColor(foreground);value.setTextSize(15);
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        block.addView(value,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        SeekBar slider=new SeekBar(this);slider.setId(View.generateViewId());slider.setMax(100);
        slider.setProgress(Math.max(0,Math.min(100,prefs.getInt(preference,defaultValue))));
        slider.setContentDescription(label);slider.setMinimumHeight(dp(48));slider.setFocusable(true);
        Runnable update=()->{value.setText(label+": "+slider.getProgress()+" %");if(Build.VERSION.SDK_INT>=30)slider.setStateDescription(slider.getProgress()+" процентов");};update.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){prefs.edit().putInt(preference,progress).apply();update.run();}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        block.addView(slider,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout controls=row();controls.setPadding(0,dp(6),0,dp(2));
        String spokenLabel=preference.equals("click_volume")?"громкость щелчков":"силу вибрации";
        Button less=compactButton("Уменьшить "+spokenLabel+" на 10 процентов",action,foreground,15,
            v->{slider.setProgress(Math.max(0,slider.getProgress()-10));announce(label+": "+slider.getProgress()+" процентов");});
        less.setText("− 10 %");
        Button more=compactButton("Увеличить "+spokenLabel+" на 10 процентов",action,foreground,15,
            v->{slider.setProgress(Math.min(100,slider.getProgress()+10));announce(label+": "+slider.getProgress()+" процентов");});
        more.setText("+ 10 %");
        addWeighted(controls,less);addWeighted(controls,more);
        block.addView(controls,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        addCardRow(parent,block);
    }

    private int inputMode(){return Math.max(0,Math.min(2,prefs.getInt("input_mode",prefs.getBoolean("single_touch",false)?2:0)));}
    private void showDigitOrder() {
        showChoice("Порядок цифр",DIGIT_ORDERS,prefs.getInt("digit_order",0)==1?1:0,which->{
            persist();prefs.edit().putInt("digit_order",which).apply();
            buildScreen();updateDisplay();
        });
    }

    private void showInputMode() {
        showChoice("Способ ввода клавиш",INPUT_MODES,inputMode(),which->{
            for(LiftToTypeListener listener:digitHoverListeners)listener.cancel();
            prefs.edit().putInt("input_mode",which).apply();
            feedback("Способ ввода: "+INPUT_MODES[which]);
        });
    }

    private void showInputHelp() {
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=vertical();content.setPadding(dp(16),dp(6),dp(16),dp(12));
        scroll.addView(content);
        for(int i=0;i<HelpText.INPUT.length;i+=2)addSection(content,HelpText.INPUT[i],HelpText.INPUT[i+1]);
        styleDialog(new AlertDialog.Builder(this).setTitle("Способы ввода клавиш").setView(scroll).setPositiveButton("Понятно",null).create()).show();
    }

    private String versionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
    private void showHelp() {
        cancelPreview();
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=vertical();content.setPadding(dp(16),dp(6),dp(16),dp(12));
        scroll.addView(content);
        for(int i=0;i<HelpText.MAIN.length;i+=2){
            String body=HelpText.MAIN[i+1];
            if(i+2==HelpText.MAIN.length)body=body+versionName()+".";
            addSection(content,HelpText.MAIN[i],body);
        }
        styleDialog(new AlertDialog.Builder(this).setTitle("Как пользоваться").setView(scroll).setPositiveButton("Понятно",null).create()).show();
    }

    private void showHistory() {
        cancelPreview();
        if(history.isEmpty()) {
            styleDialog(new AlertDialog.Builder(this).setTitle("История вычислений").setMessage("История пока пуста. Здесь появятся последние 50 вычислений.").setPositiveButton("Закрыть",null).create()).show();
            return;
        }
        String[] rows=new String[history.size()];
        for(int i=0;i<history.size();i++){HistoryEntry h=history.get(i);rows[i]=h.expression+" = "+h.result.replace('.',',');}
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,rows){
            @Override public View getView(int position,View convertView,ViewGroup parent){View v=super.getView(position,convertView,parent);v.setContentDescription(spoken(rows[position]));v.setMinimumHeight(dp(56));v.setPadding(dp(18),dp(12),dp(18),dp(12));return v;}
        };
        AlertDialog dialog=styleDialog(new AlertDialog.Builder(this).setTitle("История вычислений")
            .setAdapter(adapter,(d,which)->{engine.useResult(history.get(which).result);updateDisplay();feedback("Из истории. Результат: "+spoken(engine.display()));persist();})
            .setNegativeButton("Закрыть",null)
            .setNeutralButton("Очистить историю",(d,w)->styleDialog(new AlertDialog.Builder(this).setTitle("Очистить историю?").setMessage("Будут удалены все сохранённые вычисления.").setNegativeButton("Отмена",null).setPositiveButton("Очистить",(x,y)->{history.clear();persist();feedback("История очищена");}).create()).show()).create());
        dialog.show();
    }

    private void readHistory() {
        try {JSONArray a=new JSONArray(prefs.getString("history","[]"));for(int i=0;i<Math.min(50,a.length());i++){JSONObject o=a.getJSONObject(i);String r=o.getString("result");if(r.matches("-?[0-9]{1,101}(\\.[0-9]{1,101})?"))history.add(new HistoryEntry(o.getString("expression"),r));}}
        catch(Exception e){history.clear();}
    }
    private void persist() {
        JSONArray a=new JSONArray();
        for(HistoryEntry h:history){try{JSONObject o=new JSONObject();o.put("expression",h.expression);o.put("result",h.result);a.put(o);}catch(Exception ignored){}}
        prefs.edit().putString("engine",engine.save()).putString("history",a.toString()).apply();
    }
    @Override protected void onResume(){super.onResume();resumed=true;deliverPendingVoice();if(updates!=null)updates.resumed();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus&&statusView!=null)cancelPreview();if(focus)deliverPendingVoice();}
    @Override protected void onPause(){resumed=false;cancelPreview();if(updates!=null)updates.paused();clearSoundPending=false;if(pendingAnnouncement!=null){statusView.removeCallbacks(pendingAnnouncement);pendingAnnouncement=null;}for(LiftToTypeListener listener:digitHoverListeners)listener.cancel();persist();super.onPause();}
    @Override protected void onDestroy(){cancelPreview();cancelStatusReset();if(updates!=null)updates.destroy();if(clickPool!=null){clickPool.release();clickPool=null;}super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){out.putString("engine",engine.save());out.putString("status",status);out.putString("pending_voice",pendingVoice);out.putInt("settings_scroll",settingsScrollY);out.putBoolean("reopen_settings",reopenSettingsAfterRecreate);super.onSaveInstanceState(out);}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(prefs.getInt("theme",0)==0)recreate();}
    @Override public boolean onKeyDown(int code,KeyEvent event){
        if(event.isCtrlPressed() || event.isAltPressed())return super.onKeyDown(code,event);
        if(code==KeyEvent.KEYCODE_ENTER && getCurrentFocus() instanceof Button)return super.onKeyDown(code,event);
        if(code==KeyEvent.KEYCODE_ENTER || code==KeyEvent.KEYCODE_NUMPAD_ENTER){perform("equals");return true;}
        if(code==KeyEvent.KEYCODE_DEL){perform("delete");return true;}
        char c=(char)event.getUnicodeChar();
        if(c>='0'&&c<='9'){perform(String.valueOf(c));return true;}
        if(c=='='){perform("equals");return true;}
        if(c=='.'||c==','){perform("decimal");return true;}
        if(c=='+'){perform("+");return true;}if(c=='-'){perform("−");return true;}if(c=='*'){perform("×");return true;}if(c=='/'){perform("÷");return true;}if(c=='%'){perform("percent");return true;}
        return super.onKeyDown(code,event);
    }
    private static final class HistoryEntry {final String expression,result;HistoryEntry(String e,String r){expression=e;result=r;}}
}
