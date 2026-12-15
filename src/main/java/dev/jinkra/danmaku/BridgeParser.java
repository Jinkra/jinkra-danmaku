package dev.jinkra.danmaku;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 本地桥接消息解析。支持两种 JSON 文本格式：
 * <ul>
 *   <li>BarrageGrab 推送：{@code {"Type":3,"Data":{"User":{"NickName":"…","FansClub":{"ClubName":"…","Level":3}},"Content":"…"}}}，
 *       Type：1 进场、2 关注、3 弹幕、4 点赞、5 礼物、6 分享、8 直播状态、9 粉丝团（7/10 统计类忽略）。</li>
 *   <li>通用格式：{@code {"platform":"douyin","type":"danmaku","user":"…","content":"…"}}，
 *       type 为 danmaku / superchat / gift / guard / enter / follow / share / like / live；
 *       礼物另带 gift、count、可选 total（true 表示 count 是连击累计值）；可选 medal {name, level}。</li>
 * </ul>
 * 字段名大小写不敏感。格式不符时返回空列表，不抛异常。
 */
public final class BridgeParser {
    /** 解析结果：tag 为来源平台标识（如“抖音”），可能为空。 */
    public record Result(String tag, List<MessageParser.Line> lines) {
        static final Result EMPTY = new Result("", List.of());
    }
    private static final int DOUYIN_MEDAL = 0xFE2C55;
    private static final Map<String, String> PLATFORM_TAGS = Map.of(
        "douyin", "抖音", "kuaishou", "快手", "huya", "虎牙", "douyu", "斗鱼", "bilibili", "B站", "tiktok", "TikTok", "youtube", "YouTube", "twitch", "Twitch");

    private BridgeParser() {}

    public static Result parse(String text, ModConfig config) {
        JsonObject root;
        try {
            JsonElement element = JsonParser.parseString(text);
            if (!element.isJsonObject()) return Result.EMPTY;
            root = element.getAsJsonObject();
        } catch (RuntimeException e) { return Result.EMPTY; }
        Result result = get(root, "Type") != null && isNumber(get(root, "Type")) && get(root, "Data") != null
            ? barrageGrab(root) : generic(root);
        List<MessageParser.Line> lines = result.lines().stream()
            .filter(line -> !(config.filterDanmaku && line.category() == MessageParser.DANMAKU))
            .filter(line -> config.giftMessages || line.category() != MessageParser.GIFT)
            .filter(line -> line.category() < 0 || config.styles[line.category()].enabled)
            .toList();
        return new Result(result.tag(), lines);
    }

    private static Result barrageGrab(JsonObject root) {
        int type = integer(root, "Type", -1);
        JsonObject data = object(root, "Data");
        JsonObject user = object(data, "User");
        String name = name(string(user, "NickName", "Nickname", "Name"));
        String content = MessageParser.clean(string(data, "Content"));
        MessageParser.Medal medal = null;
        JsonObject club = object(user, "FansClub");
        int level = integer(club, "Level", 0);
        String clubName = MessageParser.clean(string(club, "ClubName", "Name"));
        if (level > 0 && !clubName.isBlank()) medal = new MessageParser.Medal(limit(clubName, 12), level, DOUYIN_MEDAL);
        MessageParser.Line line = switch (type) {
            case 1 -> named(MessageParser.ENTER, "【进场】", medal, name, " 进入直播间");
            case 2 -> named(MessageParser.FOLLOW, "【关注】", medal, name, " 关注了主播");
            case 3 -> content.isBlank() || name.isBlank() ? null : MessageParser.Line.of(MessageParser.DANMAKU, "【弹幕】", medal, name, "：" + content, null);
            case 4 -> named(MessageParser.LIKE, "【点赞】", medal, name, likeBody(integer(data, "Count", 0)));
            case 5 -> barrageGift(data, name);
            case 6 -> named(MessageParser.FOLLOW, "【分享】", medal, name, " 分享了直播间");
            case 8 -> content.isBlank() ? null : MessageParser.Line.of(MessageParser.LIVE, "【直播】", null, "", content, null);
            case 9 -> content.isBlank() ? null : MessageParser.Line.of(MessageParser.FOLLOW, "【粉丝团】", medal, "", content, null);
            default -> null;
        };
        return new Result("抖音", line == null ? List.of() : List.of(line));
    }
    private static MessageParser.Line barrageGift(JsonObject data, String user) {
        String gift = MessageParser.clean(string(data, "GiftName"));
        if (user.isBlank() || gift.isBlank()) return null;
        long group = Math.max(1, longValue(data, "GiftCount", 1));
        long repeat = longValue(data, "RepeatCount", 0);
        // 抖音连击会多次推送同一礼物，RepeatCount 为累计连击次数；没有时按单次赠送计。
        return gift(user, limit(gift, 32), repeat > 0 ? repeat * group : group, repeat > 0, "bridge");
    }

