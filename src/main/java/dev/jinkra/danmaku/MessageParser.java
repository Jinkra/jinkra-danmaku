package dev.jinkra.danmaku;

import com.google.gson.*;
import dev.jinkra.danmaku.net.GiftV2Decoder;
import dev.jinkra.danmaku.net.InteractV2Decoder;
import java.util.List;

public final class MessageParser {
    /**
     * 一条聊天输出。text 为完整纯文本（日志/测试/兜底渲染），其余字段供分段着色。
     * gift 非空时表示可参与连击合并的礼物事件。
     */
    public record Line(String text, int color, int category, String title, String medal, int medalColor, String name, String body, Gift gift) {
        public Line(String text, int color) { this(text, color, -1, "", "", 0, "", text, null); }
        public Line(String text, int color, int category) { this(text, color, category, "", "", 0, "", text, null); }
        public Line(String text, int color, int category, String title, String name, String body) { this(text, color, category, title, "", 0, name, body, null); }
        public static Line of(int category, String title, Medal medal, String name, String body, Gift gift) {
            String medalText = medal == null ? "" : medal.text();
            return new Line(title + medalText + name + body, COLORS[category], category, title, medalText, medal == null ? 0 : medal.color(), name, body, gift);
        }
        /** 加上平台标识（如“[抖音]”），用于同时连接多个平台时区分来源。 */
        public Line withTag(String tag) {
            if (tag == null || tag.isEmpty()) return this;
            String prefix = "[" + tag + "]";
            return new Line(prefix + text, color, category, category < 0 ? title : prefix + title, medal, medalColor, name, category < 0 ? prefix + body : body, gift);
        }
    }
    /** total=true 表示事件携带的是累计数量（如 COMBO_SEND），否则为本次增量。source 用于跨事件去重。 */
    public record Gift(String user, String name, long count, boolean total, String source) {}
    public record Medal(String name, int level, int color) {
        public String text() { return "[" + name + "|" + level + "] "; }
    }

    public static final String[] CATEGORY_NAMES = {"普通弹幕", "房管", "主播", "SuperChat", "礼物", "大航海", "进场", "关注/分享", "点赞", "开播/下播"};
    public static final int CATEGORY_COUNT = CATEGORY_NAMES.length;
    public static final int DANMAKU = 0, ADMIN = 1, ANCHOR = 2, SUPER_CHAT = 3, GIFT = 4, GUARD = 5, ENTER = 6, FOLLOW = 7, LIKE = 8, LIVE = 9;
    public static final int WHITE = 0xFFFFFF, GREEN = 0x55FF55, GOLD = 0xFFAA00,
        DARK_RED = 0xAA0000, PURPLE = 0xAA00AA, ORANGE = 0xFF8800, GRAY = 0xAAAAAA, AQUA = 0x55FFFF, PINK = 0xFF55FF, YELLOW = 0xFFFF55;
    public static final int[] COLORS = {WHITE, GREEN, GOLD, DARK_RED, PURPLE, ORANGE, GRAY, AQUA, PINK, YELLOW};
    private static final String[] SAMPLE_TITLES = {"【弹幕】", "【房管】", "【主播】", "【SuperChat ¥30】", "【礼物】", "【大航海】", "【进场】", "【关注】", "【点赞】", "【直播】"};
    private static final String[] SAMPLE_BODIES = {"：你好，Minecraft！", "：你好，Minecraft！", "：你好，Minecraft！", "：你好，Minecraft！",
        " 赠送 小花花 x1个！", " 开通舰长！", " 进入直播间", " 关注了主播", " 为主播点赞了", " 直播间开播了！"};
    private static final Medal SAMPLE_MEDAL = new Medal("粉丝团", 12, 0x5C7CFA);

    private MessageParser() {}

    public static List<Line> parse(JsonObject root, long anchorUid, ModConfig config) {
        return parse(root, anchorUid, config.filterDanmaku, config.giftMessages).stream()
            .filter(line -> line.category() < 0 || config.styles[line.category()].enabled)
            .filter(line -> config.superChatNotice || !line.text().equals("收到SuperChat！"))
            .toList();
    }

