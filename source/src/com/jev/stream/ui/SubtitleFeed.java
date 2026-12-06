package com.jev.stream.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* JADX INFO: loaded from: classes.dex */
public class SubtitleFeed {
    private static final int MAX = 40;
    private final LinearLayout box;
    private int count = 0;
    private final Context ctx;
    private final ScrollView scroll;

    public SubtitleFeed(Context context, LinearLayout linearLayout, ScrollView scrollView) {
        this.ctx = context;
        this.box = linearLayout;
        this.scroll = scrollView;
    }

    public void clear() {
        this.box.removeAllViews();
        this.count = 0;
        showEmptyHint();
    }

    public void showEmptyHint() {
        if (this.box.getChildCount() > 0) {
            return;
        }
        LinearLayout linearLayout = new LinearLayout(this.ctx);
        linearLayout.setTag("hint");
        linearLayout.setOrientation(1);
        linearLayout.setGravity(17);
        linearLayout.setPadding(Theme.dp(this.ctx, 16.0f), Theme.dp(this.ctx, 26.0f), Theme.dp(this.ctx, 16.0f), Theme.dp(this.ctx, 26.0f));
        TextView textViewMedium = Theme.medium(this.ctx, "点下方「演示」开始同传", 13.0f, Theme.DIM);
        textViewMedium.setGravity(17);
        linearLayout.addView(textViewMedium);
        TextView textViewText = Theme.text(this.ctx, "JEV 只做决策，不生成译文；\n低置信的句子不会直接播出。", 10.5f, Theme.FAINT);
        textViewText.setGravity(17);
        textViewText.setLineSpacing(Theme.dp(this.ctx, 3.0f), 1.0f);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-2, -2);
        layoutParams.topMargin = Theme.dp(this.ctx, 8.0f);
        linearLayout.addView(textViewText, layoutParams);
        this.box.addView(linearLayout);
    }

    public void add(String str, String str2, String str3, double d, String str4, boolean z) {
        if (this.box.getChildCount() > 0 && "hint".equals(this.box.getChildAt(0).getTag())) {
            this.box.removeViewAt(0);
        }
        int iActionColor = Theme.actionColor(str3);
        LinearLayout linearLayout = new LinearLayout(this.ctx);
        linearLayout.setOrientation(0);
        int i = z ? -15985630 : Theme.SURFACE;
        int iBlend = Theme.STROKE;
        if (!z) {
            iBlend = Theme.blend(Theme.STROKE, iActionColor, 0.45f);
        }
        linearLayout.setBackground(Theme.bg(i, iBlend, 12.0f, this.ctx));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.setMargins(0, Theme.dp(this.ctx, 3.0f), 0, Theme.dp(this.ctx, 3.0f));
        linearLayout.setLayoutParams(layoutParams);
        View view = new View(this.ctx);
        view.setBackgroundColor(z ? -11772555 : iActionColor);
        LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(Theme.dp(this.ctx, 3.0f), -1);
        layoutParams2.setMargins(Theme.dp(this.ctx, 1.0f), Theme.dp(this.ctx, 9.0f), 0, Theme.dp(this.ctx, 9.0f));
        linearLayout.addView(view, layoutParams2);
        LinearLayout linearLayout2 = new LinearLayout(this.ctx);
        linearLayout2.setOrientation(1);
        linearLayout2.setPadding(Theme.dp(this.ctx, 11.0f), Theme.dp(this.ctx, 9.0f), Theme.dp(this.ctx, 11.0f), Theme.dp(this.ctx, 8.0f));
        linearLayout.addView(linearLayout2, new LinearLayout.LayoutParams(0, -2, 1.0f));
        if (str != null && !str.trim().isEmpty()) {
            linearLayout2.addView(Theme.text(this.ctx, Theme.trim(str, 120), 9.5f, Theme.FAINT));
        }
        String str5 = "";
        TextView textViewText = Theme.text(this.ctx, str2 == null ? "" : str2, 14.5f, z ? -5259823 : Theme.TEXT);
        textViewText.setLineSpacing(Theme.dp(this.ctx, 2.5f), 1.0f);
        LinearLayout.LayoutParams layoutParams3 = new LinearLayout.LayoutParams(-1, -2);
        layoutParams3.topMargin = Theme.dp(this.ctx, 3.0f);
        linearLayout2.addView(textViewText, layoutParams3);
        LinearLayout linearLayout3 = new LinearLayout(this.ctx);
        linearLayout3.setOrientation(0);
        linearLayout3.setGravity(16);
        LinearLayout.LayoutParams layoutParams4 = new LinearLayout.LayoutParams(-1, -2);
        layoutParams4.topMargin = Theme.dp(this.ctx, 6.0f);
        linearLayout2.addView(linearLayout3, layoutParams4);
        String str6 = str3 == null ? "" : str3;
        if (str4 != null && !str4.isEmpty()) {
            str5 = " · " + str4;
        }
        TextView textViewText2 = Theme.text(this.ctx, str6 + str5 + " · " + Theme.f2(d), 8.2f, Theme.blend(Theme.DIM, iActionColor, 0.6f));
        textViewText2.setTypeface(Typeface.MONOSPACE);
        linearLayout3.addView(textViewText2);
        linearLayout3.addView(new View(this.ctx), new LinearLayout.LayoutParams(0, 1, 1.0f));
        LinearLayout linearLayout4 = new LinearLayout(this.ctx);
        linearLayout4.setOrientation(0);
        linearLayout4.setBackground(Theme.pill(-15326662, 0, this.ctx));
        LinearLayout.LayoutParams layoutParams5 = new LinearLayout.LayoutParams(Theme.dp(this.ctx, 46.0f), Theme.dp(this.ctx, 3.0f));
        layoutParams5.leftMargin = Theme.dp(this.ctx, 8.0f);
        linearLayout4.setLayoutParams(layoutParams5);
        float fMax = (float) Math.max(0.05d, Math.min(1.0d, d));
        View view2 = new View(this.ctx);
        view2.setBackground(Theme.pill(iActionColor, 0, this.ctx));
        View view3 = new View(this.ctx);
        linearLayout4.addView(view2, new LinearLayout.LayoutParams(0, -1, fMax));
        linearLayout4.addView(view3, new LinearLayout.LayoutParams(0, -1, 1.0f - fMax));
        linearLayout3.addView(linearLayout4);
        this.box.addView(linearLayout);
        this.count++;
        while (this.count > MAX && this.box.getChildCount() > MAX) {
            this.box.removeViewAt(0);
            this.count--;
        }
        this.scroll.post(new Runnable() { // from class: com.jev.stream.ui.SubtitleFeed$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                lambda$add$0$com_jev_stream_ui_SubtitleFeed();
            }
        });
    }

    /* synthetic */ void lambda$add$0$com_jev_stream_ui_SubtitleFeed() {
        this.scroll.fullScroll(130);
    }
}
