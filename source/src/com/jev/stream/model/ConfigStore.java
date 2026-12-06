package com.jev.stream.model;

import android.content.Context;
import android.content.SharedPreferences;

/** SessionConfig 的持久化，从 SessionConfig 里拆出来以便核心逻辑可在 JVM 上测试。 */
public final class ConfigStore {
    private static final String PREF = "jev_cfg";

    private ConfigStore() {
    }

    public static SessionConfig load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        SessionConfig c = new SessionConfig();
        c.sourceLang = p.getString("sourceLang", c.sourceLang);
        c.targetLang = p.getString("targetLang", c.targetLang);
        c.asrLang = p.getString("asrLang", c.asrLang);
        c.engine = p.getString("engine", c.engine);
        c.apiBase = p.getString("apiBase", c.apiBase);
        c.apiKey = p.getString("apiKey", c.apiKey);
        c.apiModel = p.getString("apiModel", c.apiModel);
        c.streaming = p.getBoolean("streaming", c.streaming);

        c.waitK = p.getInt("waitK", c.waitK);
        c.gateHigh = p.getFloat("gateHigh", (float) c.gateHigh);
        c.gateMid = p.getFloat("gateMid", (float) c.gateMid);
        c.riskBlock = p.getFloat("riskBlock", (float) c.riskBlock);
        c.jevWeight = p.getFloat("jevWeight", (float) c.jevWeight);
        c.ttlDecay = p.getFloat("ttlDecay", (float) c.ttlDecay);
        c.ttlLangSwitch = p.getLong("ttlLangSwitch", c.ttlLangSwitch);
        c.ttlTurnEnd = p.getLong("ttlTurnEnd", c.ttlTurnEnd);
        c.ttlAmbiguity = p.getLong("ttlAmbiguity", c.ttlAmbiguity);
        c.waitTimeoutMs = p.getLong("waitTimeoutMs", c.waitTimeoutMs);

        c.ttsEnabled = p.getBoolean("ttsEnabled", c.ttsEnabled);
        c.jevEnabled = p.getBoolean("jevEnabled", c.jevEnabled);
        c.streamAudio = p.getBoolean("streamAudio", c.streamAudio);
        c.ttsQueueMax = p.getInt("ttsQueueMax", c.ttsQueueMax);
        c.ttsMaxAgeMs = p.getLong("ttsMaxAgeMs", c.ttsMaxAgeMs);

        c.ringBufferMs = p.getInt("ringBufferMs", c.ringBufferMs);
        c.vadMarginDb = p.getFloat("vadMarginDb", (float) c.vadMarginDb);
        c.vadFloorDb = p.getFloat("vadFloorDb", (float) c.vadFloorDb);
        c.vadHangoverMs = p.getInt("vadHangoverMs", c.vadHangoverMs);

        c.debounceMs = p.getInt("debounceMs", c.debounceMs);
        c.commitStability = p.getInt("commitStability", c.commitStability);
        c.minInputDb = p.getFloat("minInputDb", (float) c.minInputDb);
        c.maxClipRate = p.getFloat("maxClipRate", (float) c.maxClipRate);

        c.maxContextTurns = p.getInt("maxContextTurns", c.maxContextTurns);
        c.maxContextChars = p.getInt("maxContextChars", c.maxContextChars);
        c.sendContextToEngine = p.getBoolean("sendContextToEngine", c.sendContextToEngine);
        c.foregroundSession = p.getBoolean("foregroundSession", c.foregroundSession);
        return c;
    }

    public static void save(Context ctx, SessionConfig c) {
        SharedPreferences.Editor e = ctx.getSharedPreferences(PREF, 0).edit();
        e.putString("sourceLang", c.sourceLang);
        e.putString("targetLang", c.targetLang);
        e.putString("asrLang", c.asrLang);
        e.putString("engine", c.engine);
        e.putString("apiBase", c.apiBase);
        e.putString("apiKey", c.apiKey);
        e.putString("apiModel", c.apiModel);
        e.putBoolean("streaming", c.streaming);

        e.putInt("waitK", c.waitK);
        e.putFloat("gateHigh", (float) c.gateHigh);
        e.putFloat("gateMid", (float) c.gateMid);
        e.putFloat("riskBlock", (float) c.riskBlock);
        e.putFloat("jevWeight", (float) c.jevWeight);
        e.putFloat("ttlDecay", (float) c.ttlDecay);
        e.putLong("ttlLangSwitch", c.ttlLangSwitch);
        e.putLong("ttlTurnEnd", c.ttlTurnEnd);
        e.putLong("ttlAmbiguity", c.ttlAmbiguity);
        e.putLong("waitTimeoutMs", c.waitTimeoutMs);

        e.putBoolean("ttsEnabled", c.ttsEnabled);
        e.putBoolean("jevEnabled", c.jevEnabled);
        e.putBoolean("streamAudio", c.streamAudio);
        e.putInt("ttsQueueMax", c.ttsQueueMax);
        e.putLong("ttsMaxAgeMs", c.ttsMaxAgeMs);

        e.putInt("ringBufferMs", c.ringBufferMs);
        e.putFloat("vadMarginDb", (float) c.vadMarginDb);
        e.putFloat("vadFloorDb", (float) c.vadFloorDb);
        e.putInt("vadHangoverMs", c.vadHangoverMs);

        e.putInt("debounceMs", c.debounceMs);
        e.putInt("commitStability", c.commitStability);
        e.putFloat("minInputDb", (float) c.minInputDb);
        e.putFloat("maxClipRate", (float) c.maxClipRate);

        e.putInt("maxContextTurns", c.maxContextTurns);
        e.putInt("maxContextChars", c.maxContextChars);
        e.putBoolean("sendContextToEngine", c.sendContextToEngine);
        e.putBoolean("foregroundSession", c.foregroundSession);
        e.apply();
    }
}