    /** 样式预览用的示例消息，头衔/勋章/用户名/正文分段，与真实消息渲染路径一致。 */
    public static Line sample(int category) {
        Medal medal = category <= SUPER_CHAT || category == ENTER ? SAMPLE_MEDAL : null;
        return Line.of(category, SAMPLE_TITLES[category], medal, "样式预览", SAMPLE_BODIES[category], null);
    }
    /** 礼物合并后的输出行。 */
    public static Line giftLine(String user, String gift, long count) {
        return Line.of(GIFT, "【礼物】", null, user, " 赠送 " + gift + " x" + count + "个！", null);
    }
    /**
     * B站勋章颜色常为深色（如 #1A544B），在半透明黑色聊天背景上难以辨认。
     * 亮度不足时与白色混合，保持色相的同时保证可读性。
     */
    public static int readableColor(int color) {
        int r = color >> 16 & 0xFF, g = color >> 8 & 0xFF, b = color & 0xFF;
        double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        if (luminance >= 110) return color & 0xFFFFFF;
        double mix = Math.min(0.6, (110 - luminance) / 160 + 0.25);
        r += (int) Math.round((255 - r) * mix); g += (int) Math.round((255 - g) * mix); b += (int) Math.round((255 - b) * mix);
        return r << 16 | g << 8 | b;
    }
    /** 扩展平台交来的行是否可以安全显示（分类不越界、字段非空、不含 § 格式码）。 */
    public static boolean isValid(Line line) {
        return line != null && line.category() >= -1 && line.category() < MessageParser.CATEGORY_COUNT
            && line.text() != null && line.title() != null && line.medal() != null && line.name() != null && line.body() != null
            && line.text().indexOf('\u00a7') < 0 && line.name().indexOf('\u00a7') < 0 && line.body().indexOf('\u00a7') < 0 && line.title().indexOf('\u00a7') < 0
            && (line.gift() == null || line.gift().user() != null && line.gift().name() != null && line.gift().source() != null);
    }
    /** 事件名去掉 ":" 后缀；cmd 缺失或不是字符串时返回空串。 */
    public static String command(JsonObject root) { return string(root, "cmd").split(":", 2)[0]; }

    public static List<Line> parse(JsonObject root, long anchorUid, boolean filter, boolean gifts) {
        String command = command(root);
        if (command.equals("DANMU_MSG")) return filter ? List.of() : danmaku(root.getAsJsonArray("info"), anchorUid);
        JsonObject data = object(root, "data");
        switch (command) {
            case "SEND_GIFT_V2" -> {
                if (!gifts) return List.of();
                return GiftV2Decoder.decode(string(data, "pb")).stream()
                    .map(g -> giftLineWithInfo(clean(g.username()), clean(g.name()), g.quantity(), false, "V2")).toList();
            }
            case "INTERACT_WORD_V2" -> {
                InteractV2Decoder.Interact interact = InteractV2Decoder.decode(string(data, "pb"));
                Medal medal = interact.medalName().isBlank() ? null : new Medal(clean(interact.medalName()), interact.medalLevel(), interact.medalColor());
                return interact(interact.type(), clean(interact.username()), medal);
            }
            case "INTERACT_WORD" -> {
                JsonObject fans = object(data, "fans_medal");
                String medalName = string(fans, "medal_name");
                Medal medal = medalName.isBlank() ? null : new Medal(clean(medalName), number(fans, "medal_level", 0), number(fans, "medal_color", WHITE));
                return interact(number(data, "msg_type", 0), clean(string(data, "uname")), medal);
            }
            case "LIKE_INFO_V3_CLICK" -> {
                String name = clean(string(data, "uname"));
                String text = clean(string(data, "like_text"));
                if (name.isBlank()) return List.of();
                return List.of(Line.of(LIKE, "【点赞】", null, name, " " + (text.isBlank() ? "为主播点赞了" : text), null));
            }
            case "LIVE" -> { return List.of(Line.of(LIVE, "【直播】", null, "", "直播间开播了！", null)); }
            case "PREPARING" -> { return List.of(Line.of(LIVE, "【直播】", null, "", "主播已下播", null)); }
            default -> { }
        }
        if ((command.equals("SEND_GIFT") || command.equals("COMBO_SEND")) && gifts) return gift(data, command.equals("COMBO_SEND"), command);
        // Protocol fallback: event names change occasionally, but payload keys remain stable.
        boolean known = command.equals("SUPER_CHAT_MESSAGE") || command.equals("SUPER_CHAT_MESSAGE_JPN") || command.equals("SEND_GIFT") || command.equals("COMBO_SEND") || command.equals("GIFT_STAR_PROCESS") || command.equals("GUARD_BUY") || command.equals("USER_TOAST_MSG");
        if (!known && hasAny(data, "giftName", "gift_name", "gift_id") && hasAny(data, "num", "combo_num", "total_num")) return gifts ? gift(data, false, "OTHER") : List.of();
        if (!known && hasAny(data, "price", "rmb") && hasAny(data, "message", "message_trans") && data.has("user_info")) return List.of(superChat(data));
        if (!known && hasAny(data, "guard_level", "guardLevel") && hasAny(data, "username", "uname", "user_name")) return guardMessage(data);
        return switch (command) {
            case "SUPER_CHAT_MESSAGE", "SUPER_CHAT_MESSAGE_JPN" -> List.of(superChat(data), new Line("收到SuperChat！", DARK_RED, SUPER_CHAT));
            case "SEND_GIFT", "COMBO_SEND", "GIFT_STAR_PROCESS" -> gifts ? gift(data, false, command) : List.of();
            case "GUARD_BUY", "USER_TOAST_MSG" -> guardMessage(data);
            case "NOTICE_MSG" -> noticeGift(data, gifts);
            default -> List.of();
        };
    }

