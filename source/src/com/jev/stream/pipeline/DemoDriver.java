package com.jev.stream.pipeline;

import android.os.Handler;
import android.os.Looper;
import java.util.List;

/* JADX INFO: loaded from: classes.dex */
public class DemoDriver {
    private Runnable pending;
    private DemoScenario scenario;
    private Sink sink;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int index = 0;
    private boolean running = false;

    public interface Sink {
        void onChunk(String str, int i, boolean z);

        void onDone();
    }

    public void start(DemoScenario demoScenario, Sink sink) {
        stop();
        this.scenario = demoScenario;
        this.sink = sink;
        this.index = 0;
        this.running = true;
        schedule();
    }

    private void schedule() {
        DemoScenario demoScenario;
        if (!this.running || (demoScenario = this.scenario) == null || this.index >= demoScenario.chunks.size()) {
            this.running = false;
            Sink sink = this.sink;
            if (sink != null) {
                sink.onDone();
                return;
            }
            return;
        }
        List<DemoScenario.Chunk> list = this.scenario.chunks;
        int i = this.index;
        this.index = i + 1;
        final DemoScenario.Chunk chunk = list.get(i);
        Runnable runnable = new Runnable() { // from class: com.jev.stream.pipeline.DemoDriver$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                lambda$schedule$0$com_jev_stream_pipeline_DemoDriver(chunk);
            }
        };
        this.pending = runnable;
        this.handler.postDelayed(runnable, chunk.delayMs);
    }

    /* synthetic */ void lambda$schedule$0$com_jev_stream_pipeline_DemoDriver(DemoScenario.Chunk chunk) {
        if (this.running) {
            Sink sink = this.sink;
            if (sink != null) {
                sink.onChunk(chunk.text, chunk.silenceMs, chunk.finalChunk);
            }
            schedule();
        }
    }

    public void stop() {
        this.running = false;
        Runnable runnable = this.pending;
        if (runnable != null) {
            this.handler.removeCallbacks(runnable);
        }
        this.pending = null;
    }

    public boolean isRunning() {
        return this.running;
    }

    public int progress() {
        return this.index;
    }

    public int total() {
        DemoScenario demoScenario = this.scenario;
        if (demoScenario == null) {
            return 0;
        }
        return demoScenario.chunks.size();
    }
}
