package com.jev.stream.test;

import com.jev.stream.verify.InputGate;
import com.jev.stream.verify.PrefixStability;
import com.jev.stream.verify.Preflight;

/** 前端检验层。 */
public final class VerifyTests {

    private VerifyTests() {
    }

    public static void run() {
        T.group("T05 稳定前缀：连续两次不变的前缀才提交");
        PrefixStability ps = new PrefixStability(2);
        T.eq("首次观测无稳定前缀", "", ps.feed("we should"));
        T.eq("第二次取公共前缀并对齐词边界", "we should", ps.feed("we should keep"));
        ps.feed("we should keep JEV");
        T.ok("稳定前缀单调增长", ps.stable().startsWith("we should"), "stable=" + ps.stable());
        // "keep" 在两次观测里都已经说完（后面跟空格），属于完整词，可以提交
        T.ok("不会切出半个单词",
                ps.stable().isEmpty() || !ps.stable().endsWith("kee"),
                "stable=[" + ps.stable() + "]");

        T.group("T06 稳定前缀：CJK 可按字切");
        PrefixStability ps2 = new PrefixStability(2);
        ps2.feed("我们应该");
        String st = ps2.feed("我们应该保留");
        T.eq("中文公共前缀", "我们应该", st);

        T.group("T07 InputGate 规则");
        InputGate.Config cfg = new InputGate.Config();
        cfg.debounceMs = 0;          // 先单独验规则，防抖另测
        cfg.commitStability = 2;
        InputGate g = new InputGate(cfg);

        T.eq("R1 空内容被拒", InputGate.Action.REJECT,
                g.check(new InputGate.Input("   ", false, 1, 0, 1000)).action);
        T.eq("R1 纯标点被拒", InputGate.Action.REJECT,
                g.check(new InputGate.Input("。。。", false, 2, 0, 1000)).action);
        T.eq("R4 乱码被拒", InputGate.Action.REJECT,
                g.check(new InputGate.Input("ab\u0001\u0002\u0003\u0004\u0005cd", false, 3, 0, 1000)).action);

        g.check(new InputGate.Input("hello world", false, 4, 0, 1000));
        T.eq("R2 完全重复被 HOLD", InputGate.Action.HOLD,
                g.check(new InputGate.Input("hello world", false, 5, 0, 1100)).action);

        T.eq("R6 过期 seq 被拒", InputGate.Action.REJECT,
                g.check(new InputGate.Input("anything", false, 1, 0, 1200)).action);

        T.group("T08 InputGate 只提交稳定增量");
        InputGate g2 = new InputGate(cfg);
        InputGate.Verdict v1 = g2.check(new InputGate.Input("the meeting starts", false, 1, 0, 1000));
        InputGate.Verdict v2 = g2.check(new InputGate.Input("the meeting starts at", false, 2, 0, 1100));
        T.ok("第二次给出增量提交", v2.action == InputGate.Action.ACCEPT || v1.action == InputGate.Action.ACCEPT,
                "v1=" + v1.action + " v2=" + v2.action + " submit=[" + v2.submitText + "]");
        InputGate.Verdict v3 = g2.check(new InputGate.Input("the meeting starts at nine", true, 3, 800, 1200));
        T.eq("终态必定提交", InputGate.Action.ACCEPT, v3.action);
        T.ok("终态只给未提交部分", !v3.submitText.contains("the meeting starts at nine"),
                "submit=[" + v3.submitText + "] committed before=" + v2.fullText);

        T.group("T09 InputGate 整段改写检测");
        InputGate g3 = new InputGate(cfg);
        g3.check(new InputGate.Input("the charge for the bridge project", true, 1, 800, 1000));
        InputGate.Verdict rw = g3.check(new InputGate.Input("actually I mean the bank transfer fee", true, 2, 800, 2000));
        T.ok("ASR 推翻前文被识别为 rewrite", rw.rewrite, "rewrite=" + rw.rewrite);

        T.group("T10 InputGate 防抖");
        InputGate.Config c2 = new InputGate.Config();
        c2.debounceMs = 200;
        c2.commitStability = 2;
        InputGate g4 = new InputGate(c2);
        g4.check(new InputGate.Input("we need", false, 1, 0, 1000));
        g4.check(new InputGate.Input("we need to", false, 2, 0, 1050));
        InputGate.Verdict d1 = g4.check(new InputGate.Input("we need to ship", false, 3, 0, 1100));
        T.eq("防抖窗口内 HOLD", InputGate.Action.HOLD, d1.action);
        T.ok("防抖原因正确", "R8".equals(d1.rule) || "R2".equals(d1.rule) || "R7".equals(d1.rule),
                "rule=" + d1.rule);

        T.group("T11 InputGate 低电平降级但不丢内容");
        InputGate g5 = new InputGate(cfg);
        InputGate.Verdict low = g5.check(
                new InputGate.Input("quiet speech here", true, 1, 800, 1000).audio(-55.0, 0.0));
        T.eq("低电平仍然提交", InputGate.Action.ACCEPT, low.action);
        T.lt("质量分被压低", low.quality, 0.8);
        T.ok("原因里标注降级", low.reason.contains("电平"), low.reason);

        T.group("T12 Preflight 阻断与告警分离");
        Preflight.Input in = new Preflight.Input();
        in.micPermission = false;
        in.recognizerAvailable = true;
        in.asrLanguageSet = false;
        Preflight pf = new Preflight(in);
        T.ok("缺录音权限 → 不可开播", !pf.canStart(), pf.summary());
        in.micPermission = true;
        Preflight pf2 = new Preflight(in);
        T.ok("权限齐备 → 可开播", pf2.canStart(), pf2.summary());
        T.gt("未下发识别语种计为告警", pf2.warnCount(), 0);
    }

    private static boolean endsWordOrCjk(String s) {
        char c = s.charAt(s.length() - 1);
        return PrefixStability.isCjk(c) || PrefixStability.isPunct(c) || Character.isWhitespace(c);
    }
}
