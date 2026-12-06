package com.jev.stream.screen;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import com.jev.stream.model.SessionConfig;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/* JADX INFO: loaded from: classes.dex */
public class ScreenReaderService extends AccessibilityService {
    private static final Set<String> NOISE;
    private static volatile boolean connected = false;
    private ScreenOverlay overlay;
    private String lastText = "";
    private long lastAt = 0;
    private long lastPushAt = 0;

    @Override // android.accessibilityservice.AccessibilityService
    public void onInterrupt() {
    }

    public static boolean isConnected() {
        return connected;
    }

    static {
        HashSet hashSet = new HashSet();
        NOISE = hashSet;
        Collections.addAll(hashSet, "返回", "确定", "取消", "关闭", "完成", "更多", "菜单", "设置", "分享", "收藏", "赞", "评论", "发送", "搜索", "首页", "我的", "消息", "通讯录", "发现", "关注", "推荐", "全部", "编辑", "删除", "保存", "刷新", "加载中", "正在加载", "重试", "Back", "OK", "Cancel", "Close", "Done", "More", "Menu", "Settings", "Share", "Search", "Send", "Edit", "Delete", "Save", "Retry", "Loading");
    }

    @Override // android.accessibilityservice.AccessibilityService
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        this.overlay = new ScreenOverlay(this);
        ScreenBridge.get().bindOverlay(this.overlay);
        ScreenBridge.get().ensure(this, com.jev.stream.model.ConfigStore.load(this));
        ScreenBridge.get().onServiceConnected();
        if (ScreenBridge.get().isActive()) {
            this.overlay.show();
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    public void onAccessibilityEvent(AccessibilityEvent accessibilityEvent) {
        if (accessibilityEvent != null && ScreenBridge.get().isActive()) {
            int eventType = accessibilityEvent.getEventType();
            if (eventType == 2048 || eventType == 32 || eventType == 16 || eventType == 4096) {
                CharSequence packageName = accessibilityEvent.getPackageName();
                if (packageName == null || !getPackageName().contentEquals(packageName)) {
                    long jCurrentTimeMillis = System.currentTimeMillis();
                    if (jCurrentTimeMillis - this.lastAt < 350) {
                        return;
                    }
                    this.lastAt = jCurrentTimeMillis;
                    String strExtract = extract(accessibilityEvent);
                    if (strExtract == null) {
                        return;
                    }
                    String strTrim = strExtract.trim();
                    if (strTrim.length() < 2 || strTrim.length() > 300 || !hasLetterOrHan(strTrim) || NOISE.contains(strTrim) || strTrim.equals(this.lastText)) {
                        return;
                    }
                    SessionConfig sessionConfigConfig = ScreenBridge.get().config();
                    if ((!"zh".equals(sessionConfigConfig == null ? "zh" : sessionConfigConfig.targetLang) || hanRatio(strTrim) <= 0.6d) && jCurrentTimeMillis - this.lastPushAt >= 260) {
                        this.lastText = strTrim;
                        this.lastPushAt = jCurrentTimeMillis;
                        ScreenBridge.get().onScreenText(strTrim);
                    }
                }
            }
        }
    }

    private String extract(AccessibilityEvent accessibilityEvent) {
        // 事件自带的文本通常就是"刚变化的那一个节点"，优先取其中最长的完整句子。
        String best = "";
        CharSequence contentDescription = accessibilityEvent.getContentDescription();
        if (contentDescription != null) {
            String s = contentDescription.toString().trim();
            if (s.length() > best.length()) {
                best = s;
            }
        }
        if (accessibilityEvent.getText() != null) {
            for (CharSequence charSequence : accessibilityEvent.getText()) {
                if (charSequence != null) {
                    String s = charSequence.toString().trim();
                    if (s.length() > best.length()) {
                        best = s;
                    }
                }
            }
        }
        if (best.length() >= 18) {
            return best;
        }
        AccessibilityNodeInfo rootActiveWindow = getRootActiveWindow();
        if (rootActiveWindow == null) {
            return best.length() > 0 ? best : null;
        }
        // 回退：扫当前窗口，优先拿最长的完整段落（文章/PDF 正文），
        // 拿不到段落时再拼若干条较长文本，避免把整个界面（菜单+按钮+标题）糊成一句。
        StringBuilder sb2 = new StringBuilder();
        collect(rootActiveWindow, sb2, 200);
        String[] parts = sb2.toString().split(" \\| ");
        String longest = best;
        for (String p : parts) {
            String s = p.trim();
            if (s.length() > longest.length()) {
                longest = s;
            }
        }
        if (longest.length() >= 18) {
            return longest;
        }
        StringBuilder join = new StringBuilder();
        for (String p : parts) {
            String s = p.trim();
            if (s.length() < 6) {
                continue;
            }
            if (join.length() > 0) {
                join.append(' ');
            }
            join.append(s);
            if (join.length() >= 120) {
                break;
            }
        }
        return join.length() > 0 ? join.toString() : (longest.length() > 0 ? longest : null);
    }

    private AccessibilityNodeInfo getRootActiveWindow() {
        try {
            return getRootInActiveWindow();
        } catch (Throwable unused) {
            return null;
        }
    }

    private void collect(AccessibilityNodeInfo accessibilityNodeInfo, StringBuilder sb, int i) {
        ArrayDeque arrayDeque = new ArrayDeque();
        arrayDeque.add(accessibilityNodeInfo);
        HashSet hashSet = new HashSet();
        int i2 = 0;
        while (!arrayDeque.isEmpty() && i2 < i) {
            AccessibilityNodeInfo accessibilityNodeInfo2 = (AccessibilityNodeInfo) arrayDeque.poll();
            if (accessibilityNodeInfo2 != null) {
                i2++;
                append(sb, accessibilityNodeInfo2.getText(), hashSet);
                append(sb, accessibilityNodeInfo2.getContentDescription(), hashSet);
                for (int i3 = 0; i3 < accessibilityNodeInfo2.getChildCount(); i3++) {
                    try {
                        AccessibilityNodeInfo child = accessibilityNodeInfo2.getChild(i3);
                        if (child != null) {
                            arrayDeque.add(child);
                        }
                    } catch (Throwable unused) {
                    }
                }
            }
        }
    }

    private void append(StringBuilder sb, CharSequence charSequence, Set<String> set) {
        if (charSequence == null) {
            return;
        }
        String strTrim = charSequence.toString().trim();
        if (strTrim.isEmpty() || strTrim.length() > 120 || NOISE.contains(strTrim) || !set.add(strTrim)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(" | ");
        }
        sb.append(strTrim);
    }

    private static boolean hasLetterOrHan(String str) {
        for (int i = 0; i < str.length(); i++) {
            char cCharAt = str.charAt(i);
            if (cCharAt >= 'a' && cCharAt <= 'z') {
                return true;
            }
            if (cCharAt >= 'A' && cCharAt <= 'Z') {
                return true;
            }
            if (cCharAt >= 19968 && cCharAt <= 40959) {
                return true;
            }
        }
        return false;
    }

    private static double hanRatio(String str) {
        int i = 0;
        int i2 = 0;
        for (int i3 = 0; i3 < str.length(); i3++) {
            char cCharAt = str.charAt(i3);
            if (!Character.isWhitespace(cCharAt)) {
                i++;
                if (cCharAt >= 19968 && cCharAt <= 40959) {
                    i2++;
                }
            }
        }
        if (i == 0) {
            return 0.0d;
        }
        return ((double) i2) / ((double) i);
    }

    @Override // android.app.Service
    public void onDestroy() {
        connected = false;
        ScreenOverlay screenOverlay = this.overlay;
        if (screenOverlay != null) {
            screenOverlay.hide();
        }
        ScreenBridge.get().onServiceDestroyed();
        super.onDestroy();
    }
}
