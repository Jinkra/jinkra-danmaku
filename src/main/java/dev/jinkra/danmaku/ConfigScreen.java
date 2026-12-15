package dev.jinkra.danmaku;

import dev.jinkra.danmaku.compat.BaseScreen;
import dev.jinkra.danmaku.platform.LiveConnection;
import dev.jinkra.danmaku.platform.LivePlatform;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class ConfigScreen extends BaseScreen {
    /** 内容总高度；按窗口居中，最小 GUI 高度 240 时仍完整显示。 */
    private static final int CONTENT_HEIGHT = 220;
    private final Screen parent;
    private final JinkraClient mod;
    private TextFieldWidget target;
    private String draft;
    private int top;
    private String validation = "";
    public ConfigScreen(Screen parent, JinkraClient mod) {
        super(Text.literal("Jinkra弹幕姬")); this.parent = parent; this.mod = mod;
    }
    private LivePlatform platform() {
        LivePlatform platform = mod.platform(mod.config.selectedPlatform);
        return platform != null ? platform : mod.platforms().get(0);
    }
    @Override protected void init() {
        top = Math.max(18, (height - CONTENT_HEIGHT) / 2 + 6);
        int x = width / 2 - 130;
        LivePlatform platform = platform();
        addDrawableChild(ButtonWidget.builder(Text.literal("平台：" + platform.name()), button -> {
            rememberTarget();
            int index = mod.platforms().indexOf(platform());
            mod.config.selectedPlatform = mod.platforms().get((index + 1) % mod.platforms().size()).id();
            mod.save(); draft = null; validation = "";
            clearAndInit();
        }).dimensions(x, top, 260, 20).build());
        target = new TextFieldWidget(textRenderer, x, top + 36, 260, 20, Text.literal(platform.targetLabel()));
        target.setMaxLength(256);
        target.setText(draft == null ? mod.config.target(platform.id(), platform.defaultTarget()) : draft);
        target.setChangedListener(value -> draft = value);
        addDrawableChild(target);
        ButtonWidget connect = addDrawableChild(ButtonWidget.builder(Text.literal("连接 / 重连"), button -> {
            String value = target.getText().trim();
            String error = platform().validate(value);
            if (error != null) { validation = error; return; }
            validation = ""; mod.config.setTarget(platform().id(), value); mod.save(); mod.connect(platform().id(), value);
        }).dimensions(x, top + 60, 126, 20).build());
        // 不在世界中时聊天框不可见，消息会被丢弃，因此禁止连接（例如从 Mod Menu 打开时）。
        connect.active = client != null && client.world != null;
        addDrawableChild(ButtonWidget.builder(Text.literal("断开连接"), button -> mod.disconnect(platform().id())).dimensions(x + 134, top + 60, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(filterLabel(), button -> {
            mod.config.filterDanmaku = !mod.config.filterDanmaku; button.setMessage(filterLabel()); mod.save();
        }).dimensions(x, top + 84, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(giftLabel(), button -> {
            mod.config.giftMessages = !mod.config.giftMessages; button.setMessage(giftLabel()); mod.save();
        }).dimensions(x, top + 108, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("消息与文字样式"), button -> {
            rememberTarget(); client.setScreen(new StyleScreen(this, mod));
        }).dimensions(x, top + 132, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("B站扫码登录"), button -> {
            rememberTarget(); client.setScreen(new LoginScreen(this, mod));
        }).dimensions(x + 134, top + 132, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), button -> close()).dimensions(x, top + 200, 260, 20).build());
        setInitialFocus(target);
    }
    private Text filterLabel() { return Text.literal("过滤滚动弹幕：" + (mod.config.filterDanmaku ? "开" : "关")); }
    private Text giftLabel() { return Text.literal("礼物提示（仅聊天框）：" + (mod.config.giftMessages ? "开" : "关")); }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBase(context, mouseX, mouseY, delta);
        int x = width / 2 - 130;
        LivePlatform platform = platform();
        LiveConnection connection = mod.connection(platform.id());
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top - 14, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, platform.targetLabel(), x, top + 25, 0xFFFFFF);
        String info = switch (platform.id()) {
            case "bilibili" -> mod.account.state();
            case "bridge" -> "需在本机运行弹幕抓取工具（如 BarrageGrab）";
            default -> "扩展平台：" + platform.name();
        };
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(info, 260), x, top + 156, 0xCCCCCC);
        String others = others(platform);
        String diagnostics = connection.diagnostics();
        String line = diagnostics.isEmpty() ? others : others.isEmpty() ? diagnostics : diagnostics + "  |  " + others;
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(line, 260), x, top + 167, 0xCCCCCC);
        String status = !validation.isEmpty() ? validation
            : client != null && client.world == null ? "请先进入世界，再连接直播间" : "状态：" + connection.status();
        var lines = textRenderer.wrapLines(Text.literal(status), 260);
        for (int i = 0; i < Math.min(2, lines.size()); i++) context.drawTextWithShadow(textRenderer, lines.get(i), x, top + 178 + i * 10, validation.isEmpty() ? 0xCCCCCC : 0xFF5555);
    }
    /** 其他平台若在连接中，附加简短提示。 */
    private String others(LivePlatform current) {
        StringBuilder text = new StringBuilder();
        for (LivePlatform other : mod.platforms()) {
            if (other == current) continue;
            String status = mod.connection(other.id()).status();
            if (!status.startsWith("断开")) text.append(text.isEmpty() ? "" : "，").append(other.tag()).append(status.equals("已连接") ? "已连接" : "连接中");
        }
        return text.toString();
    }
    /** 只保存合法或清空的目标，避免把无效输入写进配置。 */
    private void rememberTarget() {
        if (target == null) return;
        String value = target.getText().trim();
        if (value.isEmpty() || platform().validate(value) == null) { mod.config.setTarget(platform().id(), value); mod.save(); }
    }
    @Override public void close() {
        rememberTarget();
        if (client != null) client.setScreen(parent);
    }
    @Override public boolean shouldPause() { return false; }
}