    private static List<Line> danmaku(JsonArray info, long anchorUid) {
        JsonArray user = info.get(2).getAsJsonArray();
        long uid = user.get(0).getAsLong();
        boolean anchor = anchorUid > 0 && uid == anchorUid;
        boolean admin = user.size() > 2 && user.get(2).getAsInt() == 1;
        int category = anchor ? ANCHOR : admin ? ADMIN : DANMAKU;
        String title = anchor ? "【主播】" : admin ? "【房管】" : "【弹幕】";
        String text = clean(info.get(1).getAsString());
        // info[0][12]==1 且 info[0][13] 为对象时是表情包弹幕，文本是表情名。
        JsonArray meta = info.get(0).isJsonArray() ? info.get(0).getAsJsonArray() : new JsonArray();
        boolean sticker = meta.size() > 13 && meta.get(12).isJsonPrimitive() && meta.get(12).getAsInt() == 1 && meta.get(13).isJsonObject();
        return List.of(Line.of(category, title, danmakuMedal(info), clean(user.get(1).getAsString()), "：" + (sticker ? "[表情]" : "") + text, null));
    }
    /** info[3] = [等级, 勋章名, 主播名, 房间号, 颜色, ...]；未佩戴时为空数组。 */
    private static Medal danmakuMedal(JsonArray info) {
        try {
            if (info.size() <= 3 || !info.get(3).isJsonArray()) return null;
            JsonArray medal = info.get(3).getAsJsonArray();
            if (medal.size() < 2) return null;
            String name = clean(medal.get(1).getAsString());
            if (name.isBlank()) return null;
            int color = medal.size() > 4 && medal.get(4).isJsonPrimitive() ? medal.get(4).getAsInt() & 0xFFFFFF : WHITE;
            return new Medal(name, medal.get(0).getAsInt(), color == 0 ? WHITE : color);
        } catch (RuntimeException ignored) { return null; }
    }
    /** msg_type：1 进场，2 关注，3 分享，4 特别关注，5 互相关注。 */
    private static List<Line> interact(int type, String name, Medal medal) {
        if (name.isBlank()) return List.of();
        return switch (type) {
            case 1 -> List.of(Line.of(ENTER, "【进场】", medal, name, " 进入直播间", null));
            case 2 -> List.of(Line.of(FOLLOW, "【关注】", null, name, " 关注了主播", null));
            case 3 -> List.of(Line.of(FOLLOW, "【分享】", null, name, " 分享了直播间", null));
            case 4 -> List.of(Line.of(FOLLOW, "【关注】", null, name, " 特别关注了主播", null));
            case 5 -> List.of(Line.of(FOLLOW, "【关注】", null, name, " 与主播互相关注了", null));
            default -> List.of();
        };
    }
    private static Line superChat(JsonObject data) {
        String title = "【SuperChat ¥" + clean(first(data, data, "price", "rmb")) + "】";
        String name = clean(string(object(data, "user_info"), "uname"));
        String body = "：" + clean(first(data, data, "message", "message_trans"));
        return new Line(title + name + body, DARK_RED, SUPER_CHAT, title, name, body);
    }
    private static List<Line> noticeGift(JsonObject data, boolean gifts) {
        if (!gifts) return List.of();
        String message = first(data, data, "msg_common", "msg", "message");
        if (message.isBlank() || !(message.contains("赠送") || message.contains("送出") || message.contains("人气票"))) return List.of();
        return List.of(new Line("【礼物】" + clean(message), PURPLE, GIFT, "【礼物】", "", clean(message)));
    }
    private static String guard(int level) { return switch (level) { case 1 -> "总督"; case 2 -> "提督"; case 3 -> "舰长"; default -> "大航海"; }; }
    private static List<Line> guardMessage(JsonObject data) {
        int level = number(data, "guard_level", number(data, "guardLevel", 0));
        String name = first(data, data, "username", "uname", "user_name", "nickname");
        String role = first(data, data, "role_name", "guard_name");
        if (role.isBlank()) role = guard(level);
        if (name.isBlank()) name = "观众";
        return List.of(Line.of(GUARD, "【大航海】", null, clean(name), " 开通" + clean(role) + "！", null));
    }
    private static int number(JsonObject object, String key, int fallback) {
        try { return object.has(key) ? object.get(key).getAsInt() : fallback; } catch (RuntimeException ignored) { return fallback; }
    }
    private static boolean hasAny(JsonObject object, String... keys) {
        for (String key : keys) if (object.has(key) && !object.get(key).isJsonNull()) return true;
        return false;
    }
    private static Line giftLineWithInfo(String user, String gift, long count, boolean total, String source) {
        Line line = giftLine(user, gift, count);
        return new Line(line.text(), line.color(), line.category(), line.title(), line.medal(), line.medalColor(), line.name(), line.body(), new Gift(user, gift, count, total, source));
    }
    private static List<Line> gift(JsonObject data, boolean total, String source) {
        data = unwrap(data);
        JsonObject user = data.has("user_info") && data.get("user_info").isJsonObject() ? data.getAsJsonObject("user_info") : data;
        String name = first(data, user, "uname", "username", "user_name", "nickname");
        if (name.isBlank()) name = first(object(user, "base"), object(object(data, "sender_uinfo"), "base"), "name", "uname", "nickname");
        String gift = first(data, data, "giftName", "gift_name", "giftNameStr", "gift_name_str", "name", "item_name");
        String count = first(data, data, "num", "combo_num", "total_num", "gift_num", "count");
        // Ignore gift-state/heartbeat events that do not contain actual gift details.
        if (name.isBlank() || gift.isBlank()) return List.of();
        long quantity;
        try { quantity = count.isBlank() ? 1 : Math.max(1, Long.parseLong(count.trim())); }
        catch (NumberFormatException e) { quantity = 1; }
        return List.of(giftLineWithInfo(clean(name), clean(gift), quantity, total, source));
    }
    private static JsonObject unwrap(JsonObject data) {
        JsonObject current = data;
        JsonObject merged = data.deepCopy();
        for (int i = 0; i < 3 && current.has("data") && current.get("data").isJsonObject(); i++) {
            JsonObject nested = current.getAsJsonObject("data");
            for (var entry : nested.entrySet()) {
                if (!merged.has(entry.getKey()) || merged.get(entry.getKey()).isJsonNull()) merged.add(entry.getKey(), entry.getValue());
            }
            current = nested;
        }
        return merged;
    }
    private static JsonObject object(JsonObject parent, String key) {
        return parent != null && parent.has(key) && parent.get(key).isJsonObject() ? parent.getAsJsonObject(key) : new JsonObject();
    }
    private static String first(JsonObject primary, JsonObject secondary, String... keys) {
        for (String key : keys) { String value = string(primary, key); if (!value.isBlank()) return value; value = string(secondary, key); if (!value.isBlank()) return value; }
        return "";
    }
    private static String string(JsonObject object, String key) { return object != null && object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : ""; }
    public static String clean(String value) {
        // 先替换控制字符，再去掉 § 及其后一个字符（含行尾孤立的 §），避免伪造聊天格式。
        String clean = value.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").replaceAll("§.?", "");
        if (clean.length() <= 1000) return clean;
        return clean.substring(0, Character.isHighSurrogate(clean.charAt(999)) ? 999 : 1000);
    }
}
