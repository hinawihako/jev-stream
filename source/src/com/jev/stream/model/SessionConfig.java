package com.jev.stream.model;

/**
 * 会话配置（纯 POJO）。
 *
 * 2.1 把 SharedPreferences 读写写在这个类里，导致门控、JEV、编排层全部被 Android
 * 依赖污染，无法在 JVM 上做单元测试。持久化已拆到 {@link ConfigStore}。
 *
 * 新增字段集中在三块：ASR 采集、输入检验层、上下文层。
 */
public class SessionConfig {

    // ---- 语种与引擎 ----
    public String sourceLang = "auto";
    public String targetLang = "zh";
    /** 显式下发给识别器的语种（2.1 完全没有下发，识别跟随系统语言）。auto = 跟随 sourceLang。 */
    public String asrLang = "auto";
    public String engine = "trained";
    public String apiBase = "";
    public String apiKey = "";
    public String apiModel = "";
    /** 联网引擎是否使用流式（SSE）增量输出。 */
    public boolean streaming = true;

    // ---- 门控 ----
    /** 允许播出前至少需要的新增 token 数（2.1 该字段存在但管线里完全没用到）。 */
    public int waitK = 2;
    public double gateHigh = 0.78;
    public double gateMid = 0.52;
    public double riskBlock = 0.75;
    public double jevWeight = 0.45;
    public double ttlDecay = 0.35;
    public long ttlLangSwitch = 400;
    public long ttlTurnEnd = 350;
    public long ttlAmbiguity = 700;
    public long waitTimeoutMs = 700;

    // ---- 输出 ----
    public boolean ttsEnabled = true;
    public boolean jevEnabled = true;
    /** 允许非终态（句子没说完）就播音频，这是同传与交替传译的分界。 */
    public boolean streamAudio = true;
    /** TTS 积压上限，超出丢弃最旧，避免译音越听越滞后。 */
    public int ttsQueueMax = 2;
    /** 单条译文超过该年龄不再播出。 */
    public long ttsMaxAgeMs = 6000;
    /** 演示模式：只在终态片段上屏，避免把半句碎译当成字幕（默认 false，麦克风实时模式不受影响）。 */
    public boolean emitOnlyFinal = false;

    // ---- 采集 / VAD ----
    public int sampleRate = 16000;
    public int ringBufferMs = 12000;
    public double vadMarginDb = 9.0;
    public double vadFloorDb = -48.0;
    public int vadHangoverMs = 200;
    /** 识别器重启时的重叠时间，0 表示先起新实例再销毁旧实例。 */
    public int asrOverlapMs = 0;

    // ---- 前端检验层 ----
    public int debounceMs = 180;
    public int commitStability = 2;
    public double minInputDb = -46.0;
    public double maxClipRate = 0.02;

    // ---- 上下文层 ----
    public int maxContextTurns = 6;
    public int maxContextChars = 700;
    public int maxContextTermsInPrompt = 24;
    public boolean sendContextToEngine = true;

    // ---- 运行方式 ----
    public boolean foregroundSession = true;

    public SessionConfig copy() {
        SessionConfig c = new SessionConfig();
        c.sourceLang = sourceLang;
        c.targetLang = targetLang;
        c.asrLang = asrLang;
        c.engine = engine;
        c.apiBase = apiBase;
        c.apiKey = apiKey;
        c.apiModel = apiModel;
        c.streaming = streaming;
        c.waitK = waitK;
        c.gateHigh = gateHigh;
        c.gateMid = gateMid;
        c.riskBlock = riskBlock;
        c.jevWeight = jevWeight;
        c.ttlDecay = ttlDecay;
        c.ttlLangSwitch = ttlLangSwitch;
        c.ttlTurnEnd = ttlTurnEnd;
        c.ttlAmbiguity = ttlAmbiguity;
        c.waitTimeoutMs = waitTimeoutMs;
        c.ttsEnabled = ttsEnabled;
        c.jevEnabled = jevEnabled;
        c.streamAudio = streamAudio;
        c.ttsQueueMax = ttsQueueMax;
        c.ttsMaxAgeMs = ttsMaxAgeMs;
        c.emitOnlyFinal = emitOnlyFinal;
        c.sampleRate = sampleRate;
        c.ringBufferMs = ringBufferMs;
        c.vadMarginDb = vadMarginDb;
        c.vadFloorDb = vadFloorDb;
        c.vadHangoverMs = vadHangoverMs;
        c.asrOverlapMs = asrOverlapMs;
        c.debounceMs = debounceMs;
        c.commitStability = commitStability;
        c.minInputDb = minInputDb;
        c.maxClipRate = maxClipRate;
        c.maxContextTurns = maxContextTurns;
        c.maxContextChars = maxContextChars;
        c.maxContextTermsInPrompt = maxContextTermsInPrompt;
        c.sendContextToEngine = sendContextToEngine;
        c.foregroundSession = foregroundSession;
        return c;
    }

    /** 识别器真正应该使用的语种标签。 */
    public String effectiveAsrLang() {
        String l = asrLang;
        if (l == null || l.isEmpty() || "auto".equals(l)) {
            l = sourceLang;
        }
        if (l == null || l.isEmpty() || "auto".equals(l)) {
            return null; // 调用方据此决定是否回落到系统语言
        }
        return l;
    }

    public boolean usesNetworkEngine() {
        return "http".equals(engine) && apiBase != null && !apiBase.trim().isEmpty();
    }
}
