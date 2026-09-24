package dev.jinkra.danmaku;

import com.google.gson.*;
import org.slf4j.LoggerFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded schema-only diagnostics; never record payload values. */
public final class GiftDiagnostics {
    private final AtomicInteger reports = new AtomicInteger();
    private final Map<String, long[]> counts = new LinkedHashMap<>();
    private long displayedGifts;
    private boolean dirty;
    public synchronized void reset() { flush(); reports.set(0); counts.clear(); displayedGifts = 0; }
    public static String command(JsonObject event) {
        JsonElement value = event.get("cmd");
        String name = value != null && value.isJsonPrimitive() ? value.getAsString() : "MISSING_CMD";
        return name.matches("[A-Z0-9_:]{1,80}") ? name : "UNKNOWN_CMD";
    }
    /** Counters: received, parsed lines, queued lines, queue drops, parse errors. */
    public synchronized void received(JsonObject event) {
        String name = command(event);
        if (!counts.containsKey(name)) {
            if (counts.size() >= 48) name = "OTHER";
            else LoggerFactory.getLogger("JinkraDanmaku").info("事件结构 cmd={} schema={}", name, schema(event, 0));
        }
        counts.computeIfAbsent(name, ignored -> new long[5])[0]++;
        dirty = true;
    }
    public synchronized void outcome(JsonObject event, int parsed, int queued, int dropped, boolean error) {
        long[] values = counts.getOrDefault(command(event), counts.get("OTHER"));
        if (values == null) return;
        values[1] += parsed; values[2] += queued; values[3] += dropped; values[4] += error ? 1 : 0;
        dirty = true;
    }
    public synchronized void displayedGift() { displayedGifts++; dirty = true; }
    public synchronized String summary() {
        StringBuilder result = new StringBuilder("received/parsed/queued/dropped/errors ");
        counts.forEach((name, values) -> {
            result.append(name).append('=');
            for (long value : values) result.append(value).append('/');
            result.append(' ');
        });
        return result.append("displayedGifts=").append(displayedGifts).toString();
    }
    public synchronized void flush() {
        if (!dirty) return;
        LoggerFactory.getLogger("JinkraDanmaku").info("事件诊断 {}", summary());
        dirty = false;
    }
    public void report(JsonObject event, String result) {
        if (reports.getAndIncrement() >= 8) return;
        LoggerFactory.getLogger("JinkraDanmaku").warn("礼物诊断 result={} schema={}", result, schema(event, 0));
    }
    private String schema(JsonElement element, int depth) {
        if (element == null || element.isJsonNull()) return "null";
        if (element.isJsonArray()) return "array";
        if (!element.isJsonObject()) return "value";
        if (depth >= 5) return "object";
        StringBuilder out = new StringBuilder("{");
        int count = 0;
        for (var entry : element.getAsJsonObject().entrySet()) {
            if (++count > 30) break;
            String key = entry.getKey().replaceAll("[^a-zA-Z0-9_]", "_");
            out.append(key, 0, Math.min(40, key.length())).append(':').append(schema(entry.getValue(), depth + 1)).append(',');
            if (out.length() > 1800) break;
        }
        return out.append('}').toString();
    }
}
