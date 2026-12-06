package com.jev.stream.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* JADX INFO: loaded from: classes.dex */
public final class BottomSheet {
    private BottomSheet() {
    }

    public static Dialog show(Activity activity, String str, String str2, View view) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(1);
        LinearLayout linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(1);
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(-16051424);
        float fDp = Theme.dp(activity, 20.0f);
        gradientDrawable.setCornerRadii(new float[]{fDp, fDp, fDp, fDp, 0.0f, 0.0f, 0.0f, 0.0f});
        linearLayout.setBackground(gradientDrawable);
        View view2 = new View(activity);
        view2.setBackground(Theme.pill(-14009771, 0, activity));
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(Theme.dp(activity, 38.0f), Theme.dp(activity, 4.0f));
        layoutParams.topMargin = Theme.dp(activity, 9.0f);
        layoutParams.gravity = 1;
        linearLayout.addView(view2, layoutParams);
        LinearLayout linearLayout2 = new LinearLayout(activity);
        linearLayout2.setOrientation(0);
        linearLayout2.setGravity(16);
        linearLayout2.setPadding(Theme.dp(activity, 18.0f), Theme.dp(activity, 12.0f), Theme.dp(activity, 10.0f), Theme.dp(activity, 6.0f));
        LinearLayout linearLayout3 = new LinearLayout(activity);
        linearLayout3.setOrientation(1);
        linearLayout3.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
        linearLayout3.addView(Theme.medium(activity, str, 15.0f, Theme.TEXT));
        if (str2 != null && !str2.isEmpty()) {
            TextView textViewText = Theme.text(activity, str2, 9.5f, Theme.DIM);
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams2.topMargin = Theme.dp(activity, 2.0f);
            linearLayout3.addView(textViewText, layoutParams2);
        }
        linearLayout2.addView(linearLayout3);
        TextView textViewText2 = Theme.text(activity, "✕", 15.0f, Theme.DIM);
        textViewText2.setGravity(17);
        textViewText2.setWidth(Theme.dp(activity, 40.0f));
        textViewText2.setHeight(Theme.dp(activity, 40.0f));
        textViewText2.setOnClickListener(new View.OnClickListener() { // from class: com.jev.stream.ui.BottomSheet$$ExternalSyntheticLambda0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view3) {
                dialog.dismiss();
            }
        });
        linearLayout2.addView(textViewText2);
        linearLayout.addView(linearLayout2);
        linearLayout.addView(Theme.divider(activity, Theme.STROKE));
        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(false);
        scrollView.addView(view);
        linearLayout.addView(scrollView, new LinearLayout.LayoutParams(-1, (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.62f)));
        linearLayout.addView(new View(activity), new LinearLayout.LayoutParams(-1, Theme.dp(activity, 14.0f)));
        dialog.setContentView(linearLayout);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setLayout(-1, -2);
            window.setGravity(80);
            window.addFlags(2);
            window.setDimAmount(0.62f);
        }
        dialog.show();
        linearLayout.setTranslationY(Theme.dp(activity, 70.0f));
        linearLayout.setAlpha(0.0f);
        linearLayout.animate().translationY(0.0f).alpha(1.0f).setDuration(230L).start();
        return dialog;
    }

    public static LinearLayout row(Activity activity, String str, String str2, View view) {
        LinearLayout linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(0);
        linearLayout.setGravity(16);
        linearLayout.setPadding(Theme.dp(activity, 18.0f), Theme.dp(activity, 11.0f), Theme.dp(activity, 18.0f), Theme.dp(activity, 11.0f));
        LinearLayout linearLayout2 = new LinearLayout(activity);
        linearLayout2.setOrientation(1);
        linearLayout2.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
        linearLayout2.addView(Theme.medium(activity, str, 12.5f, Theme.TEXT));
        if (str2 != null && !str2.isEmpty()) {
            TextView textViewText = Theme.text(activity, str2, 9.5f, Theme.DIM);
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-2, -2);
            layoutParams.topMargin = Theme.dp(activity, 2.0f);
            linearLayout2.addView(textViewText, layoutParams);
        }
        linearLayout.addView(linearLayout2);
        if (view != null) {
            linearLayout.addView(view);
        }
        return linearLayout;
    }

    public static TextView chip(Activity activity, String str, boolean z, int i) {
        TextView textViewMedium = Theme.medium(activity, str, 11.0f, z ? i : Theme.DIM);
        textViewMedium.setGravity(17);
        textViewMedium.setPadding(Theme.dp(activity, 13.0f), Theme.dp(activity, 7.0f), Theme.dp(activity, 13.0f), Theme.dp(activity, 7.0f));
        int iBlend = z ? Theme.blend(Theme.SURFACE2, i, 0.22f) : Theme.SURFACE;
        int iBlend2 = Theme.STROKE;
        if (z) {
            iBlend2 = Theme.blend(Theme.STROKE, i, 0.6f);
        }
        textViewMedium.setBackground(Theme.pill(iBlend, iBlend2, activity));
        return textViewMedium;
    }
}
