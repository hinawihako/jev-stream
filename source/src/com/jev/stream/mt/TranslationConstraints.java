package com.jev.stream.mt;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 翻译约束。v2 新增上下文层字段：前文、术语表、指代候选。 */
public class TranslationConstraints {
    public String targetLang = "zh";
    public boolean flush = false;
    public String termPolicy = "translate";
    public Set<String> lockedTerms = new HashSet<String>();
    public boolean clarify = false;
    public String sourceLang = "auto";
    public boolean lowRiskOnly = false;
    public boolean identity = false;

    /** 上下文层给的前文（"原文 => 译文" 多行）。 */
    public String contextBlock = "";
    /** 上下文层给的术语一致性约束。 */
    public String glossaryBlock = "";
    /** 最近出现的专名/数字，供指代消解。 */
    public List<String> referents = new ArrayList<String>();

    public TranslationConstraints copy() {
        TranslationConstraints c = new TranslationConstraints();
        c.targetLang = targetLang;
        c.flush = flush;
        c.termPolicy = termPolicy;
        c.lockedTerms = new HashSet<String>(lockedTerms);
        c.clarify = clarify;
        c.sourceLang = sourceLang;
        c.lowRiskOnly = lowRiskOnly;
        c.identity = identity;
        c.contextBlock = contextBlock;
        c.glossaryBlock = glossaryBlock;
        c.referents = new ArrayList<String>(referents);
        return c;
    }
}
