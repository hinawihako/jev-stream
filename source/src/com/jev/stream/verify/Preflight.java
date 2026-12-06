package com.jev.stream.verify;

import java.util.ArrayList;
import java.util.List;

/**
 * 开播前自检聚合（前端检验层的"可用性"部分）。
 *
 * 2.1 的自检只有一个麦克风电平探针，而且它独占 AudioRecord，会和识别器抢麦。
 * 这里把所有开播必需条件聚成一张可判定的清单，区分 BLOCK（不满足就不能开播）
 * 与 WARN（能开播但质量不保证），并给出一个总体就绪判断。
 */
public final class Preflight {

    public enum Level {
        OK, WARN, BLOCK
    }

    public static final class Item {
        public final String key;
        public final String label;
        public final Level level;
        public final String detail;

        public Item(String key, String label, Level level, String detail) {
            this.key = key;
            this.label = label;
            this.level = level;
            this.detail = detail == null ? "" : detail;
        }
    }

    public static final class Input {
        public boolean micPermission;
        public boolean notificationPermission = true;
        public boolean recognizerAvailable;
        public boolean asrLanguageSet;       // 是否已把识别语种下发
        public boolean ttsReady;
        public boolean ttsLangSupported = true;
        public boolean modelReady;           // 离线模型是否装载
        public boolean network;              // 流式引擎需要
        public boolean streamingEngine;      // 是否选了联网流式引擎
        public boolean foregroundService;    // 前台服务是否已起
        public boolean micOccupied;          // 麦克风被别的采集占用
        public double peakDb = -99.0;
        public double clipRate = 0.0;
        public long audioLostSamples = 0L;
    }

    private final List<Item> items = new ArrayList<Item>();

    public Preflight(Input in) {
        add("mic_perm", "录音权限", in.micPermission ? Level.OK : Level.BLOCK,
                in.micPermission ? "已授予" : "未授予，无法采集");
        add("recognizer", "语音识别服务", in.recognizerAvailable ? Level.OK : Level.BLOCK,
                in.recognizerAvailable ? "可用" : "本机无可用识别服务");
        add("asr_lang", "识别语种下发", in.asrLanguageSet ? Level.OK : Level.WARN,
                in.asrLanguageSet ? "已显式下发" : "未下发，将跟随系统语言（跨语种准确率会明显下降）");
        add("capture", "采集通道", in.micOccupied ? Level.WARN : Level.OK,
                in.micOccupied ? "麦克风被占用，自检与识别不要同时跑" : "常驻采集 + 环形缓冲");
        if (in.micPermission) {
            Level lv = in.peakDb <= -45.0 ? Level.WARN : Level.OK;
            add("level", "输入电平", lv, String.format("峰值 %.0f dB", in.peakDb)
                    + (in.clipRate > 0.02 ? String.format("，削波 %.1f%%", in.clipRate * 100) : ""));
        }
        add("audio_loss", "音频连续性", in.audioLostSamples > 0 ? Level.WARN : Level.OK,
                in.audioLostSamples > 0 ? ("缓冲溢出 " + in.audioLostSamples + " 样本") : "无丢样");
        if (in.streamingEngine) {
            add("network", "网络（流式引擎）", in.network ? Level.OK : Level.BLOCK,
                    in.network ? "可用" : "不可用，流式翻译无法工作");
        } else {
            add("model", "离线模型", in.modelReady ? Level.OK : Level.WARN,
                    in.modelReady ? "已装载" : "未装载完成，译文会退化为原文直通");
        }
        add("tts", "语音合成", in.ttsReady ? (in.ttsLangSupported ? Level.OK : Level.WARN) : Level.WARN,
                !in.ttsReady ? "未就绪，只能看字幕"
                        : (in.ttsLangSupported ? "就绪" : "目标语种缺少语音包"));
        add("foreground", "前台服务", in.foregroundService ? Level.OK : Level.WARN,
                in.foregroundService ? "已常驻，可锁屏/切后台" : "未常驻，切后台或锁屏会中断会话");
        add("notification", "通知权限", in.notificationPermission ? Level.OK : Level.WARN,
                in.notificationPermission ? "已授予" : "未授予，前台服务提示可能不显示");
    }

    private void add(String k, String l, Level lv, String d) {
        items.add(new Item(k, l, lv, d));
    }

    public List<Item> items() {
        return items;
    }

    public boolean canStart() {
        for (Item it : items) {
            if (it.level == Level.BLOCK) {
                return false;
            }
        }
        return true;
    }

    public int warnCount() {
        int n = 0;
        for (Item it : items) {
            if (it.level == Level.WARN) {
                n++;
            }
        }
        return n;
    }

    public int blockCount() {
        int n = 0;
        for (Item it : items) {
            if (it.level == Level.BLOCK) {
                n++;
            }
        }
        return n;
    }

    public String summary() {
        if (!canStart()) {
            return "不可开播：" + blockCount() + " 项阻断，" + warnCount() + " 项告警";
        }
        return warnCount() == 0 ? "全部就绪" : ("可开播，" + warnCount() + " 项告警");
    }
}
