package com.jev.stream.mt;

import java.util.Locale;

/**
 * 语种标签到人类可读名与 Locale 的映射。
 *
 * 2.1 把目标语言写死：HttpTranslationEngine 里是
 * `"ta".equals(targetLang) ? "Tamil" : "Simplified Chinese"`，
 * TrainedTranslationEngine 里是 `"ta" ? "ta" : "zh"`，
 * 于是设置页选 en 得到的是中文。这里集中处理。
 */
public final class LangNames {

    private LangNames() {
    }

    public static String englishName(String code) {
        if (code == null) {
            return "Simplified Chinese";
        }
        switch (code) {
            case "zh":
                return "Simplified Chinese";
            case "en":
                return "English";
            case "ta":
                return "Tamil";
            case "ja":
                return "Japanese";
            case "ko":
                return "Korean";
            case "hi":
                return "Hindi";
            case "ar":
                return "Arabic";
            case "ru":
                return "Russian";
            case "th":
                return "Thai";
            case "vi":
                return "Vietnamese";
            case "es":
                return "Spanish";
            case "fr":
                return "French";
            case "de":
                return "German";
            default:
                return code;
        }
    }

    public static String label(String code) {
        if (code == null) {
            return "\u4e2d\u6587";
        }
        switch (code) {
            case "zh":
                return "\u4e2d\u6587";
            case "en":
                return "English";
            case "ta":
                return "\u0ba4\u0bae\u0bbf\u0bb4\u0bcd";
            case "ja":
                return "\u65e5\u672c\u8a9e";
            case "ko":
                return "\ud55c\uad6d\uc5b4";
            case "hi":
                return "\u0939\u093f\u0928\u094d\u0926\u0940";
            case "ar":
                return "\u0627\u0644\u0639\u0631\u0628\u064a\u0629";
            case "ru":
                return "\u0420\u0443\u0441\u0441\u043a\u0438\u0439";
            default:
                return code;
        }
    }

    public static Locale locale(String code) {
        if (code == null) {
            return Locale.CHINA;
        }
        switch (code) {
            case "en":
                return Locale.US;
            case "ja":
                return Locale.JAPAN;
            case "ko":
                return Locale.KOREA;
            case "ta":
                return new Locale("ta", "IN");
            case "hi":
                return new Locale("hi", "IN");
            case "ar":
                return new Locale("ar");
            case "ru":
                return new Locale("ru");
            case "th":
                return new Locale("th");
            case "vi":
                return new Locale("vi");
            case "es":
                return new Locale("es");
            case "fr":
                return Locale.FRANCE;
            case "de":
                return Locale.GERMANY;
            case "zh":
            default:
                return Locale.CHINA;
        }
    }

    /** 送给 SpeechRecognizer 的 BCP-47 标签。2.1 从未下发过识别语种。 */
    public static String asrTag(String code) {
        if (code == null) {
            return null;
        }
        switch (code) {
            case "zh":
                return "zh-CN";
            case "en":
                return "en-US";
            case "ja":
                return "ja-JP";
            case "ko":
                return "ko-KR";
            case "ta":
                return "ta-IN";
            case "hi":
                return "hi-IN";
            case "ar":
                return "ar";
            case "ru":
                return "ru-RU";
            case "th":
                return "th-TH";
            case "vi":
                return "vi-VN";
            case "es":
                return "es-ES";
            case "fr":
                return "fr-FR";
            case "de":
                return "de-DE";
            default:
                return code;
        }
    }
}
