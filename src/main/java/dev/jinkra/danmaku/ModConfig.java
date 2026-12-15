package dev.jinkra.danmaku;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** 2：1.1.5 起写入；低于此版本的文件才执行旧版迁移，避免覆盖用户显式选择的颜色。 */
    public static final int CURRENT_VERSION = 2;
    public int configVersion = CURRENT_VERSION;
    /** B站直播间房间号（旧版字段，保留以兼容）。 */
    public volatile String roomId = "";
    /** 配置界面当前选中的平台。 */
    public volatile String selectedPlatform = "bilibili";
    /** 其他平台的连接目标（平台 id → 房间号/地址）。 */
    public Map<String, String> targets = new LinkedHashMap<>();
    public volatile boolean filterDanmaku = false;
    public volatile boolean giftMessages = true;
    public volatile boolean autoReconnect = true;
    public volatile boolean superChatNotice = true;
    public volatile int messagesPerTick = 10;
    public volatile int usernameColor = 0xFFFFFF;
    /** 在用户名前显示粉丝勋章。 */
    public volatile boolean showMedal = true;
    /** 礼物连击合并窗口（秒），0 表示逐条显示。 */
    public volatile int giftMergeSeconds = 3;
    /** 记住扫码登录（仅 Windows，使用系统 DPAPI 加密保存）。 */
    public volatile boolean rememberLogin = false;
    public MessageStyle[] styles = defaults();
    public static MessageStyle[] defaults() {
        MessageStyle[] styles = new MessageStyle[MessageParser.CATEGORY_COUNT];
        for (int i = 0; i < styles.length; i++) styles[i] = new MessageStyle(MessageParser.COLORS[i]);
        // 进场和点赞在热门直播间极其频繁，默认关闭。
        styles[MessageParser.ENTER].enabled = false;
        styles[MessageParser.LIKE].enabled = false;
        return styles;
    }
    public static final class MessageStyle {
        public volatile boolean enabled = true, bold = false, italic = false, underline = false;
        public volatile int color, bodyColor;
        /** Gson 使用无参构造器，缺失字段保留默认值（否则 enabled 会变成 false）。 */
        public MessageStyle() { this(0xFFFFFF); }
        public MessageStyle(int color) { this.color = color; this.bodyColor = 0xE0E0E0; }
    }
    public void normalize() {
        MessageStyle[] fallback = defaults();
        if (styles == null) styles = fallback;
        if (styles.length != fallback.length) {
            // 旧版只有6类：保留已有设置，新增分类使用默认值。
            MessageStyle[] resized = Arrays.copyOf(styles, fallback.length);
            for (int i = styles.length; i < resized.length; i++) resized[i] = fallback[i];
            styles = resized;
        }
        for (int i = 0; i < styles.length; i++) {
            if (styles[i] == null) styles[i] = fallback[i];
            styles[i].color &= 0xFFFFFF;
            // 仅迁移旧版文件：1.0/1.1 没有 bodyColor 字段，曾以 0 或白色占位。
            if (configVersion < CURRENT_VERSION && (styles[i].bodyColor == 0 || styles[i].bodyColor == 0xFFFFFF)) styles[i].bodyColor = fallback[i].bodyColor;
            styles[i].bodyColor &= 0xFFFFFF;
        }
        messagesPerTick = Math.max(1, Math.min(30, messagesPerTick));
        giftMergeSeconds = Math.max(0, Math.min(10, giftMergeSeconds));
        if (configVersion < CURRENT_VERSION && usernameColor == 0) usernameColor = 0xFFFFFF;
        usernameColor &= 0xFFFFFF;
        if (roomId == null) roomId = "";
        if (selectedPlatform == null || selectedPlatform.isBlank()) selectedPlatform = "bilibili";
        targets = targets == null ? new LinkedHashMap<>() : new LinkedHashMap<>(targets);
        targets.entrySet().removeIf(entry -> entry.getKey() == null || entry.getValue() == null);
        configVersion = CURRENT_VERSION;
    }

    public synchronized String target(String platformId, String fallback) {
        if (platformId.equals("bilibili")) return roomId;
        return targets.getOrDefault(platformId, fallback);
    }
    public synchronized void setTarget(String platformId, String value) {
        if (platformId.equals("bilibili")) roomId = value; else targets.put(platformId, value);
    }

    public static ModConfig load(Path path) {
        try {
            if (Files.exists(path)) {
                JsonObject json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                ModConfig config = GSON.fromJson(json, ModConfig.class);
                if (config != null) {
                    if (!json.has("configVersion")) config.configVersion = 0;
                    config.normalize(); return config;
                }
            }
        } catch (IOException | RuntimeException e) { JinkraClient.LOG.warn("无法读取弹幕姬配置，使用默认值", e); }
        return new ModConfig();
    }
    public synchronized void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        // 先写临时文件再替换，避免游戏崩溃或磁盘满时留下半截配置。
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temp, GSON.toJson(this));
        try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
    }
}
