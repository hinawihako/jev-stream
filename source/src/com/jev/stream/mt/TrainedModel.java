package com.jev.stream.mt;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.IOException;
import java.io.InputStream;

/* JADX INFO: loaded from: classes.dex */
public class TrainedModel extends TrainedModelCore {
    private static volatile TrainedModel instance;
    private AssetManager am;

    public static TrainedModel get() {
        if (instance == null) {
            synchronized (TrainedModel.class) {
                if (instance == null) {
                    instance = new TrainedModel();
                }
            }
        }
        return instance;
    }

    @Override // com.jev.stream.mt.TrainedModelCore
    protected InputStream openStream(String str) throws IOException {
        AssetManager assetManager = this.am;
        if (assetManager == null) {
            throw new IOException("assets not bound");
        }
        return assetManager.open(str);
    }

    public void loadAsync(final Context context) {
        if (isReady() || isLoading()) {
            return;
        }
        setLoading(true);
        new Thread(new Runnable() { // from class: com.jev.stream.mt.TrainedModel$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                lambda$loadAsync$0$com_jev_stream_mt_TrainedModel(context);
            }
        }, "model-load").start();
    }

    /* synthetic */ void lambda$loadAsync$0$com_jev_stream_mt_TrainedModel(Context context) {
        try {
            this.am = context.getApplicationContext().getAssets();
            long jCurrentTimeMillis = System.currentTimeMillis();
            loadAll();
            this.loadMs = System.currentTimeMillis() - jCurrentTimeMillis;
            setLoading(false);
            markLoaded();
        } catch (Throwable th) {
            try {
                setError(th.getClass().getSimpleName() + ": " + th.getMessage());
            } finally {
                setLoading(false);
                markLoaded();
            }
        }
    }
}