    private static Result generic(JsonObject root) {
        String platform = string(root, "platform").toLowerCase(Locale.ROOT).trim();
        String tag = PLATFORM_TAGS.getOrDefault(platform, limit(MessageParser.clean(platform), 8));
        String type = string(root, "type", "event").toLowerCase(Locale.ROOT).trim();
        String name = name(string(root, "user", "uname", "nickname", "name"));
        String content = MessageParser.clean(string(root, "content", "text", "message"));
        MessageParser.Medal medal = null;
        JsonObject medalJson = object(root, "medal");
        if (integer(medalJson, "level", 0) > 0 && !string(medalJson, "name").isBlank())
            medal = new MessageParser.Medal(limit(MessageParser.clean(string(medalJson, "name")), 12), integer(medalJson, "level", 0), color(medalJson, DOUYIN_MEDAL));
        MessageParser.Line line = switch (type) {
            case "danmaku", "chat", "comment" -> content.isBlank() || name.isBlank() ? null : MessageParser.Line.of(MessageParser.DANMAKU, "【弹幕】", medal, name, "：" + content, null);
            case "superchat", "sc" -> content.isBlank() || name.isBlank() ? null : MessageParser.Line.of(MessageParser.SUPER_CHAT, "【SuperChat】", medal, name, "：" + content, null);
            case "gift" -> {
                String gift = MessageParser.clean(string(root, "gift", "giftName", "gift_name"));
                if (name.isBlank() || gift.isBlank()) yield null;
                yield gift(name, limit(gift, 32), Math.max(1, longValue(root, "count", 1)), bool(root, "total"), "bridge");
            }
            case "guard", "member_buy" -> named(MessageParser.GUARD, "【大航海】", medal, name, content.isBlank() ? " 开通了会员！" : " " + content);
            case "enter" -> named(MessageParser.ENTER, "【进场】", medal, name, " 进入直播间");
            case "follow" -> named(MessageParser.FOLLOW, "【关注】", medal, name, " 关注了主播");
            case "share" -> named(MessageParser.FOLLOW, "【分享】", medal, name, " 分享了直播间");
            case "like" -> named(MessageParser.LIKE, "【点赞】", medal, name, likeBody((int) Math.min(Integer.MAX_VALUE, longValue(root, "count", 0))));
            case "live" -> content.isBlank() ? null : MessageParser.Line.of(MessageParser.LIVE, "【直播】", null, "", content, null);
            default -> null;
        };
        return new Result(tag, line == null ? List.of() : List.of(line));
    }

    private static MessageParser.Line named(int category, String title, MessageParser.Medal medal, String name, String body) {
        return name.isBlank() ? null : MessageParser.Line.of(category, title, medal, name, body, null);
    }
    private static MessageParser.Line gift(String user, String gift, long count, boolean total, String source) {
        MessageParser.Line line = MessageParser.giftLine(user, gift, count);
        return new MessageParser.Line(line.text(), line.color(), line.category(), line.title(), line.medal(), line.medalColor(), line.name(), line.body(),
            new MessageParser.Gift(user, gift, count, total, source));
    }
    private static String likeBody(int count) { return count > 1 ? " 为主播点赞了 x" + count : " 为主播点赞了"; }
    private static String name(String raw) { return limit(MessageParser.clean(raw).trim(), 32); }
    private static String limit(String value, int max) {
        if (value.length() <= max) return value;
        return value.substring(0, Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max);
    }

    /** 大小写不敏感地取字段。 */
    private static JsonElement get(JsonObject object, String key) {
        if (object == null) return null;
        JsonElement exact = object.get(key);
        if (exact != null) return exact;
        for (var entry : object.entrySet()) if (entry.getKey().equalsIgnoreCase(key)) return entry.getValue();
        return null;
    }
    private static boolean isNumber(JsonElement element) { return element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber(); }
    private static JsonObject object(JsonObject parent, String key) {
        JsonElement element = get(parent, key);
        if (element != null && element.isJsonObject()) return element.getAsJsonObject();
        // 部分工具把 Data 作为 JSON 字符串再编码一次。
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() && element.getAsString().length() < 65536) {
            try { JsonElement nested = JsonParser.parseString(element.getAsString()); if (nested.isJsonObject()) return nested.getAsJsonObject(); }
            catch (RuntimeException ignored) { }
        }
        return new JsonObject();
    }
    private static String string(JsonObject object, String... keys) {
        for (String key : keys) {
            JsonElement element = get(object, key);
            if (element != null && element.isJsonPrimitive()) { String value = element.getAsString(); if (!value.isBlank()) return value; }
        }
        return "";
    }
    private static long longValue(JsonObject object, String key, long fallback) {
        JsonElement element = get(object, key);
        try { return element != null && element.isJsonPrimitive() ? Math.max(0, Math.min(1_000_000, element.getAsLong())) : fallback; }
        catch (RuntimeException e) { return fallback; }
    }
    /** 颜色可为数字或 "#RRGGBB" 字符串；不做数量上限截断。 */
    private static int color(JsonObject object, int fallback) {
        JsonElement element = get(object, "color");
        if (element == null || !element.isJsonPrimitive()) return fallback;
        try {
            String text = element.getAsString().trim();
            if (text.startsWith("#")) return Integer.parseInt(text.substring(1), 16) & 0xFFFFFF;
            return (int) (element.getAsLong() & 0xFFFFFF);
        } catch (RuntimeException e) { return fallback; }
    }
    private static int integer(JsonObject object, String key, int fallback) { return (int) Math.min(Integer.MAX_VALUE, longValue(object, key, fallback)); }
    private static boolean bool(JsonObject object, String key) {
        JsonElement element = get(object, key);
        try { return element != null && element.isJsonPrimitive() && element.getAsBoolean(); } catch (RuntimeException e) { return false; }
    }
}
