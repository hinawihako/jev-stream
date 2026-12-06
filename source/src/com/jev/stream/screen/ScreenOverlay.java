package com.jev.stream.screen;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.jev.stream.ui.Theme;
import java.util.Locale;

/**
 * 读屏悬浮窗（2.2.1）。
 *
 * 产品要求：字幕区域背景全透明，只保留不透明的字幕文字；
 * 因此窗口拆成两层：
 *   1) 字幕层：MATCH_PARENT、背景透明、FLAG_NOT_TOUCHABLE（点击穿透，不挡下面的 App）；
 *   2) 小把手：右下角一颗半透明胶囊，负责拖动与关闭（只有它接收触摸）。
 * 文字用阴影保证在浅色/深色页面上都能看清。
 */
public class ScreenOverlay {
    private static final int TYPE_OVERLAY = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    private static final int FLAGS_SUBTITLE = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
    private static final int FLAGS_HANDLE = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
    private static final int SHADOW = 0xE6000000;

    private TextView tvBadge;
    private TextView tvDst;
    private TextView tvSrc;
    private final AccessibilityService svc;
    private final WindowManager wm;
    private LinearLayout root;
    private LinearLayout handle;
    private WindowManager.LayoutParams lp;
    private WindowManager.LayoutParams hlp;
    private boolean showing = false;
    private long lastUpdate = 0;

    public ScreenOverlay(AccessibilityService accessibilityService) {
        this.svc = accessibilityService;
        this.wm = (WindowManager) accessibilityService.getSystemService("window");
    }

    private int dp(float f) {
        return (int) ((f * this.svc.getResources().getDisplayMetrics().density) + 0.5f);
    }

    public boolean isShowing() {
        return this.showing;
    }

