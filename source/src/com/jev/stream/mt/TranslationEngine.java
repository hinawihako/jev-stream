package com.jev.stream.mt;

import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.MtCandidate;

/* JADX INFO: loaded from: classes.dex */
public interface TranslationEngine {

    public interface Callback {
        void onResult(MtCandidate mtCandidate);
    }

    String name();

    void translate(AsrPartial asrPartial, TranslationConstraints translationConstraints, Callback callback);
}
