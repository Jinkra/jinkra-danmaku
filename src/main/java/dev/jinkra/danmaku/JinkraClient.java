package dev.jinkra.danmaku;

import com.google.gson.JsonObject;
import dev.jinkra.danmaku.net.BilibiliAccount;
import dev.jinkra.danmaku.net.BilibiliConnection;
import dev.jinkra.danmaku.net.CredentialStore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class JinkraClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("JinkraDanmaku");
    private static volatile JinkraClient instance;
    private final Path configPath = FabricLoader.getInstance().getConfigDir().resolve("jinkra-danmaku.json");
    private final ArrayBlockingQueue<MessageParser.Line> pending = new ArrayBlockingQueue<>(512);
    private final ArrayBlockingQueue<MessageParser.Line> notices = new ArrayBlockingQueue<>(32);
    private final AtomicInteger dropped = new AtomicInteger();
    private final AtomicBoolean maskedHintShown = new AtomicBoolean();
    private final GiftDiagnostics giftDiagnostics = new GiftDiagnostics();
    private final GiftAggregator gifts = new GiftAggregator(256);
    private volatile String lastLiveState = "";
    private int ticks;
    private boolean inWorld;
    public ModConfig config;
    public BilibiliConnection connection;
    public final BilibiliAccount account = new BilibiliAccount();
    public CredentialStore credentialStore;

    /** 供 Mod Menu 入口和开发测试使用。 */
    public static JinkraClient instance() { return instance; }

    @Override public void onInitializeClient() {
        instance = this;
        config = ModConfig.load(configPath);
        credentialStore = new CredentialStore(FabricLoader.getInstance().getConfigDir().resolve("jinkra-danmaku-login.bin"), CredentialStore.platformDefault());
        account.setListener(this::loginChanged);
        if (config.rememberLogin) credentialStore.load().ifPresent(saved -> account.restore(saved.credentials(), saved.name()));
        connection = new BilibiliConnection(this::accept, this::notice);
        connection.configure(account::credentials, () -> config.autoReconnect);
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.jinkra_danmaku.config", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.jinkra_danmaku"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new ConfigScreen(client.currentScreen, this));
            boolean world = client.world != null;
            if (inWorld && !world) { connection.disconnect(); giftDiagnostics.flush(); pending.clear(); notices.clear(); gifts.clear(); }
            inWorld = world;
            if (!world) { pending.clear(); notices.clear(); gifts.clear(); dropped.set(0); return; }
            long now = System.currentTimeMillis();
            for (MessageParser.Line line : gifts.drain(now, config.giftMergeSeconds * 1000L, 15_000)) enqueue(line);
            for (int i = 0; i < 4; i++) { MessageParser.Line line = notices.poll(); if (line == null) break; display(client, line); }
            for (int i = 0; i < config.messagesPerTick; i++) { MessageParser.Line line = pending.poll(); if (line == null) break; display(client, line); }
            if (++ticks % 100 == 0) {
                int count = dropped.getAndSet(0);
                if (count > 0) display(client, new MessageParser.Line("【Jinkra弹幕姬】消息过多，已跳过 " + count + " 条", 0xAAAAAA));
            }
            if (ticks % 600 == 0) {
                giftDiagnostics.flush();
                LOG.info("接收状态 {} 礼物开关={} 礼物样式={}", connection.diagnostics(), config.giftMessages, config.styles[MessageParser.GIFT].enabled);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> { connection.close(); giftDiagnostics.flush(); account.close(); });
    }

    /** 直播事件入口（网络线程）。开发测试模组也通过它注入模拟事件，走与真实事件完全相同的路径。 */
    public void accept(JsonObject json, long anchor) {
        giftDiagnostics.received(json);
        String command = MessageParser.command(json);
        boolean giftEvent = command.equals("SEND_GIFT") || command.equals("SEND_GIFT_V2") || command.equals("COMBO_SEND");
        try {
            List<MessageParser.Line> lines = MessageParser.parse(json, anchor, config);
            if (giftEvent && lines.isEmpty()) giftDiagnostics.report(json, config.giftMessages && config.styles[MessageParser.GIFT].enabled ? "missing-details" : "disabled");
            int queued = 0, lost = 0;
            long now = System.currentTimeMillis();
            for (MessageParser.Line line : lines) {
                if (!account.loggedIn() && line.name().contains("*") && maskedHintShown.compareAndSet(false, true))
                    notice("【Jinkra弹幕姬】匿名连接时B站会隐藏部分用户名（显示为*），扫码登录后可看到完整昵称", 0xAAAAAA);
                if (line.category() == MessageParser.LIVE) {
                    // 开播/下播事件常被重复下发，仅在状态变化时显示。
                    if (line.body().equals(lastLiveState)) continue;
                    lastLiveState = line.body();
                }
                if (line.gift() != null && config.giftMergeSeconds > 0) {
                    for (MessageParser.Line forced : gifts.offer(line.gift(), now)) enqueue(forced);
                    queued++;
                    continue;
                }
                if (enqueue(line)) queued++; else lost++;
            }
            giftDiagnostics.outcome(json, lines.size(), queued, lost, false);
        } catch (RuntimeException e) {
            giftDiagnostics.outcome(json, 0, 0, 0, true);
            if (giftEvent) giftDiagnostics.report(json, "parse-error");
            LOG.debug("忽略格式未知的直播消息");
        }
    }
    private boolean enqueue(MessageParser.Line line) {
        if (pending.offer(line)) return true;
        dropped.incrementAndGet();
        return false;
    }
    private void display(MinecraftClient client, MessageParser.Line line) {
        if (line.category() >= 0 && !config.styles[line.category()].enabled) return;
        client.inGameHud.getChatHud().addMessage(styled(line));
        if (line.category() == MessageParser.GIFT) giftDiagnostics.displayedGift();
    }
    public Text styled(MessageParser.Line line) {
        if (line.category() < 0) return Text.literal(line.text()).styled(s -> s.withColor(line.color()));
        ModConfig.MessageStyle style = config.styles[line.category()];
        Style title = Style.EMPTY.withColor(style.color).withBold(style.bold).withItalic(style.italic).withUnderline(style.underline);
        boolean medal = config.showMedal && !line.medal().isEmpty();
        if (line.category() == MessageParser.SUPER_CHAT) {
            // SuperChat 整条使用头衔样式；兼容只有 text 的旧式行（如“收到SuperChat！”）。
            if (line.title().isEmpty()) return Text.literal(line.text()).setStyle(title);
            return Text.literal(line.title() + (medal ? line.medal() : "") + line.name() + line.body()).setStyle(title);
        }
        MutableText text = Text.empty().append(Text.literal(line.title()).setStyle(title));
        if (medal) text.append(Text.literal(line.medal()).styled(s -> s.withColor(MessageParser.readableColor(line.medalColor()))));
        return text.append(Text.literal(line.name()).styled(s -> s.withColor(config.usernameColor)))
            .append(Text.literal(line.body()).styled(s -> s.withColor(style.bodyColor).withItalic(style.italic)));
    }
    public void preview(int category) { pending.offer(MessageParser.sample(category)); }
    public void notice(String text, int color) {
        MessageParser.Line line = new MessageParser.Line(text, color);
        if (!notices.offer(line)) { notices.poll(); notices.offer(line); }
    }
    public void connect(String roomId) {
        pending.clear(); notices.clear(); gifts.clear(); dropped.set(0); giftDiagnostics.reset();
        maskedHintShown.set(false); lastLiveState = "";
        connection.connect(roomId);
    }
    public void disconnect() { connection.disconnect(); giftDiagnostics.flush(); pending.clear(); gifts.clear(); dropped.set(0); }
    public void save() {
        try { config.save(configPath); }
        catch (Exception e) { LOG.warn("配置保存失败", e); notice("【Jinkra弹幕姬】配置保存失败", 0xFF5555); }
    }
    /** 切换“记住登录”：开启时立即保存当前登录，关闭时删除已保存的凭据。 */
    public void setRememberLogin(boolean remember) {
        config.rememberLogin = remember && credentialStore.available();
        save();
        loginChanged(account.credentials(), account.loginName());
    }
    private void loginChanged(BilibiliAccount.Credentials credentials, String name) {
        if (!config.rememberLogin || credentials.uid() <= 0) { credentialStore.delete(); return; }
        try { credentialStore.save(credentials, name); }
        catch (Exception e) { LOG.warn("登录凭据保存失败：{}", e.getClass().getSimpleName()); notice("【Jinkra弹幕姬】登录凭据保存失败", 0xFF5555); }
    }
}
