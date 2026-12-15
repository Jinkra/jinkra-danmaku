package dev.jinkra.danmaku;

import java.util.*;

/**
 * 礼物连击合并与跨事件去重。
 * <p>同一用户、同一礼物在窗口内的事件合并为一条；不同来源（SEND_GIFT / SEND_GIFT_V2 / COMBO_SEND）
 * 分别累计，最终数量取各来源的最大值，因此同一份礼物被多种事件重复下发时不会重复计数。
 * 连击持续过久时按 maxHold 分段输出，避免长时间不显示。</p>
 */
public final class GiftAggregator {
    private static final class Entry {
        final String user, gift;
        final long first;
        long last;
        final Map<String, Long> sums = new HashMap<>();
        Entry(String user, String gift, long now) { this.user = user; this.gift = gift; this.first = now; this.last = now; }
        long count() { long max = 0; for (long value : sums.values()) max = Math.max(max, value); return max; }
    }
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final int maxEntries;
    public GiftAggregator(int maxEntries) { this.maxEntries = maxEntries; }

    /** 返回因容量上限被迫提前输出的行（通常为空）。 */
    public synchronized List<MessageParser.Line> offer(MessageParser.Gift gift, long now) {
        String key = gift.user() + '\u0000' + gift.name();
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry(gift.user(), gift.name(), now));
        entry.last = now;
        if (gift.total()) entry.sums.merge(gift.source(), gift.count(), Math::max);
        else entry.sums.merge(gift.source(), gift.count(), Long::sum);
        List<MessageParser.Line> forced = new ArrayList<>();
        while (entries.size() > maxEntries) {
            Iterator<Entry> oldest = entries.values().iterator();
            Entry evicted = oldest.next(); oldest.remove();
            forced.add(MessageParser.giftLine(evicted.user, evicted.gift, evicted.count()));
        }
        return forced;
    }
    /** 输出静默超过 windowMs 或累计超过 maxHoldMs 的合并结果。 */
    public synchronized List<MessageParser.Line> drain(long now, long windowMs, long maxHoldMs) {
        List<MessageParser.Line> result = new ArrayList<>();
        for (Iterator<Entry> it = entries.values().iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (now - entry.last >= windowMs || now - entry.first >= maxHoldMs) {
                it.remove();
                result.add(MessageParser.giftLine(entry.user, entry.gift, entry.count()));
            }
        }
        return result;
    }
    public synchronized List<MessageParser.Line> drainAll() { return drain(Long.MAX_VALUE, 0, 0); }
    public synchronized void clear() { entries.clear(); }
    public synchronized int size() { return entries.size(); }
}
