package com.jev.stream.test;

import com.jev.stream.jev.LanguageId;
import com.jev.stream.mt.LangNames;
import com.jev.stream.mt.PromptBuilder;
import com.jev.stream.mt.SseParser;
import com.jev.stream.mt.TermLexicon;
import com.jev.stream.mt.TranslationConstraints;

import java.util.ArrayList;
import java.util.List;

/** 翻译层：目标语言路由、提示词、流式解析、语种识别回归。 */
public final class MtTests {

    private MtTests() {
    }

    public static void run() {
        T.group("T34 目标语言不再写死（2.1 选 en 得到中文）");
        T.eq("zh", "Simplified Chinese", LangNames.englishName("zh"));
        T.eq("en", "English", LangNames.englishName("en"));
        T.eq("ta", "Tamil", LangNames.englishName("ta"));
        T.eq("ja", "Japanese", LangNames.englishName("ja"));

        TranslationConstraints c = new TranslationConstraints();
        c.targetLang = "en";
        String sys = PromptBuilder.system(c);
        T.ok("提示词目标语言为英文", sys.contains("into English"), sys.substring(0, Math.min(80, sys.length())));
        T.ok("未被写死成中文", !sys.contains("Simplified Chinese"), "");

        T.group("T35 识别语种标签下发（2.1 从未下发）");
        T.eq("zh-CN", "zh-CN", LangNames.asrTag("zh"));
        T.eq("en-US", "en-US", LangNames.asrTag("en"));
        T.eq("ja-JP", "ja-JP", LangNames.asrTag("ja"));
        T.ok("auto 由上层处理", LangNames.asrTag(null) == null, "");

        T.group("T36 提示词带上下文与术语");
        TranslationConstraints c2 = new TranslationConstraints();
        c2.targetLang = "zh";
        c2.contextBlock = "the meeting starts at nine => 会议九点开始";
        c2.glossaryBlock = "Wait-k=Wait-k; SLA=服务等级协议";
        c2.lockedTerms.add("Wait-k");
        c2.termPolicy = "keep";
        c2.referents = new ArrayList<String>();
        c2.referents.add("Tom");
        c2.clarify = true;
        c2.lowRiskOnly = true;
        String s2 = PromptBuilder.system(c2);
        T.ok("含上文", s2.contains("Context so far"), "");
        T.ok("含术语表", s2.contains("Glossary"), "");
        T.ok("含逐字保留", s2.contains("Keep verbatim") && s2.contains("Wait-k"), "");
        T.ok("含指代候选", s2.contains("Recent referents") && s2.contains("Tom"), "");
        T.ok("含指代不猜", s2.contains("do not guess"), "");
        T.ok("数字段强调逐字", s2.contains("copy every digit"), "");
        T.ok("未完句不补结尾", s2.contains("without inventing an ending"), "");

        T.group("T37 SSE 增量解析");
        final List<String> deltas = new ArrayList<String>();
        final boolean[] done = {false};
        SseParser p = new SseParser(new SseParser.Sink() {
            @Override
            public void onDelta(String t) {
                deltas.add(t);
            }

            @Override
            public void onDone() {
                done[0] = true;
            }
        });
        p.feedLine("data: {\"choices\":[{\"delta\":{\"content\":\"会议\"}}]}");
        p.feedLine("");
        p.feedLine("data: {\"choices\":[{\"delta\":{\"content\":\"九点开始\"}}]}");
        p.feedLine("data: [DONE]");
        T.eq("增量拼接", "会议九点开始", p.text());
        T.eqLong("两个增量", 2, deltas.size());
        T.ok("收到结束标记", done[0] && p.finished(), "");

        T.group("T38 SSE 解析：转义与空 delta");
        T.eq("换行转义", "a\nb", SseParser.extractDelta("{\"delta\":{\"content\":\"a\\nb\"}}"));
        T.eq("引号转义", "say \"hi\"", SseParser.extractDelta("{\"delta\":{\"content\":\"say \\\"hi\\\"\"}}"));
        T.ok("role-only chunk 不产出", SseParser.extractDelta("{\"delta\":{\"role\":\"assistant\"}}") == null, "");
        T.ok("content=null 不产出", SseParser.extractDelta("{\"delta\":{\"content\":null}}") == null, "");
        T.eq("非流式取 message", "完整译文",
                SseParser.extractMessage("{\"choices\":[{\"message\":{\"content\":\"完整译文\"}}]}"));

        T.group("T39 语种识别回归（保持 2.1 行为）");
        T.eq("英文", "en", LanguageId.topLang("we should keep the gate passing it now"));
        T.eq("中文", "zh", LanguageId.topLang("我们应该把这个门控保留下来"));
        T.ok("空串为 unknown", "unknown".equals(LanguageId.topLang("")), LanguageId.topLang(""));

        T.group("T40 术语词典回归");
        T.ok("Wait-k 命中保留策略", !TermLexicon.hitsKeep("please keep the term Wait-k exactly").isEmpty(), "");
        T.ok("代词被识别", TermLexicon.hasPronoun("it needs to stay under 800 milliseconds"), "");
    }
}
