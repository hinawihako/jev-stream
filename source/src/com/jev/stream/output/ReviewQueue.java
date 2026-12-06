package com.jev.stream.output;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/* JADX INFO: loaded from: classes.dex */
public class ReviewQueue {
    private final CopyOnWriteArrayList<Item> items = new CopyOnWriteArrayList<>();
    private final AtomicLong ids = new AtomicLong(1);

    public static class Item {
        public String candidate;
        public final long createdAt;
        public String edited;
        public final long id;
        public final String reason;
        public final double score;
        public final long seq;
        public final String source;
        public String status = "pending";

        public Item(long j, long j2, String str, String str2, double d, String str3, long j3) {
            this.id = j;
            this.seq = j2;
            this.source = str;
            this.candidate = str2;
            this.score = d;
            this.reason = str3;
            this.createdAt = j3;
        }
    }

    public Item add(long j, String str, String str2, double d, String str3) {
        Item item = new Item(this.ids.getAndIncrement(), j, str, str2, d, str3, System.currentTimeMillis());
        this.items.add(item);
        return item;
    }

    public List<Item> all() {
        return new ArrayList(this.items);
    }

    public List<Item> pending() {
        ArrayList arrayList = new ArrayList();
        for (Item item : this.items) {
            if ("pending".equals(item.status)) {
                arrayList.add(item);
            }
        }
        return arrayList;
    }

    public int pendingCount() {
        return pending().size();
    }

    public int size() {
        return this.items.size();
    }

    public Item resolve(long j, String str, String str2) {
        for (Item item : this.items) {
            if (item.id == j) {
                if ("approve".equals(str)) {
                    item.status = "approved";
                    return item;
                }
                if ("edit".equals(str)) {
                    item.status = "edited";
                    item.edited = str2;
                    item.candidate = str2;
                    return item;
                }
                item.status = "rejected";
                return item;
            }
        }
        return null;
    }

    public void clear() {
        this.items.clear();
    }
}
