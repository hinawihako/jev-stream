package com.jev.stream.test;

import com.jev.stream.context.ContextStore;

/** 上下文层。 */
public final class ContextTests {

    private ContextTests() {
    }

    public static void run() {
        T.group("T13 上下文层：增量源文累积与取走");
        ContextStore cs = new ContextStore();
        cs.onSourceDelta(1, "the meeting", "en");
        cs.onSourceDelta(2, "starts at nine", "en");
        T.eq("源文按语种规则拼接", "the meeting starts at nine", cs.currentSource());
        T.eq("待翻译增量", "the meeting starts at nine", cs.peekPendingSource());
        cs.takePendingSource();
        T.eq("取走后清空", "", cs.peekPendingSource());

        T.group("T14 上下文层：译文只追加不改写");
        ContextStore c2 = new ContextStore();
        T.eq("首次全量", "会议九点开始", c2.incrementalTarget("会议九点开始"));
        c2.onCommittedTarget("会议九点开始");
        T.eq("重复候选不再播", "", c2.incrementalTarget("会议九点开始"));
        T.eq("只播新增", "，在三号楼", c2.incrementalTarget("会议九点开始，在三号楼"));
        c2.onCommittedTarget("，在三号楼");
        T.eq("已提交前缀登记", "会议九点开始，在三号楼", c2.committedTarget());

        T.group("T15 上下文层：模型换说法时不推翻已播内容");
        ContextStore c3 = new ContextStore();
        c3.onCommittedTarget("会议九点开始");
        String inc = c3.incrementalTarget("会议九点整开始，地点三号楼");
        T.ok("不会把已播出的部分再播一遍", !inc.startsWith("会议九点开始"), "inc=[" + inc + "]");
        T.ok("仍然给出可追加内容", inc.length() > 0, "inc=[" + inc + "]");

        T.group("T16 上下文层：滚动窗口按条数和字符数裁剪");
        ContextStore.Config cfg = new ContextStore.Config();
        cfg.maxTurns = 3;
        cfg.maxChars = 200;
        ContextStore c4 = new ContextStore(cfg);
        for (int i = 0; i < 6; i++) {
            c4.onSourceDelta(i + 1, "turn " + i + " content", "en");
            c4.onCommittedTarget("第" + i + "轮内容");
            c4.endTurn();
        }
        T.eqLong("话轮条数被裁到上限", 3, c4.turnCount());
        String block = c4.contextBlock(200);
        T.ok("上文块包含最近话轮", block.contains("turn 5"), block.replace("\n", " | "));
        T.ok("上文块不含最老话轮", !block.contains("turn 0"), block.replace("\n", " | "));
        T.ok("上文块长度受限", block.length() <= 200, "len=" + block.length());

        T.group("T17 上下文层：术语一致性与淘汰");
        ContextStore c5 = new ContextStore();
        c5.putTerm("Wait-k", "Wait-k");
        c5.putTerm("SLA", "服务等级协议");
        T.ok("术语块含两条", c5.glossaryBlock(10).contains("Wait-k") && c5.glossaryBlock(10).contains("SLA"),
                c5.glossaryBlock(10));
        T.eqLong("术语数", 2, c5.glossary().size());

        T.group("T18 上下文层：指代候选采集");
        ContextStore c6 = new ContextStore();
        c6.onSourceDelta(1, "Tom and Mary reviewed 1250000 dollars", "en");
        T.ok("专名进入指代候选", c6.referents().contains("Tom") && c6.referents().contains("Mary"),
                c6.referents().toString());
        T.ok("数字进入指代候选", c6.referents().contains("1250000"), c6.referents().toString());

        T.group("T19 上下文层：整段改写时丢弃未提交状态");
        ContextStore c7 = new ContextStore();
        c7.onSourceDelta(1, "the bridge project", "en");
        c7.onCommittedTarget("桥梁项目");
        c7.onRewrite("the bank transfer fee");
        T.eq("源文被替换", "the bank transfer fee", c7.currentSource());
        T.eq("已提交译文清空", "", c7.committedTarget());
        T.eq("待翻译为新全文", "the bank transfer fee", c7.peekPendingSource());

        T.group("T20 上下文层：锁定语种");
        ContextStore c8 = new ContextStore();
        c8.onSourceDelta(1, "hello", "en");
        T.eq("首次锁定", "en", c8.lockedLang());
        c8.setLockedLang("ta");
        T.eq("可被 JEV 决策覆盖", "ta", c8.lockedLang());
        c8.setLockedLang("unknown");
        T.eq("unknown 不覆盖", "ta", c8.lockedLang());
    }
}