    public void show() {
        if (this.showing) {
            return;
        }
        try {
            // ---- 字幕层：全透明、不可触摸 ----
            LinearLayout box = new LinearLayout(this.svc);
            this.root = box;
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0x00000000);
            box.setPadding(dp(18.0f), dp(4.0f), dp(78.0f), dp(6.0f));

            TextView src = new TextView(this.svc);
            this.tvSrc = src;
            src.setTextColor(0xD9E7EDF7);
            src.setTextSize(2, 11.0f);
            src.setMaxLines(2);
            src.setShadowLayer(dp(3.0f), 0.0f, dp(1.0f), SHADOW);
            src.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            box.addView(src);

            TextView dst = new TextView(this.svc);
            this.tvDst = dst;
            dst.setTextColor(0xFFFFFFFF);
            dst.setTextSize(2, 19.0f);
            dst.setLineSpacing(dp(3.0f), 1.0f);
            dst.setMaxLines(5);
            dst.setShadowLayer(dp(5.0f), 0.0f, dp(2.0f), SHADOW);
            dst.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            dst.setPadding(0, dp(3.0f), 0, 0);
            box.addView(dst);

            TextView badge = new TextView(this.svc);
            this.tvBadge = badge;
            badge.setTextColor(0xCC9AA7BC);
            badge.setTextSize(2, 9.0f);
            badge.setTypeface(Typeface.MONOSPACE);
            badge.setPadding(0, dp(2.0f), 0, 0);
            box.addView(badge);

            WindowManager.LayoutParams subtitleLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    TYPE_OVERLAY, FLAGS_SUBTITLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            this.lp = subtitleLp;
            subtitleLp.gravity = android.view.Gravity.BOTTOM;
            subtitleLp.y = dp(84.0f);
            subtitleLp.x = 0;
            this.wm.addView(this.root, subtitleLp);

            // ---- 把手：半透明胶囊，唯一可触摸区域 ----
            LinearLayout chip = new LinearLayout(this.svc);
            this.handle = chip;
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(android.view.Gravity.CENTER_VERTICAL);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(0x66000000);
            chipBg.setCornerRadius(dp(999.0f));
            chipBg.setStroke(dp(1.0f), 0x33FFFFFF);
            chip.setBackground(chipBg);
            chip.setPadding(dp(10.0f), dp(5.0f), dp(10.0f), dp(5.0f));

            TextView label = new TextView(this.svc);
            label.setText("JEV");
            label.setTextColor(0xCCE8EEF8);
            label.setTextSize(2, 9.5f);
            label.setTypeface(Typeface.create("sans-serif-medium", 0));
            chip.addView(label);

            TextView close = new TextView(this.svc);
            close.setText("  ✕");
            close.setTextColor(0xCCE8EEF8);
            close.setTextSize(2, 11.0f);
            close.setPadding(dp(4.0f), 0, 0, 0);
            close.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    hide();
                }
            });
            chip.addView(close);

            final float[] downY = new float[1];
            final int[] startY = new int[1];
            final boolean[] moved = new boolean[1];
            label.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View view, MotionEvent motionEvent) {
                    int action = motionEvent.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        downY[0] = motionEvent.getRawY();
                        startY[0] = ScreenOverlay.this.lp.y;
                        moved[0] = false;
                        return true;
                    }
                    if (action == MotionEvent.ACTION_MOVE) {
                        int delta = (int) (motionEvent.getRawY() - downY[0]);
                        if (Math.abs(delta) > 4) {
                            moved[0] = true;
                        }
                        ScreenOverlay.this.lp.y = Math.max(0, startY[0] - delta);
                        ScreenOverlay.this.hlp.y = ScreenOverlay.this.lp.y;
                        try {
                            ScreenOverlay.this.wm.updateViewLayout(ScreenOverlay.this.root, ScreenOverlay.this.lp);
                            ScreenOverlay.this.wm.updateViewLayout(ScreenOverlay.this.handle, ScreenOverlay.this.hlp);
                        } catch (Throwable ignored) {
                        }
                        return true;
                    }
                    return action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
                }
            });

            WindowManager.LayoutParams handleLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    TYPE_OVERLAY, FLAGS_HANDLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            this.hlp = handleLp;
            handleLp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
            handleLp.y = dp(84.0f);
            handleLp.x = dp(8.0f);
            this.wm.addView(this.handle, handleLp);

            this.showing = true;
        } catch (Throwable t) {
            hide();
        }
    }

    public void hide() {
        if (!this.showing) {
            return;
        }
        try {
            if (this.root != null) {
                this.wm.removeView(this.root);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (this.handle != null) {
                this.wm.removeView(this.handle);
            }
        } catch (Throwable ignored) {
        }
        this.root = null;
        this.handle = null;
        this.showing = false;
    }

    /** 收到一条完整译文/复核结果。 */
    public void update(String source, String target, String action, double score) {
        if (!this.showing) {
            return;
        }
        try {
            if (this.tvSrc != null) {
                this.tvSrc.setText(source == null ? "" : source);
            }
            if (this.tvDst != null) {
                if ("BLOCK".equals(action)) {
                    // 低置信内容不把没把握的译文摆在屏幕上，避免误导读者
                    this.tvDst.setText("低置信 · 已转人工复核");
                    this.tvDst.setTextColor(0xFFF0B4B4);
                } else {
                    this.tvDst.setText(target == null ? "" : target);
                    this.tvDst.setTextColor(0xFFFFFFFF);
                }
            }
            if (this.tvBadge != null) {
                int color;
                if ("PASS".equals(action)) {
                    color = Theme.GREEN;
                } else if ("WAIT".equals(action)) {
                    color = Theme.AMBER;
                } else {
                    color = "BLOCK".equals(action) ? Theme.RED : 0xCC9AA7BC;
                }
                this.tvBadge.setTextColor(color);
                String a = action == null ? "" : action;
                this.tvBadge.setText(a + " · " + String.format(Locale.US, "%.2f", Double.valueOf(score)));
            }
            this.lastUpdate = System.currentTimeMillis();
        } catch (Throwable ignored) {
        }
    }

    /** 新采集到文本，等待翻译。 */
    public void setPending(String source) {
        if (!this.showing) {
            return;
        }
        try {
            if (this.tvSrc != null) {
                this.tvSrc.setText(source == null ? "" : source);
            }
            if (this.tvDst != null) {
                this.tvDst.setText("翻译中…");
                this.tvDst.setTextColor(0xD9E8EEF8);
            }
            if (this.tvBadge != null) {
                this.tvBadge.setText("…");
                this.tvBadge.setTextColor(0xCC9AA7BC);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 门控状态变化（WAIT/BLOCK 不会立即产出译文，需要给用户一个交代）。 */
    public void setGateState(String action, double score) {
        if (!this.showing || this.tvDst == null) {
            return;
        }
        try {
            String a = action == null ? "" : action;
            if ("WAIT".equals(action)) {
                this.tvDst.setText("缓冲中，等待上下文…");
                this.tvDst.setTextColor(0xCCE8EEF8);
            } else if ("BLOCK".equals(action)) {
                this.tvDst.setText("低置信，已转人工复核");
                this.tvDst.setTextColor(0xFFF0A8A8);
            } else {
                return;
            }
            if (this.tvBadge != null) {
                this.tvBadge.setTextColor("WAIT".equals(action) ? Theme.AMBER : Theme.RED);
                this.tvBadge.setText(a + " · " + String.format(Locale.US, "%.2f", Double.valueOf(score)));
            }
        } catch (Throwable ignored) {
        }
    }
}
