package com.jev.stream.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.TrainedModel;
import com.jev.stream.output.ReviewQueue;
import com.jev.stream.pipeline.DemoDriver;
import com.jev.stream.pipeline.DemoScenario;
import com.jev.stream.pipeline.Pipeline;
import com.jev.stream.pipeline.PipelineEvent;
import com.jev.stream.screen.ScreenBridge;
import com.jev.stream.screen.ScreenReaderService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/* JADX INFO: loaded from: classes.dex */
public class MainActivity extends Activity implements Pipeline.Listener, ScreenBridge.Listener {
    private static final int MODE_SCREEN = 1;
    private static final int MODE_VOICE = 0;
    private static final int REQ_AUDIO = 101;
    private LinearLayout accBtn;
    private ScreenBridge bridge;
    private SessionConfig cfg;
    private SubtitleFeed feed;
    private MetricRow metricRow;
    private LiveMic mic;
    private volatile boolean vadSpeaking = false;
    private volatile int vadSilenceMs = 0;
    private volatile double vadRmsDb = -20.0;
    private volatile double vadPeakDb = -99.0;
    private volatile long asrRestartGapMs = 0L;
    private View micLevelBar;
    private LinearLayout overlayBtn;
    private PipelineView pipeView;
    private Pipeline pipeline;
    private List<DemoScenario> scenarios;
    private LinearLayout screenBox;
    private LinearLayout screenPanel;
    private ScrollView screenScroll;
    private Dialog sheet;
    private LinearLayout subBox;
    private ScrollView subScroll;
    private TextView tabScreen;
    private TextView tabVoice;
    private TextView tvAccState;
    private TextView tvCurSource;
    private TextView tvEvents;
    private TextView tvMicState;
    private TextView tvModel;
    private TextView tvOverlayState;
    private TextView tvSrcLabel;
    private TextView tvSubtitle;
    private LinearLayout voicePanel;
    private int mode = MODE_VOICE;
    private TextView[] navLabels = new TextView[4];
    private LinearLayout[] navBoxes = new LinearLayout[4];
    private TextView[] navIcons = new TextView[4];
    private final DemoDriver driver = new DemoDriver();
    private int scenarioIdx = MODE_VOICE;
    private String lastLive = "";
    private boolean liveMode = false;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<String> logs = new ArrayList();
    private final Map<Long, String> variantBySeq = new HashMap();
    private boolean eventExpanded = false;
    private int screenCards = MODE_VOICE;
    private final Runnable metricsTicker = new Runnable() { // from class: com.jev.stream.ui.MainActivity.1
        @Override // java.lang.Runnable
        public void run() {
            MainActivity.this.updateMetrics();
            MainActivity.this.refreshModelInfo();
            MainActivity.this.refreshScreenState();
            MainActivity.this.refreshReviewNav();
            MainActivity.this.pipeView.tick();
            MainActivity.this.h.postDelayed(this, 800L);
        }
    };

