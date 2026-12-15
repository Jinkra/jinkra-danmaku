package dev.jinkra.danmaku;

import com.google.gson.*;
import java.util.List;

public final class MessageParser {
    public record Line(String text, int color, int category, String title, String name, String body) {
        public Line(String text, int color) { this(text, color, -1, "", "", text); }
        public Line(String text, int color, int category) { this(text, color, category, "", "", text); }
    }
    public static final String[] CATEGORY_NAMES = {"普通弹幕", "房管", "主播", "SuperChat", "礼物", "大航海"};
    public static List<Line> parse(JsonObject root, long anchorUid, ModConfig config) {
        return parse(root, anchorUid, config.filterDanmaku, config.giftMessages).stream()
            .filter(line -> line.category() < 0 || config.styles[line.category()].enabled)
            .filter(line -> config.superChatNotice || !line.text().equals("收到SuperChat！"))
            .toList();
    }
    public static final int WHITE = 0xFFFFFF, GREEN = 0x55FF55, GOLD = 0xFFAA00,
        DARK_RED = 0xAA0000, PURPLE = 0xAA00AA, ORANGE = 0xFF8800;
    private static final int[] COLORS = {WHITE, GREEN, GOLD, DARK_RED, PURPLE, ORANGE};
    private static final String[] SAMPLE_TITLES = {"【弹幕】", "【房管】", "【主播】", "【SuperChat ¥30】", "【礼物】", "【大航海】"};
    private static final String[] SAMPLE_BODIES = {"：你好，Minecraft！", "：你好，Minecraft！", "：你好，Minecraft！", "：你好，Minecraft！", " 赠送 小花花 x1个！", " 开通舰长！"};
    private MessageParser() {}
    /** 样式预览用的示例消息，头衔/用户名/正文分段，与真实消息渲染路径一致。 */
    public static Line sample(int category) {
        String title = SAMPLE_TITLES[category], name = "样式预览", body = SAMPLE_BODIES[category];
        return new Line(title + name + body, COLORS[category], category, title, name, body);
    }
    /** 事件名去掉 ":" 后缀；cmd 缺失或不是字符串时返回空串。 */
    public static String command(JsonObject root) { return string(root, "cmd").split(":", 2)[0]; }
    public static List<Line> parse(JsonObject root, long anchorUid, boolean filter, boolean gifts) {
        String command = command(root);
        if (command.equals("DANMU_MSG")) {
            if (filter) return List.of();
            JsonArray info = root.getAsJsonArray("info");
            JsonArray user = info.get(2).getAsJsonArray();
            long uid = user.get(0).getAsLong();
            boolean anchor = anchorUid > 0 && uid == anchorUid;
            boolean admin = user.size() > 2 && user.get(2).getAsInt() == 1;
            String title = anchor ? "【主播】" : admin ? "【房管】" : "【弹幕】";
            return List.of(new Line(title + clean(user.get(1).getAsString()) + "：" + clean(info.get(1).getAsString()), anchor ? GOLD : admin ? GREEN : WHITE, anchor ? 2 : admin ? 1 : 0, title, clean(user.get(1).getAsString()), "：" + clean(info.get(1).getAsString())));
        }
        JsonObject data = root.has("data") && root.get("data").isJsonObject() ? root.getAsJsonObject("data") : new JsonObject();
        if (command.equals("SEND_GIFT_V2")) {
            if (!gifts) return List.of();
            return dev.jinkra.danmaku.net.GiftV2Decoder.decode(string(data, "pb")).stream().map(g -> {
                String name = clean(g.username()), body = " 赠送 " + clean(g.name()) + " x" + g.quantity() + "个！";
                return new Line("【礼物】" + name + body, PURPLE, 4, "【礼物】", name, body);
            }).toList();
        }
        if ((command.equals("SEND_GIFT") || command.equals("COMBO_SEND")) && gifts) return gift(data);
        // Protocol fallback: event names change occasionally, but payload keys remain stable.
        boolean known = command.equals("SUPER_CHAT_MESSAGE") || command.equals("SUPER_CHAT_MESSAGE_JPN") || command.equals("SEND_GIFT") || command.equals("COMBO_SEND") || command.equals("GIFT_STAR_PROCESS") || command.equals("GUARD_BUY") || command.equals("USER_TOAST_MSG");
        if (!known && hasAny(data, "giftName", "gift_name", "gift_id") && hasAny(data, "num", "combo_num", "total_num")) return gifts ? gift(data) : List.of();
        if (!known && hasAny(data, "price", "rmb") && hasAny(data, "message", "message_trans") && data.has("user_info")) {
            return List.of(superChat(data));
        }
        if (!known && hasAny(data, "guard_level", "guardLevel") && hasAny(data, "username", "uname", "user_name")) return guardMessage(data);
        return switch (command) {
            case "SUPER_CHAT_MESSAGE", "SUPER_CHAT_MESSAGE_JPN" -> List.of(superChat(data), new Line("收到SuperChat！", DARK_RED, 3));
            case "SEND_GIFT", "COMBO_SEND", "GIFT_STAR_PROCESS" -> gifts ? gift(data) : List.of();
            case "GUARD_BUY", "USER_TOAST_MSG" -> guardMessage(data);
            case "NOTICE_MSG" -> noticeGift(data, gifts);
            default -> List.of();
        };
    }
    private static Line superChat(JsonObject data) {
        String title = "【SuperChat ¥" + clean(first(data, data, "price", "rmb")) + "】";
        String name = clean(string(object(data, "user_info"), "uname"));
        String body = "：" + clean(first(data, data, "message", "message_trans"));
        return new Line(title + name + body, DARK_RED, 3, title, name, body);
    }
    private static List<Line> noticeGift(JsonObject data, boolean gifts) {
        if (!gifts) return List.of();
        String message = first(data, data, "msg_common", "msg", "message");
        if (message.isBlank() || !(message.contains("赠送") || message.contains("送出") || message.contains("人气票"))) return List.of();
        return List.of(new Line("【礼物】" + clean(message), PURPLE, 4, "【礼物】", "", clean(message)));
    }
    private static String guard(int level) { return switch (level) { case 1 -> "总督"; case 2 -> "提督"; case 3 -> "舰长"; default -> "大航海"; }; }
    private static List<Line> guardMessage(JsonObject data) {
        int level = number(data, "guard_level", number(data, "guardLevel", 0));
        String name = first(data, data, "username", "uname", "user_name", "nickname");
        String role = first(data, data, "role_name", "guard_name");
        if (role.isBlank()) role = guard(level);
        if (name.isBlank()) name = "观众";
        return List.of(new Line("【大航海】" + clean(name) + " 开通" + clean(role) + "！", ORANGE, 5, "【大航海】", clean(name), " 开通" + clean(role) + "！"));
    }
    private static int number(JsonObject object, String key, int fallback) {
        try { return object.has(key) ? object.get(key).getAsInt() : fallback; } catch (RuntimeException ignored) { return fallback; }
    }
    private static boolean hasAny(JsonObject object, String... keys) {
        for (String key : keys) if (object.has(key) && !object.get(key).isJsonNull()) return true;
        return false;
    }
    private static List<Line> gift(JsonObject data) {
        data = unwrap(data);
        JsonObject user = data.has("user_info") && data.get("user_info").isJsonObject() ? data.getAsJsonObject("user_info") : data;
        String name = first(data, user, "uname", "username", "user_name", "nickname");
        if (name.isBlank()) name = first(object(user, "base"), object(object(data, "sender_uinfo"), "base"), "name", "uname", "nickname");
        String gift = first(data, data, "giftName", "gift_name", "giftNameStr", "gift_name_str", "name", "item_name");
        String count = first(data, data, "num", "combo_num", "total_num", "gift_num", "count");
        // Ignore gift-state/heartbeat events that do not contain actual gift details.
        if (name.isBlank() || gift.isBlank()) return List.of();
        if (count.isBlank()) count = "1";
        return List.of(new Line("【礼物】" + clean(name) + " 赠送 " + clean(gift) + " x" + clean(count) + "个！", PURPLE, 4, "【礼物】", clean(name), " 赠送 " + clean(gift) + " x" + clean(count) + "个！"));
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
