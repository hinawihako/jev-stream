package com.jev.stream.mt;

/**
 * 翻译提示词构造（纯逻辑，可单测）。
 *
 * 2.1 的提示词只有一句固定的 "You are a streaming interpreter..."，目标语言写死中文，
 * 不带任何上下文和术语一致性约束。这里把上下文层的产出真正用上。
 */
public final class PromptBuilder {

    private PromptBuilder() {
    }

    public static String system(TranslationConstraints c) {
        String target = LangNames.englishName(c.targetLang);
        StringBuilder sb = new StringBuilder();
        sb.append("You are a simultaneous interpreter. Translate the incoming speech fragment into ")
                .append(target)
                .append(". Output ONLY the translation of the NEW fragment, no explanations, no quotes.");
        sb.append(" Keep spoken-language word order; do not re-translate or restate what was already translated in the context.");
        if (c.contextBlock != null && !c.contextBlock.trim().isEmpty()) {
            sb.append("\n[Context so far]\n").append(c.contextBlock.trim());
        }
        if (c.glossaryBlock != null && !c.glossaryBlock.trim().isEmpty()) {
            sb.append("\n[Glossary - use these renderings consistently]\n").append(c.glossaryBlock.trim());
        }
        if (!c.lockedTerms.isEmpty()) {
            sb.append("\n[Keep verbatim] ").append(join(", ", c.lockedTerms));
        }
        if ("keep".equals(c.termPolicy)) {
            sb.append("\nDo not paraphrase domain terms.");
        }
        if (c.referents != null && !c.referents.isEmpty()) {
            sb.append("\n[Recent referents] ").append(join(", ", c.referents));
        }
        if (c.clarify) {
            sb.append("\nIf a pronoun referent is unclear, keep it literally ambiguous; do not guess.");
        }
        if (c.lowRiskOnly) {
            sb.append("\nThis fragment contains numbers or commitments: copy every digit, unit and currency exactly.");
        }
        if (!c.flush) {
            sb.append("\nThe sentence may be unfinished; translate only what is given without inventing an ending.");
        }
        return sb.toString();
    }

    public static String user(String fragment) {
        return fragment == null ? "" : fragment;
    }

    static String join(String sep, Iterable<String> items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) {
            if (sb.length() > 0) {
                sb.append(sep);
            }
            sb.append(s);
        }
        return sb.toString();
    }
}
