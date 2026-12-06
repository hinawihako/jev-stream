package com.jev.stream.ui;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

/* JADX INFO: loaded from: classes.dex */
public class MetricRow extends LinearLayout {
    private static final String[] LABELS = {"首包 P50", "门控 PASS", "ECE 校准", "人工接管"};
    private final TextView[] label;
    private final TextView[] value;

    public MetricRow(Context context) {
        super(context);
        this.value = new TextView[4];
        this.label = new TextView[4];
        setOrientation(0);
        int iDp = Theme.dp(context, 5.0f);
        setPadding(iDp, 0, iDp, 0);
        for (int i = 0; i < 4; i++) {
            LinearLayout linearLayout = new LinearLayout(context);
            linearLayout.setOrientation(1);
            linearLayout.setGravity(17);
            linearLayout.setBackground(Theme.bg(Theme.SURFACE, Theme.STROKE, 11.0f, context));
            linearLayout.setPadding(Theme.dp(context, 4.0f), Theme.dp(context, 7.0f), Theme.dp(context, 4.0f), Theme.dp(context, 7.0f));
            this.value[i] = Theme.medium(context, "—", 13.0f, Theme.TEXT);
            this.value[i].setGravity(17);
            this.label[i] = Theme.text(context, LABELS[i], 8.2f, Theme.DIM);
            this.label[i].setGravity(17);
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-2, -2);
            layoutParams.topMargin = Theme.dp(context, 2.0f);
            linearLayout.addView(this.value[i]);
            linearLayout.addView(this.label[i], layoutParams);
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(0, -1, 1.0f);
            layoutParams2.setMargins(Theme.dp(context, 2.0f), 0, Theme.dp(context, 2.0f), 0);
            addView(linearLayout, layoutParams2);
        }
    }

    public void update(String str, int i, String str2, int i2, String str3, int i3, String str4, int i4) {
        this.value[0].setText(str);
        this.value[0].setTextColor(i);
        this.value[1].setText(str2);
        this.value[1].setTextColor(i2);
        this.value[2].setText(str3);
        this.value[2].setTextColor(i3);
        this.value[3].setText(str4);
        this.value[3].setTextColor(i4);
    }

    public void setLabel(int i, String str) {
        if (i < 0 || i >= 4) {
            return;
        }
        this.label[i].setText(str);
    }
}