    @Override // android.app.Activity
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        this.cfg = com.jev.stream.model.ConfigStore.load(this);
        this.scenarios = DemoScenario.all();
        if (this.cfg.targetLang == null || this.cfg.targetLang.isEmpty()) {
            this.cfg.targetLang = "zh";
        }
        this.pipeline = new Pipeline(this, this.cfg, this);
        TrainedModel.get().loadAsync(this);
        ScreenBridge screenBridge = ScreenBridge.get();
        this.bridge = screenBridge;
        screenBridge.ensure(this, this.cfg);
        this.bridge.setListener(this);
        buildUi();
        this.pipeline.startTts();
        applyMode();
        this.h.post(this.metricsTicker);
        log("会话建立 · 引擎 " + engineLabel() + " · 目标 " + langLabel(this.cfg.targetLang));
    }

    private void buildUi() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setBackgroundColor(Theme.BG);
        int identifier = getResources().getIdentifier("status_bar_height", "dimen", "android");
        linearLayout.setPadding(MODE_VOICE, identifier > 0 ? getResources().getDimensionPixelSize(identifier) : Theme.dp(this, 22.0f), MODE_VOICE, MODE_VOICE);
        linearLayout.addView(buildHeader());
        linearLayout.addView(buildTabs());
        linearLayout.addView(buildModelStrip());
        this.pipeView = new PipelineView(this);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, Theme.dp(this, 200.0f));
        layoutParams.setMargins(Theme.dp(this, 10.0f), Theme.dp(this, 2.0f), Theme.dp(this, 10.0f), Theme.dp(this, 6.0f));
        linearLayout.addView(this.pipeView, layoutParams);
        MetricRow metricRow = new MetricRow(this);
        this.metricRow = metricRow;
        linearLayout.addView(metricRow, new LinearLayout.LayoutParams(-1, Theme.dp(this, 56.0f)));
        FrameLayout frameLayout = new FrameLayout(this);
        this.voicePanel = buildVoicePanel();
        this.screenPanel = buildScreenPanel();
        frameLayout.addView(this.voicePanel, new FrameLayout.LayoutParams(-1, -1));
        frameLayout.addView(this.screenPanel, new FrameLayout.LayoutParams(-1, -1));
        linearLayout.addView(frameLayout, new LinearLayout.LayoutParams(-1, MODE_VOICE, 1.0f));
        linearLayout.addView(buildEventBar());
        linearLayout.addView(buildBottomBar());
        setContentView(linearLayout);
    }

    private View buildHeader() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_VOICE);
        linearLayout.setGravity(16);
        linearLayout.setPadding(Theme.dp(this, 16.0f), Theme.dp(this, 10.0f), Theme.dp(this, 10.0f), Theme.dp(this, 4.0f));
        View view = new View(this);
        view.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(Theme.dp(this, 7.0f), Theme.dp(this, 7.0f));
        layoutParams.rightMargin = Theme.dp(this, 9.0f);
        linearLayout.addView(view, layoutParams);
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_SCREEN);
        linearLayout2.setLayoutParams(new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        linearLayout2.addView(Theme.medium(this, "JEV 流式同传", 16.5f, Theme.TEXT));
        TextView textViewText = Theme.text(this, "决策副驾 · 双轨并行 · 三态门控", 9.5f, Theme.DIM);
        this.tvSubtitle = textViewText;
        linearLayout2.addView(textViewText);
        linearLayout.addView(linearLayout2);
        TextView textViewIconBtn = iconBtn("⟲");
        textViewIconBtn.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda4
            @Override // android.view.View.OnClickListener
            public final void onClick(View view2) {
                lambda$buildHeader$0$com_jev_stream_ui_MainActivity(view2);
            }
        });
        linearLayout.addView(textViewIconBtn);
        TextView textViewIconBtn2 = iconBtn("⚙");
        textViewIconBtn2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda5
            @Override // android.view.View.OnClickListener
            public final void onClick(View view2) {
                lambda$buildHeader$1$com_jev_stream_ui_MainActivity(view2);
            }
        });
        linearLayout.addView(textViewIconBtn2);
        TextView textViewIconBtn3 = iconBtn("⌨");
        textViewIconBtn3.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                openTextInput();
            }
        });
        linearLayout.addView(textViewIconBtn3);
        return linearLayout;
    }

    /* synthetic */ void lambda$buildHeader$0$com_jev_stream_ui_MainActivity(View view) {
        doReset();
    }

    /* synthetic */ void lambda$buildHeader$1$com_jev_stream_ui_MainActivity(View view) {
        openSettings();
    }

    private TextView iconBtn(String str) {
        TextView textViewText = Theme.text(this, str, 17.0f, Theme.DIM);
        textViewText.setGravity(17);
        textViewText.setBackground(Theme.pill(Theme.SURFACE, Theme.STROKE, this));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(Theme.dp(this, 40.0f), Theme.dp(this, 40.0f));
        layoutParams.leftMargin = Theme.dp(this, 8.0f);
        textViewText.setLayoutParams(layoutParams);
        return textViewText;
    }

    private View buildTabs() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_VOICE);
        linearLayout.setPadding(Theme.dp(this, 10.0f), Theme.dp(this, 4.0f), Theme.dp(this, 10.0f), Theme.dp(this, 6.0f));
        TextView textViewTab = tab("🎙  语音同传", true);
        this.tabVoice = textViewTab;
        textViewTab.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda15
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$buildTabs$0$com_jev_stream_ui_MainActivity(view);
            }
        });
        TextView textViewTab2 = tab("🖥  读屏翻译", false);
        this.tabScreen = textViewTab2;
        textViewTab2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda16
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$buildTabs$1$com_jev_stream_ui_MainActivity(view);
            }
        });
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f);
        layoutParams.rightMargin = Theme.dp(this, 5.0f);
        linearLayout.addView(this.tabVoice, layoutParams);
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f);
        layoutParams2.leftMargin = Theme.dp(this, 5.0f);
        linearLayout.addView(this.tabScreen, layoutParams2);
        return linearLayout;
    }

    /* synthetic */ void lambda$buildTabs$0$com_jev_stream_ui_MainActivity(View view) {
        if (this.mode == 0) {
            return;
        }
        this.mode = MODE_VOICE;
        applyMode();
    }

    /* synthetic */ void lambda$buildTabs$1$com_jev_stream_ui_MainActivity(View view) {
        if (this.mode == MODE_SCREEN) {
            return;
        }
        this.mode = MODE_SCREEN;
        applyMode();
    }

    private TextView tab(String str, boolean z) {
        TextView textViewMedium = Theme.medium(this, str, 12.0f, z ? Theme.TEXT : Theme.DIM);
        textViewMedium.setGravity(17);
        textViewMedium.setPadding(MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f));
        int iBlend = Theme.SURFACE;
        if (z) {
            iBlend = Theme.blend(Theme.SURFACE, Theme.BLUE, 0.18f);
        }
        int iBlend2 = Theme.STROKE;
        if (z) {
            iBlend2 = Theme.blend(Theme.STROKE, Theme.BLUE, 0.6f);
        }
        textViewMedium.setBackground(Theme.bg(iBlend, iBlend2, 12.0f, this));
        return textViewMedium;
    }

    private void styleTabs() {
        boolean z = this.mode == 0;
        TextView textView = this.tabVoice;
        int i = Theme.TEXT;
        textView.setTextColor(z ? -1445380 : -8745818);
        TextView textView2 = this.tabVoice;
        int iBlend = Theme.SURFACE;
        int iBlend2 = z ? Theme.blend(Theme.SURFACE, Theme.BLUE, 0.18f) : -15854042;
        int iBlend3 = Theme.STROKE;
        textView2.setBackground(Theme.bg(iBlend2, z ? Theme.blend(Theme.STROKE, Theme.BLUE, 0.6f) : -14799806, 12.0f, this));
        TextView textView3 = this.tabScreen;
        if (z) {
            i = -8745818;
        }
        textView3.setTextColor(i);
        TextView textView4 = this.tabScreen;
        if (!z) {
            iBlend = Theme.blend(Theme.SURFACE, Theme.GREEN, 0.14f);
        }
        if (!z) {
            iBlend3 = Theme.blend(Theme.STROKE, Theme.GREEN, 0.6f);
        }
        textView4.setBackground(Theme.bg(iBlend, iBlend3, 12.0f, this));
    }

    private View buildModelStrip() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_VOICE);
        linearLayout.setGravity(16);
        linearLayout.setBackground(Theme.bg(-16117474, Theme.STROKE, 10.0f, this));
        linearLayout.setPadding(Theme.dp(this, 11.0f), Theme.dp(this, 6.0f), Theme.dp(this, 11.0f), Theme.dp(this, 6.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE);
        linearLayout.setLayoutParams(layoutParams);
        TextView textViewMono = Theme.mono(this, "词库加载中…", 8.8f, Theme.DIM);
        this.tvModel = textViewMono;
        textViewMono.setSingleLine(true);
        linearLayout.addView(this.tvModel, new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        return linearLayout;
    }

    private LinearLayout buildVoicePanel() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_VOICE);
        linearLayout2.setGravity(16);
        linearLayout2.setBackground(Theme.bg(-16117474, Theme.STROKE, 10.0f, this));
        linearLayout2.setPadding(Theme.dp(this, 11.0f), Theme.dp(this, 7.0f), Theme.dp(this, 11.0f), Theme.dp(this, 7.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), Theme.dp(this, 4.0f));
        linearLayout2.setLayoutParams(layoutParams);
        TextView textViewText = Theme.text(this, "麦克风未开启 · 点下方「麦克风」实时同传", 9.5f, Theme.DIM);
        this.tvMicState = textViewText;
        linearLayout2.addView(textViewText, new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        FrameLayout frameLayout = new FrameLayout(this);
        frameLayout.setBackground(Theme.pill(-15326662, MODE_VOICE, this));
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(Theme.dp(this, 54.0f), Theme.dp(this, 4.0f));
        View view = new View(this);
        this.micLevelBar = view;
        view.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        frameLayout.addView(this.micLevelBar, new FrameLayout.LayoutParams(Theme.dp(this, 0.0f), Theme.dp(this, 4.0f)));
        linearLayout2.addView(frameLayout, layoutParams2);
        linearLayout.addView(linearLayout2);
        LinearLayout linearLayout3 = new LinearLayout(this);
        linearLayout3.setOrientation(MODE_SCREEN);
        linearLayout3.setBackground(Theme.bg(-15985372, Theme.STROKE, 10.0f, this));
        linearLayout3.setPadding(Theme.dp(this, 11.0f), Theme.dp(this, 8.0f), Theme.dp(this, 11.0f), Theme.dp(this, 8.0f));
        LinearLayout.LayoutParams layoutParams3 = new LinearLayout.LayoutParams(-1, -2);
        layoutParams3.setMargins(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), Theme.dp(this, 4.0f));
        linearLayout3.setLayoutParams(layoutParams3);
        TextView textViewText2 = Theme.text(this, "原文", 8.5f, Theme.FAINT);
        this.tvSrcLabel = textViewText2;
        linearLayout3.addView(textViewText2);
        TextView textViewText3 = Theme.text(this, "等待语音…", 12.5f, -6442807);
        this.tvCurSource = textViewText3;
        textViewText3.setMaxLines(2);
        this.tvCurSource.setLineSpacing(Theme.dp(this, 2.0f), 1.0f);
        linearLayout3.addView(this.tvCurSource);
        linearLayout.addView(linearLayout3);
        ScrollView scrollView = new ScrollView(this);
        this.subScroll = scrollView;
        scrollView.setPadding(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE);
        LinearLayout linearLayout4 = new LinearLayout(this);
        this.subBox = linearLayout4;
        linearLayout4.setOrientation(MODE_SCREEN);
        this.subScroll.addView(this.subBox, new FrameLayout.LayoutParams(-1, -2));
        linearLayout.addView(this.subScroll, new LinearLayout.LayoutParams(-1, MODE_VOICE, 1.0f));
        SubtitleFeed subtitleFeed = new SubtitleFeed(this, this.subBox, this.subScroll);
        this.feed = subtitleFeed;
        subtitleFeed.showEmptyHint();
        return linearLayout;
    }

    private LinearLayout buildScreenPanel() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_SCREEN);
        linearLayout2.setBackground(Theme.bg(-16051168, Theme.STROKE, 12.0f, this));
        linearLayout2.setPadding(Theme.dp(this, 13.0f), Theme.dp(this, 11.0f), Theme.dp(this, 13.0f), Theme.dp(this, 11.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), Theme.dp(this, 6.0f));
        linearLayout2.setLayoutParams(layoutParams);
        LinearLayout linearLayout3 = new LinearLayout(this);
        linearLayout3.setOrientation(MODE_VOICE);
        linearLayout3.setGravity(16);
        linearLayout3.addView(Theme.medium(this, "无障碍服务", 12.0f, Theme.TEXT), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        TextView textViewText = Theme.text(this, "未开启", 9.0f, Theme.RED);
        this.tvAccState = textViewText;
        linearLayout3.addView(textViewText);
        linearLayout2.addView(linearLayout3);
        TextView textViewText2 = Theme.text(this, "开启后读取屏幕上的文字节点（不截图、不上传），实时翻译并显示在悬浮窗里。\n当前训练库覆盖「英 → 中」；中文界面不会被重复翻译，非中文语种请到设置里切目标语言。", 9.3f, Theme.DIM);
        textViewText2.setLineSpacing(Theme.dp(this, 2.0f), 1.0f);
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
        layoutParams2.topMargin = Theme.dp(this, 4.0f);
        linearLayout2.addView(textViewText2, layoutParams2);
        LinearLayout linearLayout4 = new LinearLayout(this);
        linearLayout4.setOrientation(MODE_VOICE);
        LinearLayout.LayoutParams layoutParams3 = new LinearLayout.LayoutParams(-1, -2);
        layoutParams3.topMargin = Theme.dp(this, 9.0f);
        linearLayout2.addView(linearLayout4, layoutParams3);
        this.accBtn = actionBtn("去开启无障碍", Theme.BLUE, new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda21
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$buildScreenPanel$0$com_jev_stream_ui_MainActivity(view);
            }
        });
        this.overlayBtn = actionBtn("悬浮窗：关", Theme.GREEN, new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda22
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$buildScreenPanel$1$com_jev_stream_ui_MainActivity(view);
            }
        });
        LinearLayout.LayoutParams layoutParams4 = new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f);
        layoutParams4.rightMargin = Theme.dp(this, 6.0f);
        linearLayout4.addView(this.accBtn, layoutParams4);
        linearLayout4.addView(this.overlayBtn, new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        LinearLayout sampleRow = new LinearLayout(this);
        sampleRow.setOrientation(MODE_VOICE);
        LinearLayout.LayoutParams lpSampleRow = new LinearLayout.LayoutParams(-1, -2);
        lpSampleRow.topMargin = Theme.dp(this, 6.0f);
        linearLayout2.addView(sampleRow, lpSampleRow);
        sampleRow.addView(actionBtn("样例：读一句英文看悬浮窗", Theme.AMBER, new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                runScreenSample();
            }
        }), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        this.tvOverlayState = Theme.text(this, "", 8.5f, Theme.FAINT);
        LinearLayout.LayoutParams layoutParams5 = new LinearLayout.LayoutParams(-2, -2);
        layoutParams5.topMargin = Theme.dp(this, 6.0f);
        linearLayout2.addView(this.tvOverlayState, layoutParams5);
        linearLayout.addView(linearLayout2);
        ScrollView scrollView = new ScrollView(this);
        this.screenScroll = scrollView;
        scrollView.setPadding(Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE);
        LinearLayout linearLayout5 = new LinearLayout(this);
        this.screenBox = linearLayout5;
        linearLayout5.setOrientation(MODE_SCREEN);
        this.screenScroll.addView(this.screenBox, new FrameLayout.LayoutParams(-1, -2));
        linearLayout.addView(this.screenScroll, new LinearLayout.LayoutParams(-1, MODE_VOICE, 1.0f));
        showScreenHint();
        return linearLayout;
    }

    /* synthetic */ void lambda$buildScreenPanel$0$com_jev_stream_ui_MainActivity(View view) {
        try {
            startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
            Toast.makeText(this, "找到「JEV 流式同传」并打开", MODE_SCREEN).show();
        } catch (Throwable unused) {
            Toast.makeText(this, "无法打开无障碍设置", MODE_VOICE).show();
        }
    }

    /* synthetic */ void lambda$buildScreenPanel$1$com_jev_stream_ui_MainActivity(View view) {
        toggleOverlay();
    }

    private void showScreenHint() {
        if (this.screenBox.getChildCount() > 0) {
            return;
        }
        TextView textViewText = Theme.text(this, "还没有采集到屏幕文本。\n\n开启无障碍服务 + 悬浮窗后，切换到任意 App（微信、浏览器、PDF 阅读器等），\n屏幕上的文字会自动出现在这里并翻成目标语言。", 10.0f, Theme.FAINT);
        textViewText.setLineSpacing(Theme.dp(this, 4.0f), 1.0f);
        textViewText.setPadding(Theme.dp(this, 14.0f), Theme.dp(this, 22.0f), Theme.dp(this, 14.0f), Theme.dp(this, 10.0f));
        textViewText.setTag("hint");
        this.screenBox.addView(textViewText);
    }

    private LinearLayout actionBtn(String str, int i, View.OnClickListener onClickListener) {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setGravity(17);
        linearLayout.setBackground(Theme.bg(Theme.blend(Theme.SURFACE2, i, 0.16f), Theme.blend(Theme.STROKE, i, 0.5f), 10.0f, this));
        linearLayout.setPadding(MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE, Theme.dp(this, 10.0f));
        linearLayout.setOnClickListener(onClickListener);
        TextView textViewMedium = Theme.medium(this, str, 11.0f, i);
        textViewMedium.setTag("label");
        textViewMedium.setOnClickListener(onClickListener);
        linearLayout.addView(textViewMedium);
        return linearLayout;
    }

    private void toggleOverlay() {
        if (!this.bridge.isServiceConnected() && !ScreenReaderService.isConnected() && !isAccessibilityEnabled()) {
            Toast.makeText(this, "请先在系统里开启无障碍服务", MODE_VOICE).show();
            try {
                startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
                return;
            } catch (Throwable unused) {
                return;
            }
        }
        boolean zIsActive = this.bridge.isActive();
        this.bridge.setActive(!zIsActive);
        if (!zIsActive) {
            this.bridge.showOverlay();
            log("读屏翻译已开启，悬浮窗显示中");
        } else {
            log("读屏翻译已暂停");
        }
        refreshScreenState();
    }

    /** 无障碍已开时，用一句训练库覆盖的英文直接演示悬浮窗出译（不依赖第三方 App）。 */
    private void runScreenSample() {
        if (!this.bridge.isServiceConnected() && !ScreenReaderService.isConnected()) {
            Toast.makeText(this, "请先在系统设置里开启「JEV 流式同传」的无障碍服务", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
            } catch (Throwable ignored) {
            }
            return;
        }
        if (!this.bridge.isActive()) {
            this.bridge.setActive(true);
            this.bridge.showOverlay();
            refreshScreenState();
        }
        String sample = "We should keep JEV as a decision copilot, not a generator.";
        this.bridge.onScreenText(sample);
        log("读屏样例：" + sample);
    }

    private boolean isAccessibilityEnabled() {
        try {
            String string = Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
            if (string == null) {
                return false;
            }
            String packageName = getPackageName();
            StringBuilder sb = new StringBuilder();
            sb.append(packageName);
            sb.append("/");
            return string.contains(sb.toString()) && string.contains("ScreenReaderService");
        } catch (Throwable unused) {
            return false;
        }
    }

    private void addScreenCard(String str, String str2, String str3, double d) {
        if (this.screenBox.getChildCount() > 0 && "hint".equals(this.screenBox.getChildAt(MODE_VOICE).getTag())) {
            this.screenBox.removeViewAt(MODE_VOICE);
        }
        int iActionColor = Theme.actionColor(str3);
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setBackground(Theme.bg(Theme.SURFACE, Theme.blend(Theme.STROKE, iActionColor, 0.4f), 11.0f, this));
        linearLayout.setPadding(Theme.dp(this, 11.0f), Theme.dp(this, 9.0f), Theme.dp(this, 11.0f), Theme.dp(this, 9.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(MODE_VOICE, Theme.dp(this, 3.0f), MODE_VOICE, Theme.dp(this, 3.0f));
        linearLayout.setLayoutParams(layoutParams);
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_VOICE);
        linearLayout2.addView(Theme.text(this, "原文", 8.0f, Theme.FAINT), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        String str4 = str3 == null ? "" : str3;
        linearLayout2.addView(Theme.mono(this, str4 + " " + Theme.f2(d), 8.0f, iActionColor));
        linearLayout.addView(linearLayout2);
        TextView textViewText = Theme.text(this, Theme.trim(str, 90), 9.5f, Theme.FAINT);
        textViewText.setMaxLines(2);
        linearLayout.addView(textViewText);
        TextView textViewText2 = Theme.text(this, str2 != null ? str2 : "", 13.5f, Theme.TEXT);
        textViewText2.setLineSpacing(Theme.dp(this, 2.0f), 1.0f);
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
        layoutParams2.topMargin = Theme.dp(this, 3.0f);
        linearLayout.addView(textViewText2, layoutParams2);
        this.screenBox.addView(linearLayout);
        this.screenCards += MODE_SCREEN;
        while (this.screenCards > 40 && this.screenBox.getChildCount() > 40) {
            this.screenBox.removeViewAt(MODE_VOICE);
            this.screenCards -= MODE_SCREEN;
        }
        this.screenScroll.post(new Runnable() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                lambda$addScreenCard$0$com_jev_stream_ui_MainActivity();
            }
        });
    }

    /* synthetic */ void lambda$addScreenCard$0$com_jev_stream_ui_MainActivity() {
        this.screenScroll.fullScroll(130);
    }

    private View buildEventBar() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setBackground(Theme.bg(-16117474, Theme.STROKE, 12.0f, this));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 10.0f), Theme.dp(this, 4.0f), Theme.dp(this, 10.0f), MODE_VOICE);
        linearLayout.setLayoutParams(layoutParams);
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_VOICE);
        linearLayout2.setGravity(16);
        linearLayout2.setPadding(Theme.dp(this, 11.0f), Theme.dp(this, 7.0f), Theme.dp(this, 11.0f), Theme.dp(this, 4.0f));
        linearLayout2.addView(Theme.medium(this, "事件流", 10.5f, Theme.DIM), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        final TextView textViewText = Theme.text(this, "展开 ▾", 9.0f, Theme.BLUE);
        textViewText.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda23
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$buildEventBar$0$com_jev_stream_ui_MainActivity(textViewText, view);
            }
        });
        linearLayout2.addView(textViewText);
        linearLayout.addView(linearLayout2);
        TextView textViewMono = Theme.mono(this, "", 8.6f, -7888706);
        this.tvEvents = textViewMono;
        textViewMono.setLineSpacing(Theme.dp(this, 1.5f), 1.0f);
        this.tvEvents.setPadding(Theme.dp(this, 11.0f), MODE_VOICE, Theme.dp(this, 11.0f), Theme.dp(this, 8.0f));
        linearLayout.addView(this.tvEvents, new LinearLayout.LayoutParams(-1, Theme.dp(this, 46.0f)));
        return linearLayout;
    }

    /* synthetic */ void lambda$buildEventBar$0$com_jev_stream_ui_MainActivity(TextView textView, View view) {
        boolean z = this.eventExpanded;
        this.eventExpanded = !z;
        textView.setText(!z ? "收起 ▴" : "展开 ▾");
        ViewGroup.LayoutParams layoutParams = this.tvEvents.getLayoutParams();
        layoutParams.height = Theme.dp(this, this.eventExpanded ? 168.0f : 46.0f);
        this.tvEvents.setLayoutParams(layoutParams);
        refreshEvents();
    }

    private View buildBottomBar() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_VOICE);
        linearLayout.setPadding(Theme.dp(this, 8.0f), Theme.dp(this, 6.0f), Theme.dp(this, 8.0f), Theme.dp(this, 10.0f));
        for (int i = MODE_VOICE; i < 4; i += MODE_SCREEN) {
            final int navIdx = i;
            LinearLayout linearLayout2 = new LinearLayout(this);
            linearLayout2.setOrientation(MODE_SCREEN);
            linearLayout2.setGravity(17);
            linearLayout2.setBackground(Theme.bg(Theme.SURFACE, Theme.STROKE, 13.0f, this));
            linearLayout2.setPadding(MODE_VOICE, Theme.dp(this, 8.0f), MODE_VOICE, Theme.dp(this, 8.0f));
            linearLayout2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda17
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$buildBottomBar$0$com_jev_stream_ui_MainActivity(navIdx, view);
                }
            });
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f);
            layoutParams.setMargins(Theme.dp(this, 3.0f), MODE_VOICE, Theme.dp(this, 3.0f), MODE_VOICE);
            linearLayout2.setLayoutParams(layoutParams);
            TextView textViewText = Theme.text(this, "·", 14.0f, Theme.GREEN);
            textViewText.setGravity(17);
            textViewText.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda18
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$buildBottomBar$1$com_jev_stream_ui_MainActivity(navIdx, view);
                }
            });
            linearLayout2.addView(textViewText);
            TextView textViewMedium = Theme.medium(this, "", 9.5f, Theme.TEXT);
            textViewMedium.setGravity(17);
            textViewMedium.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda19
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$buildBottomBar$2$com_jev_stream_ui_MainActivity(navIdx, view);
                }
            });
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams2.topMargin = Theme.dp(this, 2.0f);
            linearLayout2.addView(textViewMedium, layoutParams2);
            this.navIcons[i] = textViewText;
            this.navLabels[i] = textViewMedium;
            this.navBoxes[i] = linearLayout2;
            linearLayout.addView(linearLayout2);
        }
        return linearLayout;
    }

    /* synthetic */ void lambda$buildBottomBar$0$com_jev_stream_ui_MainActivity(int i, View view) {
        onNav(i);
    }

    /* synthetic */ void lambda$buildBottomBar$1$com_jev_stream_ui_MainActivity(int i, View view) {
        onNav(i);
    }

    /* synthetic */ void lambda$buildBottomBar$2$com_jev_stream_ui_MainActivity(int i, View view) {
        onNav(i);
    }

    private void onNav(int i) {
        if (this.mode == 0) {
            if (i == 0) {
                toggleDemo();
                return;
            }
            if (i == MODE_SCREEN) {
                openScenarios();
                return;
            } else if (i == 2) {
                toggleMic();
                return;
            } else {
                openReview();
                return;
            }
        }
        if (i == 0) {
            try {
                startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
                return;
            } catch (Throwable unused) {
                return;
            }
        }
        if (i == MODE_SCREEN) {
            toggleOverlay();
            return;
        }
        if (i == 2) {
            this.bridge.reset();
            this.screenBox.removeAllViews();
            this.screenCards = MODE_VOICE;
            showScreenHint();
            log("读屏记录已清空");
            return;
        }
        openReview();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void setNav(int i, String str, String str2, int i2) {
        this.navIcons[i].setText(str);
        this.navIcons[i].setTextColor(i2);
        this.navLabels[i].setText(str2);
    }

    private void applyMode() {
        styleTabs();
        int i = this.mode;
        int iPendingCount = MODE_VOICE;
        boolean z = i == 0;
        this.voicePanel.setVisibility(z ? MODE_VOICE : 8);
        this.screenPanel.setVisibility(z ? 8 : MODE_VOICE);
        if (z) {
            // 语音模式不叠加读屏悬浮窗，避免自己翻自己；回到读屏页由用户再开
            if (this.bridge.isActive()) {
                this.bridge.setActive(false);
                log("读屏悬浮窗随语音模式暂停");
            }
            setNav(MODE_VOICE, "▶", "演示", Theme.GREEN);
            setNav(MODE_SCREEN, "◱", "场景 " + this.scenarios.get(this.scenarioIdx).key, Theme.BLUE);
            boolean z2 = this.liveMode;
            setNav(2, z2 ? "■" : "●", z2 ? "停止" : "麦克风", Theme.AMBER);
            setNav(3, "⚑", "复核 " + this.pipeline.review().pendingCount(), Theme.RED);
            this.tvSubtitle.setText("决策副驾 · 双轨并行 · 三态门控");
        } else {
            if (this.driver.isRunning()) {
                this.driver.stop();
                this.pipeline.setRunning(false);
                this.pipeView.setRunning(false);
            }
            if (this.liveMode) {
                stopMic();
            }
            setNav(MODE_VOICE, "⚙", "无障碍", Theme.BLUE);
            setNav(MODE_SCREEN, this.bridge.isActive() ? "◉" : "○", this.bridge.isActive() ? "悬浮窗开" : "悬浮窗关", Theme.GREEN);
            setNav(2, "⟳", "清屏", Theme.DIM);
            if (this.bridge.pipeline() != null) {
                iPendingCount = this.bridge.pipeline().review().pendingCount();
            }
            setNav(3, "⚑", "复核 " + iPendingCount, Theme.RED);
            this.tvSubtitle.setText("读屏翻译 · 无障碍采集 · 悬浮窗出译");
            refreshScreenState();
        }
        updateMetrics();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void refreshScreenState() {
        String str;
        boolean z = true;
        if (this.mode != MODE_SCREEN || this.tvAccState == null) {
            return;
        }
        boolean connected = this.bridge.isServiceConnected() || ScreenReaderService.isConnected();
        if (!isAccessibilityEnabled() && !connected) {
            z = false;
        }
        this.tvAccState.setText(z ? "已开启" : "未开启");
        TextView textView = this.tvAccState;
        int i = Theme.GREEN;
        textView.setTextColor(z ? -13248102 : Theme.RED);
        boolean zIsActive = this.bridge.isActive();
        setNav(MODE_SCREEN, zIsActive ? "◉" : "○", zIsActive ? "悬浮窗开" : "悬浮窗关", Theme.GREEN);
        TextView textView2 = (TextView) this.overlayBtn.findViewWithTag("label");
        if (textView2 != null) {
            textView2.setText(zIsActive ? "悬浮窗：开" : "悬浮窗：关");
            if (!zIsActive) {
                i = Theme.DIM;
            }
            textView2.setTextColor(i);
        }
        TextView textView3 = this.tvOverlayState;
        if (connected) {
            str = "服务运行中 · 已翻译 " + this.bridge.translatedCount() + " 段 · 切到别的 App 看悬浮窗";
        } else if (z) {
            str = "无障碍已开启，正在连接读屏服务…";
        } else {
            str = "服务未连接：请到 系统设置 → 无障碍 → 已下载的服务 里打开本应用";
        }
        textView3.setText(str);
    }

    private void doReset() {
        this.pipeline.reset();
        this.pipeline.setRunning(false);
        this.driver.stop();
        this.pipeView.setRunning(false);
        this.pipeView.setGate("", 0.0d);
        setNav(MODE_VOICE, "▶", "演示", Theme.GREEN);
        this.feed.clear();
        this.tvCurSource.setText("等待语音…");
        this.logs.clear();
        refreshEvents();
        log("会话已重置");
    }

    private void toggleDemo() {
        if (this.driver.isRunning()) {
            this.driver.stop();
            this.pipeline.setRunning(false);
            this.pipeView.setRunning(false);
            this.cfg.emitOnlyFinal = false;
            this.pipeline.applyConfig();
            setNav(MODE_VOICE, "▶", "演示", Theme.GREEN);
            log("演示暂停");
            return;
        }
        if (this.liveMode) {
            stopMic();
        }
        DemoScenario demoScenario = this.scenarios.get(this.scenarioIdx);
        this.cfg.targetLang = demoScenario.targetLang;
        // 演示模式按句交付：管线上照常实时跑 JEV/翻译/门控，字幕只出整句，避免半句碎译
        this.cfg.emitOnlyFinal = true;
        this.pipeline.applyConfig();
        this.pipeline.setRunning(true);
        this.pipeView.setRunning(true);
        setNav(MODE_VOICE, "⏸", "暂停", Theme.GREEN);
        this.feed.clear();
        log("▶ 场景 " + demoScenario.name + "（目标 " + langLabel(this.cfg.targetLang) + "）");
        this.driver.start(demoScenario, new Anon2());
    }

    class Anon2 implements DemoDriver.Sink {
        Anon2() {
        }

        @Override // com.jev.stream.pipeline.DemoDriver.Sink
        public void onChunk(String str, int i, boolean z) {
            MainActivity.this.pipeline.pushChunk(str, i, z);
        }

        @Override // com.jev.stream.pipeline.DemoDriver.Sink
        public void onDone() {
            MainActivity.this.h.postDelayed(new Runnable() { // from class: com.jev.stream.ui.MainActivity$2$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    lambda$onDone$0$com_jev_stream_ui_MainActivity$2();
                }
            }, 900L);
        }

        /* synthetic */ void lambda$onDone$0$com_jev_stream_ui_MainActivity$2() {
            MainActivity.this.pipeline.flush();
            MainActivity.this.pipeline.setRunning(false);
            MainActivity.this.pipeView.setRunning(false);
            MainActivity.this.setNav(MainActivity.MODE_VOICE, "▶", "演示", Theme.GREEN);
            MainActivity.this.log("■ 场景结束");
        }
    }

    private void toggleMic() {
        if (this.liveMode) {
            stopMic();
        } else if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, REQ_AUDIO);
        } else {
            startMic();
        }
    }

    @Override // android.app.Activity
    public void onRequestPermissionsResult(int i, String[] strArr, int[] iArr) {
        super.onRequestPermissionsResult(i, strArr, iArr);
        if (i == REQ_AUDIO) {
            if (iArr.length <= 0 || iArr[MODE_VOICE] != 0) {
                Toast.makeText(this, "需要录音权限才能实时同传", MODE_VOICE).show();
            } else {
                startMic();
            }
        }
    }

    private void startMic() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("本机没有可用的语音识别服务")
                    .setMessage("这台设备上没有系统语音识别服务（部分国产 ROM 不带 Google 语音服务）。\n\n可以用右上角 ⌨ 键盘输入，或先用「演示」场景体验同一条 JEV 决策 → 翻译 → 门控管线。")
                    .setPositiveButton("键盘输入", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialogInterface, int i) {
                            openTextInput();
                        }
                    })
                    .setNegativeButton("知道了", null)
                    .show();
            return;
        }
        this.cfg.emitOnlyFinal = false;
        this.pipeline.applyConfig();
        this.driver.stop();
        this.pipeline.setRunning(true);
        this.pipeView.setRunning(true);
        this.liveMode = true;
        this.lastLive = "";
        setNav(MODE_VOICE, "▶", "演示", Theme.GREEN);
        setNav(2, "■", "停止", Theme.AMBER);
        this.feed.clear();
        this.tvMicState.setText("● 聆听中…请开始说话");
        this.tvMicState.setTextColor(Theme.GREEN);
        if (this.cfg.foregroundSession) {
            com.jev.stream.service.InterpreterService.start(this);
        }
        LiveMic liveMic = new LiveMic(this, this.cfg, new Anon3());
        this.mic = liveMic;
        liveMic.setDiagnostics(new LiveMic.Diagnostics() {
            @Override
            public void onRestart(long gapMs, int errorCode) {
                MainActivity.this.pipeline.metrics().recordAsrRestart(gapMs);
                MainActivity.this.asrRestartGapMs = gapMs;
            }

            @Override
            public void onVad(boolean speaking, int silenceMs, double rmsDb, double peakDb) {
                MainActivity.this.vadSpeaking = speaking;
                MainActivity.this.vadSilenceMs = silenceMs;
                MainActivity.this.vadRmsDb = rmsDb;
                MainActivity.this.vadPeakDb = peakDb;
            }
        });
        liveMic.start();
        String asrTag = com.jev.stream.mt.LangNames.asrTag(this.cfg.effectiveAsrLang());
        log("麦克风实时模式启动 · 识别语种 " + (asrTag == null ? "系统默认" : asrTag)
                + " · 常驻采集 " + this.cfg.ringBufferMs + "ms 缓冲");
    }

    class Anon3 implements LiveMic.Listener {
        Anon3() {
        }

        @Override // com.jev.stream.ui.LiveMic.Listener
        public void onPartial(String str, boolean z, int i) {
            if (str == null || str.trim().isEmpty()) {
                return;
            }
            int sil = MainActivity.this.vadSilenceMs > 0 ? MainActivity.this.vadSilenceMs : i;
            MainActivity.this.pipeline.pushTurnText(str, sil, z, true,
                    MainActivity.this.vadRmsDb, 0.0);
            MainActivity mainActivity = MainActivity.this;
            if (z) {
                str = "";
            }
            mainActivity.lastLive = str;
            if (z) {
                MainActivity.this.h.postDelayed(new Runnable() { // from class: com.jev.stream.ui.MainActivity$3$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        lambda$onPartial$0$com_jev_stream_ui_MainActivity$3();
                    }
                }, 1200L);
            }
        }

        /* synthetic */ void lambda$onPartial$0$com_jev_stream_ui_MainActivity$3() {
            MainActivity.this.tvCurSource.setText("等待语音…");
        }

        @Override // com.jev.stream.ui.LiveMic.Listener
        public void onState(String str) {
            MainActivity.this.tvMicState.setText("● " + str);
            MainActivity.this.tvMicState.setTextColor(Theme.GREEN);
        }

        @Override // com.jev.stream.ui.LiveMic.Listener
        public void onError(String str) {
            Toast.makeText(MainActivity.this, str, MainActivity.MODE_VOICE).show();
            MainActivity.this.tvMicState.setText("识别异常：" + Theme.trim(str, 16));
            MainActivity.this.tvMicState.setTextColor(Theme.RED);
            MainActivity.this.log("⚠ " + str + "（可用右上角 ⌨ 键盘输入或演示场景）");
        }

        @Override // com.jev.stream.ui.LiveMic.Listener
        public void onLevel(float f) {
            int i;
            float fMax = Math.max(0.0f, Math.min(1.0f, (f + 2.0f) / 12.0f));
            ViewGroup.LayoutParams layoutParams = MainActivity.this.micLevelBar.getLayoutParams();
            layoutParams.width = Theme.dp(MainActivity.this, 54.0f * fMax);
            MainActivity.this.micLevelBar.setLayoutParams(layoutParams);
            View view = MainActivity.this.micLevelBar;
            if (fMax > 0.75f) {
                i = Theme.RED;
            } else {
                i = fMax > 0.4f ? Theme.GREEN : Theme.BLUE;
            }
            view.setBackground(Theme.pill(i, MainActivity.MODE_VOICE, MainActivity.this));
        }
    }

    private void stopMic() {
        LiveMic liveMic = this.mic;
        if (liveMic != null) {
            liveMic.stop();
        }
        com.jev.stream.service.InterpreterService.stop(this);
        this.mic = null;
        this.liveMode = false;
        setNav(2, "●", "麦克风", Theme.AMBER);
        this.pipeline.setRunning(false);
        this.pipeView.setRunning(false);
        this.tvMicState.setText("麦克风已停止");
        this.tvMicState.setTextColor(Theme.DIM);
        ViewGroup.LayoutParams layoutParams = this.micLevelBar.getLayoutParams();
        layoutParams.width = MODE_VOICE;
        this.micLevelBar.setLayoutParams(layoutParams);
        log("麦克风已停止");
    }

    static /* synthetic */ class Anon6 {
        static final /* synthetic */ int[] $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind;

        static {
            int[] iArr = new int[PipelineEvent.Kind.values().length];
            $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind = iArr;
            try {
                iArr[PipelineEvent.Kind.ASR.ordinal()] = MainActivity.MODE_SCREEN;
            } catch (NoSuchFieldError unused) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.DECISION.ordinal()] = 2;
            } catch (NoSuchFieldError unused2) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.EXPIRED.ordinal()] = 3;
            } catch (NoSuchFieldError unused3) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.CONSTRAINTS.ordinal()] = 4;
            } catch (NoSuchFieldError unused4) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.CANDIDATE.ordinal()] = 5;
            } catch (NoSuchFieldError unused5) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.GATE.ordinal()] = 6;
            } catch (NoSuchFieldError unused6) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.SUBTITLE.ordinal()] = 7;
            } catch (NoSuchFieldError unused7) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.BUFFER.ordinal()] = 8;
            } catch (NoSuchFieldError unused8) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.REVIEW.ordinal()] = 9;
            } catch (NoSuchFieldError unused9) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.SPOKEN.ordinal()] = 10;
            } catch (NoSuchFieldError unused10) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.TTS_MISSING.ordinal()] = 11;
            } catch (NoSuchFieldError unused11) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.STAGE.ordinal()] = 12;
            } catch (NoSuchFieldError unused12) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.INFO.ordinal()] = 13;
            } catch (NoSuchFieldError unused13) {
            }
        }
    }

    @Override // com.jev.stream.pipeline.Pipeline.Listener
    public void onEvent(PipelineEvent pipelineEvent) {
        if (pipelineEvent.kind == PipelineEvent.Kind.VERIFY) {
            if (!"ACCEPT".equals(pipelineEvent.action)) {
                log("检验层 " + pipelineEvent.tag + " " + pipelineEvent.action + "：" + pipelineEvent.text);
            } else {
                this.tvCurSource.setText(pipelineEvent.text2.isEmpty() ? "等待语音…" : pipelineEvent.text2);
            }
            return;
        }
        if (pipelineEvent.kind == PipelineEvent.Kind.CONTEXT) {
            log("上下文 " + pipelineEvent.text);
            return;
        }
        switch (Anon6.$SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[pipelineEvent.kind.ordinal()]) {
            case MODE_SCREEN /* 1 */:
                this.pipeView.onStage("INPUT", "seq" + pipelineEvent.seq + " · " + Theme.trim(pipelineEvent.text, 22));
                this.pipeView.setSeq(pipelineEvent.seq);
                this.tvCurSource.setText(pipelineEvent.text2);
                this.tvSrcLabel.setText("原文 · seq " + pipelineEvent.seq);
                log("[asr] #" + pipelineEvent.seq + " «" + Theme.trim(pipelineEvent.text, 34) + "»");
                break;
            case 2:
                this.pipeView.onStage("JEV", pipelineEvent.tag + "=" + pipelineEvent.text + " " + Theme.f2(pipelineEvent.score));
                log("[jev] " + pipelineEvent.tag + "=" + pipelineEvent.text + " conf=" + Theme.f2(pipelineEvent.score));
                break;
            case 3:
                this.pipeView.onStage("JEV", "decision_expired " + pipelineEvent.tag);
                log("[jev] ⏱ 过期 " + pipelineEvent.tag);
                break;
            case 4:
                log("[约束] " + pipelineEvent.text);
                break;
            case 5:
                this.pipeView.onStage("MT", "q=" + Theme.f2(pipelineEvent.score) + " · " + Theme.trim(pipelineEvent.text, 18));
                log("[mt] #" + pipelineEvent.seq + " " + pipelineEvent.tag + " q=" + Theme.f2(pipelineEvent.score) + " 「" + Theme.trim(pipelineEvent.text, 26) + "」");
                break;
            case 6:
                this.pipeView.setGate(pipelineEvent.action, pipelineEvent.score);
                if (pipelineEvent.tag != null && !pipelineEvent.tag.isEmpty()) {
                    this.variantBySeq.put(Long.valueOf(pipelineEvent.seq), pipelineEvent.tag);
                }
                log("[gate] #" + pipelineEvent.seq + " " + pipelineEvent.action + " " + Theme.f2(pipelineEvent.score) + " — " + pipelineEvent.text);
                break;
            case 7:
                this.feed.add(pipelineEvent.text2, pipelineEvent.text, pipelineEvent.action, pipelineEvent.score, this.variantBySeq.get(Long.valueOf(pipelineEvent.seq)), "WAIT".equals(pipelineEvent.action));
                break;
            case 8:
                log("[buffer] #" + pipelineEvent.seq + " 暂缓播出");
                break;
            case 9:
                log("[review] #" + pipelineEvent.seq + " 进入复核队列");
                this.feed.add(pipelineEvent.text2, pipelineEvent.text, "BLOCK", pipelineEvent.score, "queued", true);
                refreshReviewNav();
                updateMetrics();
                break;
            case 10:
                this.pipeView.onStage("OUT", "#" + pipelineEvent.seq + " 已播出");
                break;
            case 11:
                log("[tts] " + pipelineEvent.text);
                break;
            case 12:
                this.pipeView.onStage(pipelineEvent.tag, pipelineEvent.text);
                break;
            case 13:
                log(pipelineEvent.text);
                break;
        }
    }

    @Override // com.jev.stream.screen.ScreenBridge.Listener
    public void onScreenResult(String str, String str2, String str3, double d, String str4) {
        addScreenCard(str, str2, str3, d);
        if (this.mode == MODE_SCREEN) {
            this.pipeView.setGate(str3, d);
            this.pipeView.onStage("MT", Theme.trim(str2, 22));
        }
    }

    @Override // com.jev.stream.screen.ScreenBridge.Listener
    public void onScreenEvent(String str) {
        log(str);
        if (this.mode == MODE_SCREEN && str.startsWith("[采集]")) {
            this.pipeView.onStage("INPUT", Theme.trim(str.substring(5), 24));
        }
    }

    @Override // com.jev.stream.screen.ScreenBridge.Listener
    public void onServiceState(boolean z) {
        runOnUiThread(new Runnable() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda14
            @Override // java.lang.Runnable
            public final void run() {
                refreshScreenState();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public synchronized void log(String str) {
        String str2 = String.format(Locale.US, "%5.1f ", Double.valueOf((System.currentTimeMillis() % 600000) / 1000.0d));
        this.logs.add(str2 + str);
        while (this.logs.size() > 120) {
            this.logs.remove(MODE_VOICE);
        }
        refreshEvents();
    }

    private void refreshEvents() {
        StringBuilder sb = new StringBuilder();
        for (int iMax = Math.max(MODE_VOICE, this.logs.size() - (this.eventExpanded ? 40 : 5)); iMax < this.logs.size(); iMax += MODE_SCREEN) {
            sb.append(this.logs.get(iMax));
            sb.append('\n');
        }
        this.tvEvents.setText(sb.toString());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateMetrics() {
        double dOverallEce;
        int i;
        Metrics metrics = (this.mode == 0 || this.bridge.metrics() == null) ? this.pipeline.metrics() : this.bridge.metrics();
        if (this.mode == 0) {
            dOverallEce = this.pipeline.jev().calibrator().overallEce();
        } else {
            dOverallEce = this.bridge.jev() == null ? 0.0d : this.bridge.jev().calibrator().overallEce();
        }
        MetricRow metricRow = this.metricRow;
        // 2.1 这里显示的是 gate 决策 - ASR 回调，不含端点检测与 TTS 起播。
        // 现在优先显示真正的端到端（采集 → TTS 首帧）。
        long e2e = metrics.p50EndToEnd();
        long legacy = metrics.p50FirstAudio();
        String str;
        if (e2e > 0L && e2e <= 60000L) {
            str = e2e + "ms";
        } else if (legacy > 0L && legacy <= 60000L) {
            str = legacy + "ms*";
        } else {
            str = "—";
        }
        String strPct = Theme.pct(metrics.gatePassRate());
        double dGatePassRate = metrics.gatePassRate();
        int i2 = Theme.AMBER;
        int i3 = Theme.GREEN;
        if (dGatePassRate > 0.6d) {
            i = -38037;
            i2 = -13248102;
        } else if (metrics.gatePassRate() > 0.35d) {
            i = -38037;
        } else {
            i2 = -38037;
            i = -38037;
        }
        String strF2 = Theme.f2(dOverallEce);
        if (dOverallEce >= 0.08d) {
            i3 = dOverallEce < 0.15d ? -16034 : i;
        }
        metricRow.update(str, Theme.TEXT, strPct, i2, strF2, i3, Theme.pct(metrics.takeoverRate()), Theme.BLUE);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void refreshModelInfo() {
        TrainedModel trainedModel = TrainedModel.get();
        if (trainedModel.isReady()) {
            this.tvModel.setText("训练库 · " + trainedModel.stats());
            this.tvModel.setTextColor(Theme.GREEN);
            this.pipeView.setEngineInfo(engineLabel(), "记忆 " + (trainedModel.tmCount / 1000) + "k");
            return;
        }
        if (trainedModel.isLoading()) {
            this.tvModel.setText("词库加载中…（约 1 秒）");
            this.tvModel.setTextColor(Theme.AMBER);
        } else if (trainedModel.error() != null) {
            this.tvModel.setText("词库异常：" + trainedModel.error());
            this.tvModel.setTextColor(Theme.RED);
        }
    }

    private String engineLabel() {
        if ("http".equals(this.cfg.engine)) {
            return "云端 API";
        }
        return "demo".equals(this.cfg.engine) ? "极简词表" : "训练库 NMT-lite";
    }

    private String langLabel(String str) {
        if ("ta".equals(str)) {
            return "泰米尔语";
        }
        return "en".equals(str) ? "英语" : "中文";
    }

    /** 复核待办数刷新：底部导航与复核 sheet 共用同一数据来源。 */
    private void refreshReviewNav() {
        int pending = 0;
        try {
            if (this.mode == MODE_VOICE) {
                pending = this.pipeline.review().pendingCount();
            } else if (this.bridge.pipeline() != null) {
                pending = this.bridge.pipeline().review().pendingCount();
            }
        } catch (Throwable ignored) {
        }
        setNav(3, "⚑", "复核 " + pending, pending > 0 ? Theme.RED : Theme.DIM);
    }

    /**
     * 键盘输入兜底：没有麦克风、或手机上根本没有系统识别服务时，
     * 也能走同一条 JEV 决策 → 翻译 → 门控 → 输出 管线。
     */
    private void openTextInput() {
        dismissSheet();
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setPadding(MODE_VOICE, Theme.dp(this, 4.0f), MODE_VOICE, MODE_VOICE);
        linearLayout.addView(Theme.text(this,
                "没有麦克风也能测：输入或粘贴一句英文（例如 Can we ship the rollout next week?），会走和语音完全相同的 JEV 判断、翻译与门控管线。",
                10.0f, Theme.DIM));
        final EditText editText = editText("在这里输入或粘贴一句原文…", "");
        editText.setMinLines(2);
        LinearLayout.LayoutParams lpEt = new LinearLayout.LayoutParams(-1, -2);
        lpEt.topMargin = Theme.dp(this, 8.0f);
        linearLayout.addView(editText, lpEt);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(MODE_VOICE);
        row.setPadding(MODE_VOICE, Theme.dp(this, 10.0f), MODE_VOICE, MODE_VOICE);
        TextView go = Theme.medium(this, "翻译这句", 13.0f, Theme.BG);
        go.setGravity(17);
        go.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 11.0f), Theme.dp(this, 18.0f), Theme.dp(this, 11.0f));
        go.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        go.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                String text = editText.getText().toString().trim();
                if (text.isEmpty()) {
                    Toast.makeText(MainActivity.this, "先输入一句原文", Toast.LENGTH_SHORT).show();
                    return;
                }
                dismissSheet();
                runTextInput(text);
            }
        });
        row.addView(go);
        linearLayout.addView(row, new LinearLayout.LayoutParams(-2, -2));
        this.sheet = BottomSheet.show(this, "键盘输入", "文本与语音走同一条管线", linearLayout);
    }

    private void runTextInput(String text) {
        if (this.liveMode) {
            stopMic();
        }
        this.driver.stop();
        this.pipeline.setRunning(true);
        this.pipeView.setRunning(true);
        this.feed.clear();
        setNav(MODE_VOICE, "▶", "演示", Theme.GREEN);
        log("⌨ 键盘输入：" + Theme.trim(text, 40));
        this.pipeline.pushTurnText(text, 900, true);
        this.h.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    MainActivity.this.pipeline.flush();
                } catch (Throwable ignored) {
                }
                MainActivity.this.pipeline.setRunning(false);
                MainActivity.this.pipeView.setRunning(false);
            }
        }, 2200L);
    }

    private void openScenarios() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setPadding(MODE_VOICE, Theme.dp(this, 6.0f), MODE_VOICE, Theme.dp(this, 10.0f));
        int i = MODE_VOICE;
        while (i < this.scenarios.size()) {
            final int idx = i;
            final DemoScenario demoScenario = this.scenarios.get(i);
            boolean z = i == this.scenarioIdx;
            LinearLayout linearLayout2 = new LinearLayout(this);
            linearLayout2.setOrientation(MODE_SCREEN);
            int iBlend = Theme.SURFACE;
            if (z) {
                iBlend = Theme.blend(Theme.SURFACE, Theme.BLUE, 0.14f);
            }
            int iBlend2 = Theme.STROKE;
            if (z) {
                iBlend2 = Theme.blend(Theme.STROKE, Theme.BLUE, 0.55f);
            }
            linearLayout2.setBackground(Theme.bg(iBlend, iBlend2, 12.0f, this));
            linearLayout2.setPadding(Theme.dp(this, 14.0f), Theme.dp(this, 11.0f), Theme.dp(this, 14.0f), Theme.dp(this, 11.0f));
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
            layoutParams.setMargins(Theme.dp(this, 14.0f), Theme.dp(this, 4.0f), Theme.dp(this, 14.0f), Theme.dp(this, 4.0f));
            linearLayout2.setLayoutParams(layoutParams);
            LinearLayout linearLayout3 = new LinearLayout(this);
            linearLayout3.setOrientation(MODE_VOICE);
            linearLayout3.setGravity(16);
            linearLayout3.addView(Theme.medium(this, demoScenario.name, 12.5f, Theme.TEXT), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
            linearLayout3.addView(Theme.text(this, "→ " + langLabel(demoScenario.targetLang), 9.0f, Theme.BLUE));
            linearLayout2.addView(linearLayout3);
            TextView textViewText = Theme.text(this, demoScenario.desc, 9.8f, Theme.DIM);
            textViewText.setLineSpacing(Theme.dp(this, 2.0f), 1.0f);
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams2.topMargin = Theme.dp(this, 4.0f);
            linearLayout2.addView(textViewText, layoutParams2);
            linearLayout2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda12
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$openScenarios$0$com_jev_stream_ui_MainActivity(idx, demoScenario, view);
                }
            });
            linearLayout.addView(linearLayout2);
            i += MODE_SCREEN;
        }
        this.sheet = BottomSheet.show(this, "演示场景", "五个场景分别触发不同的 JEV 决策与门控路径", linearLayout);
    }

    /* synthetic */ void lambda$openScenarios$0$com_jev_stream_ui_MainActivity(int i, DemoScenario demoScenario, View view) {
        this.scenarioIdx = i;
        this.cfg.targetLang = demoScenario.targetLang;
        com.jev.stream.model.ConfigStore.save(this, this.cfg);
        this.pipeline.applyConfig();
        setNav(MODE_SCREEN, "◱", "场景 " + demoScenario.key, Theme.BLUE);
        this.pipeline.reset();
        this.feed.clear();
        log("切换场景 → " + demoScenario.name);
        dismissSheet();
    }

    private void openSettings() {
        String strStats;
        LinearLayout linearLayout = new LinearLayout(this);
        int i = MODE_SCREEN;
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.addView(sectionTitle("环境自检"));
        View.OnClickListener onClickListener = new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda6
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$openSettings$0$com_jev_stream_ui_MainActivity(view);
            }
        };
        int i2 = Theme.GREEN;
        linearLayout.addView(BottomSheet.row(this, "实时语音与引擎检查", "麦克风权限 / 识别服务 / TTS 语音包 / 训练库 / 无障碍", actionBtnSmall("运行自检", Theme.GREEN, onClickListener)));
        linearLayout.addView(sectionTitle("翻译引擎"));
        final String[] strArr = {this.cfg.engine};
        LinearLayout linearLayout2 = new LinearLayout(this);
        int i3 = MODE_VOICE;
        linearLayout2.setOrientation(MODE_VOICE);
        linearLayout2.setPadding(Theme.dp(this, 18.0f), MODE_VOICE, Theme.dp(this, 18.0f), Theme.dp(this, 8.0f));
        final TextView textViewChip = BottomSheet.chip(this, "内置训练库", "trained".equals(strArr[MODE_VOICE]), Theme.GREEN);
        final TextView textViewChip2 = BottomSheet.chip(this, "极简词表", "demo".equals(strArr[MODE_VOICE]), Theme.AMBER);
        final TextView textViewChip3 = BottomSheet.chip(this, "云端 API", "http".equals(strArr[MODE_VOICE]), Theme.BLUE);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-2, -2);
        layoutParams.rightMargin = Theme.dp(this, 8.0f);
        linearLayout2.addView(textViewChip, layoutParams);
        linearLayout2.addView(textViewChip2, layoutParams);
        linearLayout2.addView(textViewChip3, layoutParams);
        linearLayout.addView(linearLayout2);
        TrainedModel trainedModel = TrainedModel.get();
        if (trainedModel.isReady()) {
            strStats = trainedModel.stats();
        } else {
            strStats = trainedModel.isLoading() ? "加载中…" : "未加载";
        }
        linearLayout.addView(BottomSheet.row(this, "词库内容", strStats, null));
        linearLayout.addView(sectionTitle("目标语言"));
        final String[] strArr2 = {this.cfg.targetLang};
        LinearLayout linearLayout3 = new LinearLayout(this);
        linearLayout3.setOrientation(MODE_VOICE);
        linearLayout3.setPadding(Theme.dp(this, 18.0f), MODE_VOICE, Theme.dp(this, 18.0f), Theme.dp(this, 8.0f));
        final String[] strArr3 = {"zh", "ta", "en"};
        int i4 = 3;
        final TextView[] textViewArr = new TextView[3];
        while (i3 < i4) {
            int i5 = i;
            TextView textViewChip4 = BottomSheet.chip(this, langLabel(strArr3[i3]), strArr2[MODE_VOICE].equals(strArr3[i3]), i2);
            textViewArr[i3] = textViewChip4;
            LinearLayout linearLayout4 = linearLayout3;
            final int i6 = i3;
            textViewChip4.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda7
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$openSettings$1$com_jev_stream_ui_MainActivity(strArr2, strArr3, i6, textViewArr, view);
                }
            });
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams2.rightMargin = Theme.dp(this, 8.0f);
            linearLayout4.addView(textViewArr[i6], layoutParams2);
            i3 = i6 + MODE_SCREEN;
            linearLayout3 = linearLayout4;
            i4 = 3;
            i = i5;
            i2 = Theme.GREEN;
        }
        final String[] strArr4 = strArr2;
        int i7 = i4;
        int i8 = i;
        linearLayout.addView(linearLayout3);
        linearLayout.addView(sectionTitle("门控阈值"));
        double d = this.cfg.gateHigh;
        double d2 = this.cfg.gateMid;
        double d3 = this.cfg.jevWeight;
        final double[] dArr = new double[i7];
        dArr[MODE_VOICE] = d;
        dArr[i8] = d2;
        dArr[2] = d3;
        final String[] strArr5 = {"PASS 阈值（越高越保守）", "WAIT 阈值（低于它转 BLOCK）", "JEV 权重（决策话语权）"};
        int i9 = MODE_VOICE;
        while (i9 < i7) {
            LinearLayout linearLayout5 = new LinearLayout(this);
            linearLayout5.setOrientation(i8);
            linearLayout5.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 6.0f), Theme.dp(this, 18.0f), Theme.dp(this, 2.0f));
            final TextView textViewMedium = Theme.medium(this, strArr5[i9] + "   " + Theme.f2(dArr[i9]), 11.5f, Theme.TEXT);
            linearLayout5.addView(textViewMedium);
            SeekBar seekBar = new SeekBar(this);
            seekBar.setMax(100);
            seekBar.setProgress((int) Math.round(dArr[i9] * 100.0d));
            final int sliderIdx = i9;
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { // from class: com.jev.stream.ui.MainActivity.4

                @Override // android.widget.SeekBar.OnSeekBarChangeListener
                public void onStartTrackingTouch(SeekBar seekBar2) {
                }

                @Override // android.widget.SeekBar.OnSeekBarChangeListener
                public void onStopTrackingTouch(SeekBar seekBar2) {
                }

                @Override // android.widget.SeekBar.OnSeekBarChangeListener
                public void onProgressChanged(SeekBar seekBar2, int i10, boolean z) {
                    double[] dArr2 = dArr;
                    int i11 = sliderIdx;
                    double d4 = ((double) i10) / 100.0d;
                    dArr2[i11] = d4;
                    textViewMedium.setText(strArr5[i11] + "   " + Theme.f2(d4));
                }
            });
            linearLayout5.addView(seekBar);
            linearLayout.addView(linearLayout5);
            i9 += MODE_SCREEN;
            i7 = 3;
            i8 = MODE_SCREEN;
        }
        final Switch r3 = new Switch(this);
        r3.setChecked(this.cfg.jevEnabled);
        linearLayout.addView(BottomSheet.row(this, "JEV 决策轨道", "关闭后门控退化为纯置信度策略", r3));
        final Switch r4 = new Switch(this);
        r4.setChecked(this.cfg.ttsEnabled);
        linearLayout.addView(BottomSheet.row(this, "流式 TTS 播报", "关闭后只出字幕", r4));
        linearLayout.addView(sectionTitle("云端引擎（可选）"));
        final EditText editText = editText("Base URL，如 https://api.openai.com/v1", this.cfg.apiBase);
        final EditText editText2 = editText("API Key", this.cfg.apiKey);
        final EditText editText3 = editText("模型名，如 gpt-4o-mini", this.cfg.apiModel);
        linearLayout.addView(editText);
        linearLayout.addView(editText2);
        linearLayout.addView(editText3);
        TextView textViewMedium2 = Theme.medium(this, "应用设置", 12.5f, Theme.BG);
        textViewMedium2.setGravity(17);
        textViewMedium2.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        textViewMedium2.setPadding(MODE_VOICE, Theme.dp(this, 12.0f), MODE_VOICE, Theme.dp(this, 12.0f));
        LinearLayout.LayoutParams layoutParams3 = new LinearLayout.LayoutParams(-1, -2);
        layoutParams3.setMargins(Theme.dp(this, 16.0f), Theme.dp(this, 14.0f), Theme.dp(this, 16.0f), Theme.dp(this, 8.0f));
        textViewMedium2.setLayoutParams(layoutParams3);
        textViewMedium2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda8
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$openSettings$2$com_jev_stream_ui_MainActivity(dArr, r3, r4, strArr4, editText, editText2, editText3, strArr, view);
            }
        });
        linearLayout.addView(textViewMedium2);
        textViewChip.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda9
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$openSettings$3$com_jev_stream_ui_MainActivity(strArr, textViewChip, textViewChip2, textViewChip3, view);
            }
        });
        textViewChip2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda10
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$openSettings$4$com_jev_stream_ui_MainActivity(strArr, textViewChip, textViewChip2, textViewChip3, view);
            }
        });
        textViewChip3.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda11
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$openSettings$5$com_jev_stream_ui_MainActivity(strArr, textViewChip, textViewChip2, textViewChip3, view);
            }
        });
        this.sheet = BottomSheet.show(this, "运行参数", "调阈值可以直接观察门控怎么变", linearLayout);
    }

    /* synthetic */ void lambda$openSettings$0$com_jev_stream_ui_MainActivity(View view) {
        dismissSheet();
        openSelfCheck();
    }

    /* synthetic */ void lambda$openSettings$1$com_jev_stream_ui_MainActivity(String[] strArr, String[] strArr2, int i, TextView[] textViewArr, View view) {
        strArr[MODE_VOICE] = strArr2[i];
        for (int i2 = MODE_VOICE; i2 < strArr2.length; i2 += MODE_SCREEN) {
            styleChip(textViewArr[i2], strArr[MODE_VOICE].equals(strArr2[i2]), Theme.GREEN);
        }
    }

    /* synthetic */ void lambda$openSettings$2$com_jev_stream_ui_MainActivity(double[] dArr, Switch r10, Switch r11, String[] strArr, EditText editText, EditText editText2, EditText editText3, String[] strArr2, View view) {
        this.cfg.gateHigh = Math.max(0.3d, dArr[MODE_VOICE]);
        SessionConfig sessionConfig = this.cfg;
        sessionConfig.gateMid = Math.min(dArr[MODE_SCREEN], sessionConfig.gateHigh - 0.05d);
        this.cfg.jevWeight = dArr[2];
        this.cfg.jevEnabled = r10.isChecked();
        this.cfg.ttsEnabled = r11.isChecked();
        this.cfg.targetLang = strArr[MODE_VOICE];
        String strTrim = editText.getText().toString().trim();
        this.cfg.apiBase = strTrim;
        this.cfg.apiKey = editText2.getText().toString().trim();
        this.cfg.apiModel = editText3.getText().toString().trim();
        String str = "http";
        if ("".equals(strTrim)) {
            str = "http".equals(strArr2[MODE_VOICE]) ? "trained" : strArr2[MODE_VOICE];
        }
        this.cfg.engine = str;
        com.jev.stream.model.ConfigStore.save(this, this.cfg);
        this.pipeline.rebuildEngine();
        this.pipeline.startTts();
        this.pipeline.applyConfig();
        SessionConfig sessionConfigConfig = this.bridge.config();
        if (sessionConfigConfig != null) {
            sessionConfigConfig.targetLang = this.cfg.targetLang;
            sessionConfigConfig.gateHigh = this.cfg.gateHigh;
            sessionConfigConfig.gateMid = this.cfg.gateMid;
            sessionConfigConfig.jevWeight = this.cfg.jevWeight;
            sessionConfigConfig.jevEnabled = this.cfg.jevEnabled;
            sessionConfigConfig.engine = this.cfg.engine;
            sessionConfigConfig.apiBase = this.cfg.apiBase;
            sessionConfigConfig.apiKey = this.cfg.apiKey;
            sessionConfigConfig.apiModel = this.cfg.apiModel;
            com.jev.stream.model.ConfigStore.save(this, sessionConfigConfig);
            if (this.bridge.pipeline() != null) {
                this.bridge.pipeline().rebuildEngine();
                this.bridge.pipeline().applyConfig();
            }
        }
        this.pipeView.setEngineInfo(engineLabel(), "");
        log("设置已应用 · 引擎 " + engineLabel() + " · 目标 " + langLabel(this.cfg.targetLang) + " · high=" + Theme.f2(this.cfg.gateHigh));
        dismissSheet();
    }

    /* synthetic */ void lambda$openSettings$3$com_jev_stream_ui_MainActivity(String[] strArr, TextView textView, TextView textView2, TextView textView3, View view) {
        strArr[MODE_VOICE] = "trained";
        styleChip(textView, true, Theme.GREEN);
        styleChip(textView2, false, Theme.GREEN);
        styleChip(textView3, false, Theme.GREEN);
    }

    /* synthetic */ void lambda$openSettings$4$com_jev_stream_ui_MainActivity(String[] strArr, TextView textView, TextView textView2, TextView textView3, View view) {
        strArr[MODE_VOICE] = "demo";
        styleChip(textView, false, Theme.GREEN);
        styleChip(textView2, true, Theme.GREEN);
        styleChip(textView3, false, Theme.GREEN);
    }

    /* synthetic */ void lambda$openSettings$5$com_jev_stream_ui_MainActivity(String[] strArr, TextView textView, TextView textView2, TextView textView3, View view) {
        strArr[MODE_VOICE] = "http";
        styleChip(textView, false, Theme.GREEN);
        styleChip(textView2, false, Theme.GREEN);
        styleChip(textView3, true, Theme.GREEN);
    }

    private boolean hasNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean notificationsEnabled() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            return nm != null && nm.areNotificationsEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    private void openSelfCheck() {
        String strStats;
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setPadding(MODE_VOICE, Theme.dp(this, 8.0f), MODE_VOICE, Theme.dp(this, 12.0f));
        boolean z = checkSelfPermission("android.permission.RECORD_AUDIO") == 0;
        boolean zIsRecognitionAvailable = SpeechRecognizer.isRecognitionAvailable(this);
        TrainedModel trainedModel = TrainedModel.get();
        boolean z2 = (isAccessibilityEnabled() || ScreenReaderService.isConnected());
        if (trainedModel.isReady()) {
            strStats = trainedModel.stats();
        } else {
            strStats = trainedModel.isLoading() ? "加载中" : "未加载";
        }
        // 前端检验层：开播前自检改由 Preflight 聚合，区分阻断与告警
        com.jev.stream.verify.Preflight.Input pin = new com.jev.stream.verify.Preflight.Input();
        pin.micPermission = z;
        pin.recognizerAvailable = zIsRecognitionAvailable;
        pin.asrLanguageSet = com.jev.stream.mt.LangNames.asrTag(this.cfg.effectiveAsrLang()) != null;
        pin.ttsReady = this.pipeline.ttsReady();
        pin.modelReady = trainedModel.isReady();
        pin.network = hasNetwork();
        pin.streamingEngine = this.cfg.usesNetworkEngine();
        pin.foregroundService = com.jev.stream.service.InterpreterService.isRunning();
        pin.micOccupied = MicProbe.isRunning();
        pin.peakDb = this.vadPeakDb;
        pin.audioLostSamples = this.mic == null ? 0L : this.mic.audioLostSamples();
        pin.notificationPermission = notificationsEnabled();
        com.jev.stream.verify.Preflight pf = new com.jev.stream.verify.Preflight(pin);
        for (com.jev.stream.verify.Preflight.Item it : pf.items()) {
            addCheck(linearLayout, it.label, it.level != com.jev.stream.verify.Preflight.Level.BLOCK,
                    (it.level == com.jev.stream.verify.Preflight.Level.WARN ? "⚠ " : "") + it.detail);
        }
        addCheck(linearLayout, "开播就绪", pf.canStart(), pf.summary());
        addCheck(linearLayout, "无障碍服务", z2, z2 ? "已开启，读屏翻译可用" : "未开启（读屏翻译需要它）");
        addCheck(linearLayout, "训练库", trainedModel.isReady(), strStats);
        addCheck(linearLayout, "目标语言 / 识别语种", true,
                langLabel(this.cfg.targetLang) + " ← " + (pin.asrLanguageSet
                        ? com.jev.stream.mt.LangNames.asrTag(this.cfg.effectiveAsrLang()) : "系统默认"));
        // 检验层运行统计
        com.jev.stream.verify.InputGate g = this.pipeline.inputGate();
        addCheck(linearLayout, "检验层拦截", true,
                "通过 " + g.acceptedCount() + " / 总 " + g.total()
                        + " · 改写 " + g.rewriteCount()
                        + " · 规则命中 " + g.counters().toString());
        // 上下文层状态
        com.jev.stream.context.ContextStore cs = this.pipeline.context();
        addCheck(linearLayout, "上下文窗口", true,
                "话轮 " + cs.turnCount() + "/" + this.cfg.maxContextTurns
                        + " · 术语 " + cs.glossary().size()
                        + " · 锁定语种 " + (cs.lockedLang() == null ? "未锁定" : cs.lockedLang()));
        addCheck(linearLayout, "已提交译文前缀", true,
                cs.committedTarget().isEmpty() ? "（空）"
                        : (cs.committedTarget().length() > 40
                            ? cs.committedTarget().substring(0, 40) + "…" : cs.committedTarget()));
        addCheck(linearLayout, "采集/VAD", this.mic == null || this.mic.captureRunning(),
                String.format(java.util.Locale.US, "电平 %.0fdB · 静音 %dms · 丢样 %d · 识别重启 %d(均 %dms)",
                        this.vadRmsDb, this.vadSilenceMs,
                        this.mic == null ? 0L : this.mic.audioLostSamples(),
                        this.mic == null ? 0L : this.mic.restarts(),
                        this.mic == null ? 0L : this.mic.avgRestartGapMs()));
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_SCREEN);
        linearLayout2.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 14.0f), Theme.dp(this, 18.0f), Theme.dp(this, 4.0f));
        LinearLayout linearLayout3 = new LinearLayout(this);
        linearLayout3.setOrientation(MODE_VOICE);
        linearLayout3.setGravity(16);
        linearLayout3.addView(Theme.medium(this, "麦克风探针", 11.5f, Theme.TEXT), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        final TextView textViewText = Theme.text(this, "未测试", 9.2f, Theme.DIM);
        linearLayout3.addView(textViewText);
        linearLayout2.addView(linearLayout3);
        FrameLayout frameLayout = new FrameLayout(this);
        frameLayout.setBackground(Theme.pill(-15326662, MODE_VOICE, this));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, Theme.dp(this, 6.0f));
        layoutParams.topMargin = Theme.dp(this, 8.0f);
        linearLayout2.addView(frameLayout, layoutParams);
        final View view = new View(this);
        view.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        frameLayout.addView(view, new FrameLayout.LayoutParams(Theme.dp(this, 0.0f), Theme.dp(this, 6.0f)));
        View viewActionBtnSmall = actionBtnSmall("测 3 秒（不依赖识别服务）", Theme.GREEN, new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda20
            @Override // android.view.View.OnClickListener
            public final void onClick(View view2) {
                lambda$openSelfCheck$0$com_jev_stream_ui_MainActivity(textViewText, view, view2);
            }
        });
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
        layoutParams2.topMargin = Theme.dp(this, 9.0f);
        linearLayout2.addView(viewActionBtnSmall, layoutParams2);
        linearLayout.addView(linearLayout2);
        TextView textViewText2 = Theme.text(this, "语音链路验证方法：\n1. 点「麦克风」，对着手机说一句英文，原文会实时出现在「原文」框里；\n2. 句末停顿后译文进入下方气泡，PASS 会同时朗读；\n3. 若原文一直不出现，说明系统识别服务不可用（部分机型需装 Google 语音服务或厂商语音引擎）。", 9.6f, Theme.DIM);
        textViewText2.setLineSpacing(Theme.dp(this, 3.0f), 1.0f);
        textViewText2.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 12.0f), Theme.dp(this, 18.0f), MODE_VOICE);
        linearLayout.addView(textViewText2);
        this.sheet = BottomSheet.show(this, "环境自检", "确认语音与读屏两条链路的前提条件", linearLayout);
    }

    /* synthetic */ void lambda$openSelfCheck$0$com_jev_stream_ui_MainActivity(TextView textView, View view, View view2) {
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, REQ_AUDIO);
        } else {
            if (MicProbe.isRunning()) {
                return;
            }
            textView.setText("采集中…说话试试");
            textView.setTextColor(Theme.AMBER);
            MicProbe.start(new Anon5(this, view, textView), 3000L);
        }
    }

    class Anon5 implements MicProbe.Listener {
        final /* synthetic */ MainActivity this$0;
        final /* synthetic */ View val$levelBar;
        final /* synthetic */ TextView val$probeResult;

        Anon5(MainActivity mainActivity, View view, TextView textView) {
            this.val$levelBar = view;
            this.val$probeResult = textView;
            this.this$0 = mainActivity;
        }

        @Override // com.jev.stream.ui.MicProbe.Listener
        public void onLevel(final float f) {
            MainActivity mainActivity = this.this$0;
            final View view = this.val$levelBar;
            mainActivity.runOnUiThread(new Runnable() { // from class: com.jev.stream.ui.MainActivity$5$$ExternalSyntheticLambda1
                @Override // java.lang.Runnable
                public final void run() {
                    lambda$onLevel$0$com_jev_stream_ui_MainActivity$5(f, view);
                }
            });
        }

        /* synthetic */ void lambda$onLevel$0$com_jev_stream_ui_MainActivity$5(float f, View view) {
            int i;
            float fMax = Math.max(0.0f, Math.min(1.0f, (f + 60.0f) / 60.0f));
            int i2 = (int) (this.this$0.getResources().getDisplayMetrics().widthPixels * 0.62f * fMax);
            ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
            layoutParams.width = Math.max(Theme.dp(this.this$0, 2.0f), i2);
            view.setLayoutParams(layoutParams);
            if (fMax > 0.75f) {
                i = Theme.RED;
            } else {
                i = fMax > 0.35f ? Theme.GREEN : Theme.BLUE;
            }
            view.setBackground(Theme.pill(i, MainActivity.MODE_VOICE, this.this$0));
        }

        @Override // com.jev.stream.ui.MicProbe.Listener
        public void onResult(final boolean z, float f, final String str) {
            MainActivity mainActivity = this.this$0;
            final TextView textView = this.val$probeResult;
            mainActivity.runOnUiThread(new Runnable() { // from class: com.jev.stream.ui.MainActivity$5$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    lambda$onResult$0(textView, str, z);
                }
            });
        }

        /* synthetic */ void lambda$onResult$0(TextView textView, String str, boolean z) {
            textView.setText(str);
            textView.setTextColor(z ? Theme.GREEN : Theme.RED);
        }
    }

    private void addCheck(LinearLayout linearLayout, String str, boolean z, String str2) {
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(MODE_VOICE);
        linearLayout2.setGravity(16);
        linearLayout2.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 8.0f), Theme.dp(this, 18.0f), Theme.dp(this, 8.0f));
        TextView textViewText = Theme.text(this, z ? "✓" : "✕", 13.0f, z ? Theme.GREEN : Theme.RED);
        textViewText.setWidth(Theme.dp(this, 22.0f));
        linearLayout2.addView(textViewText);
        LinearLayout linearLayout3 = new LinearLayout(this);
        linearLayout3.setOrientation(MODE_SCREEN);
        linearLayout3.setLayoutParams(new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
        linearLayout3.addView(Theme.medium(this, str, 11.5f, Theme.TEXT));
        TextView textViewText2 = Theme.text(this, str2, 9.5f, Theme.DIM);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-2, -2);
        layoutParams.topMargin = Theme.dp(this, 1.0f);
        linearLayout3.addView(textViewText2, layoutParams);
        linearLayout2.addView(linearLayout3);
        linearLayout.addView(linearLayout2);
    }

    private LinearLayout actionBtnSmall(String str, int i, View.OnClickListener onClickListener) {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setGravity(17);
        linearLayout.setBackground(Theme.pill(Theme.blend(Theme.SURFACE2, i, 0.18f), Theme.blend(Theme.STROKE, i, 0.5f), this));
        linearLayout.setPadding(Theme.dp(this, 13.0f), Theme.dp(this, 8.0f), Theme.dp(this, 13.0f), Theme.dp(this, 8.0f));
        linearLayout.setOnClickListener(onClickListener);
        linearLayout.addView(Theme.medium(this, str, 10.5f, i));
        return linearLayout;
    }

    private void styleChip(TextView textView, boolean z, int i) {
        textView.setTextColor(z ? i : Theme.DIM);
        int iBlend = z ? Theme.blend(Theme.SURFACE2, i, 0.22f) : Theme.SURFACE;
        int iBlend2 = Theme.STROKE;
        if (z) {
            iBlend2 = Theme.blend(Theme.STROKE, i, 0.6f);
        }
        textView.setBackground(Theme.pill(iBlend, iBlend2, this));
    }

    private TextView sectionTitle(String str) {
        TextView textViewMedium = Theme.medium(this, str, 10.5f, Theme.DIM);
        textViewMedium.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 14.0f), Theme.dp(this, 18.0f), Theme.dp(this, 6.0f));
        return textViewMedium;
    }

    private EditText editText(String str, String str2) {
        EditText editText = new EditText(this);
        editText.setHint(str);
        if (str2 == null) {
            str2 = "";
        }
        editText.setText(str2);
        editText.setTextColor(Theme.TEXT);
        editText.setHintTextColor(Theme.FAINT);
        editText.setTextSize(11.5f);
        editText.setSingleLine(true);
        editText.setInputType(MODE_SCREEN);
        editText.setBackground(Theme.bg(Theme.SURFACE, Theme.STROKE, 10.0f, this));
        editText.setPadding(Theme.dp(this, 12.0f), Theme.dp(this, 9.0f), Theme.dp(this, 12.0f), Theme.dp(this, 9.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 16.0f), Theme.dp(this, 4.0f), Theme.dp(this, 16.0f), Theme.dp(this, 4.0f));
        editText.setLayoutParams(layoutParams);
        return editText;
    }

    private void openReview() {
        List<ReviewQueue.Item> arrayList;
        if (this.mode == 0) {
            arrayList = this.pipeline.review().pending();
        } else {
            arrayList = this.bridge.pipeline() == null ? new ArrayList<>() : this.bridge.pipeline().review().pending();
        }
        LinearLayout linearLayout = new LinearLayout(this);
        int i = MODE_SCREEN;
        linearLayout.setOrientation(MODE_SCREEN);
        int iDp = Theme.dp(this, 6.0f);
        int iDp2 = Theme.dp(this, 10.0f);
        int i2 = MODE_VOICE;
        linearLayout.setPadding(MODE_VOICE, iDp, MODE_VOICE, iDp2);
        float f = 4.0f;
        float f2 = 11.0f;
        if (arrayList.isEmpty()) {
            TextView textViewText = Theme.text(this, "当前没有待复核内容。\n\nBLOCK 的句子会进到这里，确认后才播出——\n这就是「低置信不直接播出」的兜底。", 11.0f, Theme.DIM);
            textViewText.setPadding(Theme.dp(this, 18.0f), Theme.dp(this, 10.0f), Theme.dp(this, 18.0f), Theme.dp(this, 10.0f));
            textViewText.setLineSpacing(Theme.dp(this, 4.0f), 1.0f);
            linearLayout.addView(textViewText);
            this.sheet = BottomSheet.show(this, "人工复核", "0 条待处理", linearLayout);
            return;
        }
        for (final ReviewQueue.Item item : arrayList) {
            LinearLayout linearLayout2 = new LinearLayout(this);
            linearLayout2.setOrientation(i);
            linearLayout2.setBackground(Theme.bg(Theme.SURFACE, Theme.blend(Theme.STROKE, Theme.RED, 0.4f), 12.0f, this));
            linearLayout2.setPadding(Theme.dp(this, 14.0f), Theme.dp(this, f2), Theme.dp(this, 14.0f), Theme.dp(this, f2));
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
            layoutParams.setMargins(Theme.dp(this, 14.0f), Theme.dp(this, f), Theme.dp(this, 14.0f), Theme.dp(this, f));
            linearLayout2.setLayoutParams(layoutParams);
            LinearLayout linearLayout3 = new LinearLayout(this);
            linearLayout3.setOrientation(i2);
            linearLayout3.setGravity(16);
            linearLayout3.addView(Theme.mono(this, "#" + item.seq + " · " + Theme.f2(item.score), 9.0f, Theme.RED), new LinearLayout.LayoutParams(MODE_VOICE, -2, 1.0f));
            linearLayout3.addView(Theme.text(this, Theme.trim(item.reason, 22), 8.5f, Theme.DIM));
            linearLayout2.addView(linearLayout3);
            linearLayout2.addView(Theme.text(this, Theme.trim(item.source, 90), 9.5f, Theme.FAINT));
            linearLayout2.addView(Theme.text(this, item.candidate, 13.0f, Theme.TEXT));
            LinearLayout linearLayout4 = new LinearLayout(this);
            linearLayout4.setOrientation(MODE_VOICE);
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-1, -2);
            layoutParams2.topMargin = Theme.dp(this, 9.0f);
            linearLayout2.addView(linearLayout4, layoutParams2);
            TextView textViewSmallBtn = smallBtn("通过并播出", Theme.GREEN);
            textViewSmallBtn.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda1
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$openReview$0$com_jev_stream_ui_MainActivity(item, view);
                }
            });
            TextView textViewSmallBtn2 = smallBtn("改写", Theme.BLUE);
            textViewSmallBtn2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda2
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$openReview$1$com_jev_stream_ui_MainActivity(item, view);
                }
            });
            TextView textViewSmallBtn3 = smallBtn("忽略", Theme.DIM);
            textViewSmallBtn3.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda3
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    lambda$openReview$2$com_jev_stream_ui_MainActivity(item, view);
                }
            });
            LinearLayout.LayoutParams layoutParams3 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams3.rightMargin = Theme.dp(this, 7.0f);
            linearLayout4.addView(textViewSmallBtn, layoutParams3);
            linearLayout4.addView(textViewSmallBtn2, layoutParams3);
            linearLayout4.addView(textViewSmallBtn3);
            linearLayout.addView(linearLayout2);
            i2 = MODE_VOICE;
            i = MODE_SCREEN;
            f = 4.0f;
            f2 = 11.0f;
        }
        this.sheet = BottomSheet.show(this, "人工复核", arrayList.size() + " 条待处理", linearLayout);
    }

    /* synthetic */ void lambda$openReview$0$com_jev_stream_ui_MainActivity(ReviewQueue.Item item, View view) {
        resolveReview(item, "approve", null);
    }

    /* synthetic */ void lambda$openReview$1$com_jev_stream_ui_MainActivity(ReviewQueue.Item item, View view) {
        editReview(item);
    }

    /* synthetic */ void lambda$openReview$2$com_jev_stream_ui_MainActivity(ReviewQueue.Item item, View view) {
        resolveReview(item, "reject", null);
    }

    private void resolveReview(ReviewQueue.Item item, String str, String str2) {
        if (this.mode == 0) {
            if ("approve".equals(str)) {
                this.pipeline.router().approve(item.id);
            } else if ("reject".equals(str)) {
                this.pipeline.router().reject(item.id);
            } else {
                this.pipeline.router().edit(item.id, str2);
            }
        } else if (this.bridge.pipeline() != null) {
            if ("approve".equals(str)) {
                this.bridge.pipeline().router().approve(item.id);
            } else if ("reject".equals(str)) {
                this.bridge.pipeline().router().reject(item.id);
            } else {
                this.bridge.pipeline().router().edit(item.id, str2);
            }
        }
        log("复核处理：" + str + " seq=" + item.seq);
        refreshReviewNav();
        dismissSheet();
    }

    private void editReview(final ReviewQueue.Item item) {
        final EditText editText = editText("修改译文", item.candidate);
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(MODE_SCREEN);
        linearLayout.setPadding(MODE_VOICE, Theme.dp(this, 8.0f), MODE_VOICE, MODE_VOICE);
        linearLayout.addView(Theme.text(this, "原文：" + Theme.trim(item.source, 60), 9.5f, Theme.DIM));
        linearLayout.addView(editText);
        TextView textViewMedium = Theme.medium(this, "保存", 12.0f, Theme.BG);
        textViewMedium.setGravity(17);
        textViewMedium.setBackground(Theme.pill(Theme.GREEN, MODE_VOICE, this));
        textViewMedium.setPadding(MODE_VOICE, Theme.dp(this, 11.0f), MODE_VOICE, Theme.dp(this, 11.0f));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(Theme.dp(this, 16.0f), Theme.dp(this, 12.0f), Theme.dp(this, 16.0f), Theme.dp(this, 10.0f));
        textViewMedium.setLayoutParams(layoutParams);
        textViewMedium.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.MainActivity$$ExternalSyntheticLambda13
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                lambda$editReview$0$com_jev_stream_ui_MainActivity(item, editText, view);
            }
        });
        linearLayout.addView(textViewMedium);
        dismissSheet();
        this.sheet = BottomSheet.show(this, "改写译文", "seq " + item.seq, linearLayout);
    }

    /* synthetic */ void lambda$editReview$0$com_jev_stream_ui_MainActivity(ReviewQueue.Item item, EditText editText, View view) {
        resolveReview(item, "edit", editText.getText().toString());
    }

    private TextView smallBtn(String str, int i) {
        TextView textViewMedium = Theme.medium(this, str, 10.5f, i);
        textViewMedium.setGravity(17);
        textViewMedium.setPadding(Theme.dp(this, 12.0f), Theme.dp(this, 7.0f), Theme.dp(this, 12.0f), Theme.dp(this, 7.0f));
        textViewMedium.setBackground(Theme.pill(Theme.blend(Theme.SURFACE2, i, 0.16f), Theme.blend(Theme.STROKE, i, 0.5f), this));
        return textViewMedium;
    }

    private void dismissSheet() {
        Dialog dialog = this.sheet;
        if (dialog != null && dialog.isShowing()) {
            this.sheet.dismiss();
        }
        this.sheet = null;
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        refreshScreenState();
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        super.onDestroy();
        this.h.removeCallbacksAndMessages(null);
        this.driver.stop();
        LiveMic liveMic = this.mic;
        if (liveMic != null) {
            liveMic.stop();
        }
        com.jev.stream.service.InterpreterService.stop(this);
        dismissSheet();
        this.bridge.setListener(null);
        this.pipeline.shutdown();
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        Dialog dialog = this.sheet;
        if (dialog != null && dialog.isShowing()) {
            dismissSheet();
        } else {
            super.onBackPressed();
        }
    }
}
