package com.jev.stream.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/* JADX INFO: loaded from: classes.dex */
public final class Theme {
    public static final int AMBER = -16034;
    public static final int BG = -16315372;
    public static final int BLUE = -11756801;
    public static final int CYAN = -12988200;
    public static final int DIM = -8745818;
    public static final int FAINT = -11772555;
    public static final int GREEN = -13248102;
    public static final int PURPLE = -5796870;
    public static final int RED = -38037;
    public static final int STROKE = -14799806;
    public static final int SURFACE = -15854042;
    public static final int SURFACE2 = -15524045;
    public static final int TEXT = -1445380;

    private Theme() {
    }

    public static int dp(Context context, float f) {
        return (int) ((f * context.getResources().getDisplayMetrics().density) + 0.5f);
    }

    public static float sp(Context context, float f) {
        return TypedValue.applyDimension(2, f, context.getResources().getDisplayMetrics());
    }

    public static GradientDrawable bg(int i, int i2, float f, Context context) {
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(i);
        gradientDrawable.setCornerRadius(dp(context, f));
        if (i2 != 0) {
            gradientDrawable.setStroke(Math.max(1, dp(context, 1.0f)), i2);
        }
        return gradientDrawable;
    }

    public static GradientDrawable pill(int i, int i2, Context context) {
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(i);
        gradientDrawable.setCornerRadius(dp(context, 999.0f));
        if (i2 != 0) {
            gradientDrawable.setStroke(Math.max(1, dp(context, 1.0f)), i2);
        }
        return gradientDrawable;
    }

    public static TextView text(Context context, String str, float f, int i) {
        TextView textView = new TextView(context);
        textView.setText(str);
        textView.setTextSize(f);
        textView.setTextColor(i);
        return textView;
    }

    public static TextView medium(Context context, String str, float f, int i) {
        TextView textViewText = text(context, str, f, i);
        textViewText.setTypeface(Typeface.create("sans-serif-medium", 0));
        return textViewText;
    }

    public static TextView mono(Context context, String str, float f, int i) {
        TextView textViewText = text(context, str, f, i);
        textViewText.setTypeface(Typeface.MONOSPACE);
        return textViewText;
    }

    public static View divider(Context context, int i) {
        View view = new View(context);
        view.setBackgroundColor(i);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(context, 1.0f))));
        return view;
    }

    public static View spacer(Context context, int i) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(context, i)));
        return view;
    }

    public static int blend(int i, int i2, float f) {
        int iRed = Color.red(i);
        int iGreen = Color.green(i);
        int iBlue = Color.blue(i);
        return Color.rgb((int) (iRed + ((Color.red(i2) - iRed) * f)), (int) (iGreen + ((Color.green(i2) - iGreen) * f)), (int) (iBlue + ((Color.blue(i2) - iBlue) * f)));
    }

    public static int actionColor(String str) {
        if (str == null) {
            return DIM;
        }
        str.hashCode();
        switch (str) {
            case "MANUAL":
                return BLUE;
            case "PASS":
                return GREEN;
            case "WAIT":
                return AMBER;
            case "BLOCK":
                return RED;
            default:
                return DIM;
        }
    }

    public static String f2(double d) {
        return String.format(Locale.US, "%.2f", Double.valueOf(d));
    }

    public static String pct(double d) {
        return Math.round(d * 100.0d) + "%";
    }

    public static String trim(String str, int i) {
        if (str == null) {
            return "";
        }
        String strReplace = str.replace('\n', ' ');
        if (strReplace.length() <= i) {
            return strReplace;
        }
        return strReplace.substring(0, i - 1) + "…";
    }
}
