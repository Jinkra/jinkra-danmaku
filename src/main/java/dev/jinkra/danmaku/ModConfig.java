package dev.jinkra.danmaku;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public volatile String roomId = "";
    public volatile boolean filterDanmaku = false;
    public volatile boolean giftMessages = true;
    public volatile boolean autoReconnect = true;
    public volatile boolean superChatNotice = true;
    public volatile int messagesPerTick = 10;
    public volatile int usernameColor = 0xFFFFFF;
    public MessageStyle[] styles = defaults();
    public static MessageStyle[] defaults() {
        return new MessageStyle[]{new MessageStyle(0xFFFFFF), new MessageStyle(0x55FF55),
            new MessageStyle(0xFFAA00), new MessageStyle(0xAA0000), new MessageStyle(0xAA00AA), new MessageStyle(0xFF8800)};
    }
    public static final class MessageStyle {
        public volatile boolean enabled = true, bold = false, italic = false, underline = false;
        public volatile int color, bodyColor;
        public MessageStyle(int color) { this.color = color; this.bodyColor = 0xE0E0E0; }
    }
    public void normalize() {
        MessageStyle[] fallback = defaults();
        if (styles == null || styles.length != 6) styles = fallback;
        for (int i = 0; i < 6; i++) {
            if (styles[i] == null) styles[i] = fallback[i];
            styles[i].color &= 0xFFFFFF;
            // Migrate 1.0/1.1 configs, which had no bodyColor field. Zero was never a useful default.
            if (styles[i].bodyColor == 0 || styles[i].bodyColor == 0xFFFFFF) styles[i].bodyColor = fallback[i].bodyColor;
            styles[i].bodyColor &= 0xFFFFFF;
        }
        messagesPerTick = Math.max(1, Math.min(30, messagesPerTick));
        if (usernameColor == 0) usernameColor = 0xFFFFFF;
        usernameColor &= 0xFFFFFF;
        // Older config files may omit this field; Gson then supplies false.
        // Preserve explicit false in current files, but default a completely empty legacy config to enabled.
        if (roomId.isBlank() && !filterDanmaku && !superChatNotice && !autoReconnect) giftMessages = true;
    }

    public static ModConfig load(Path path) {
        try {
            if (Files.exists(path)) {
                ModConfig config = GSON.fromJson(Files.readString(path), ModConfig.class);
                if (config != null) { if (config.roomId == null) config.roomId = ""; config.normalize(); return config; }
            }
        } catch (IOException | RuntimeException e) { JinkraClient.LOG.warn("无法读取弹幕姬配置，使用默认值", e); }
        return new ModConfig();
    }
    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(this));
    }
}
