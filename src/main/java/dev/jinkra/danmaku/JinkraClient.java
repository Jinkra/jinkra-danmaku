package dev.jinkra.danmaku;

import dev.jinkra.danmaku.net.BilibiliConnection;
import dev.jinkra.danmaku.net.BilibiliAccount;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

public final class JinkraClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("JinkraDanmaku");
    private final Path configPath = FabricLoader.getInstance().getConfigDir().resolve("jinkra-danmaku.json");
    private final ArrayBlockingQueue<MessageParser.Line> pending = new ArrayBlockingQueue<>(512);
    private final ArrayBlockingQueue<MessageParser.Line> notices = new ArrayBlockingQueue<>(32);
    private final AtomicInteger dropped = new AtomicInteger();
    private final GiftDiagnostics giftDiagnostics = new GiftDiagnostics();
    private int ticks;
    private boolean inWorld;
    public ModConfig config;
    public BilibiliConnection connection;
    public final BilibiliAccount account = new BilibiliAccount();

    @Override public void onInitializeClient() {
        config = ModConfig.load(configPath);
        connection = new BilibiliConnection((json, anchor) -> {
            giftDiagnostics.received(json);
            String command = json.has("cmd") && json.get("cmd").isJsonPrimitive() ? json.get("cmd").getAsString().split(":", 2)[0] : "";
            boolean giftEvent = command.equals("SEND_GIFT") || command.equals("SEND_GIFT_V2") || command.equals("COMBO_SEND");
            try {
                var lines = MessageParser.parse(json, anchor, config);
                if (giftEvent && lines.isEmpty()) giftDiagnostics.report(json, config.giftMessages && config.styles[4].enabled ? "missing-details" : "disabled");
                int queued = 0, lost = 0;
                for (MessageParser.Line line : lines) {
                    if (!pending.offer(line)) { dropped.incrementAndGet(); lost++; }
                    else queued++;
                }
                giftDiagnostics.outcome(json, lines.size(), queued, lost, false);
            } catch (RuntimeException e) { giftDiagnostics.outcome(json, 0, 0, 0, true); if (giftEvent) giftDiagnostics.report(json, "parse-error"); LOG.debug("忽略格式未知的直播消息"); }
        }, this::notice);
        connection.configure(account::credentials, () -> config.autoReconnect);
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.jinkra_danmaku.config", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.jinkra_danmaku"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new ConfigScreen(client.currentScreen, this));
            boolean world = client.world != null;
            if (inWorld && !world) { connection.disconnect(); giftDiagnostics.flush(); pending.clear(); notices.clear(); }
            inWorld = world;
            if (!world) { pending.clear(); notices.clear(); dropped.set(0); return; }
            for (int i = 0; i < 4; i++) { MessageParser.Line line = notices.poll(); if (line == null) break; display(client, line); }
            for (int i = 0; i < config.messagesPerTick; i++) { MessageParser.Line line = pending.poll(); if (line == null) break; display(client, line); }
            if (++ticks % 100 == 0) {
                int count = dropped.getAndSet(0);
                if (count > 0) display(client, new MessageParser.Line("【Jinkra弹幕姬】消息过多，已跳过 " + count + " 条", 0xAAAAAA));
            }
            if (ticks % 600 == 0) {
                giftDiagnostics.flush();
                LOG.info("接收状态 {} 礼物开关={} 礼物样式={}", connection.diagnostics(), config.giftMessages, config.styles[4].enabled);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> { connection.close(); giftDiagnostics.flush(); account.close(); });
    }
    private void display(MinecraftClient client, MessageParser.Line line) {
        if (line.category() >= 0 && !config.styles[line.category()].enabled) return;
        client.inGameHud.getChatHud().addMessage(styled(line));
        if (line.category() == 4) giftDiagnostics.displayedGift();
    }
    public Text styled(MessageParser.Line line) {
        if (line.category() < 0) return Text.literal(line.text()).styled(s -> s.withColor(line.color()));
        ModConfig.MessageStyle style = config.styles[line.category()];
        if (line.category() == 3) return Text.literal(line.text()).styled(s -> s.withColor(style.color).withBold(style.bold).withItalic(style.italic).withUnderline(style.underline));
        return Text.empty().append(Text.literal(line.title()).styled(s -> s.withColor(style.color).withBold(style.bold).withItalic(style.italic).withUnderline(style.underline)))
            .append(Text.literal(line.name()).styled(s -> s.withColor(config.usernameColor)))
            .append(Text.literal(line.body()).styled(s -> s.withColor(style.bodyColor).withItalic(style.italic)));
    }
    public void preview(int category) { pending.offer(new MessageParser.Line("【样式预览】" + MessageParser.CATEGORY_NAMES[category] + "：你好，Minecraft！", 0xFFFFFF, category)); }
    public void notice(String text, int color) {
        MessageParser.Line line = new MessageParser.Line(text, color);
        if (!notices.offer(line)) { notices.poll(); notices.offer(line); }
    }
    public void connect(String roomId) { pending.clear(); notices.clear(); dropped.set(0); giftDiagnostics.reset(); connection.connect(roomId); }
    public void disconnect() { connection.disconnect(); giftDiagnostics.flush(); pending.clear(); dropped.set(0); }
    public void save() {
        try { config.save(configPath); }
        catch (Exception e) { LOG.warn("配置保存失败", e); notice("【Jinkra弹幕姬】配置保存失败", 0xFF5555); }
    }
}
