package dev.jinkra.danmaku;

import dev.jinkra.danmaku.compat.BaseScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class ConfigScreen extends BaseScreen {
    /** 内容总高度；按窗口居中，最小 GUI 高度 240 时仍完整显示。 */
    private static final int CONTENT_HEIGHT = 196;
    private final Screen parent;
    private final JinkraClient mod;
    private TextFieldWidget room;
    private String draft;
    private int top;
    private String validation = "";
    public ConfigScreen(Screen parent, JinkraClient mod) {
        super(Text.literal("Jinkra弹幕姬")); this.parent = parent; this.mod = mod;
    }
    @Override protected void init() {
        top = Math.max(18, (height - CONTENT_HEIGHT) / 2 + 6);
        int x = width / 2 - 130;
        room = new TextFieldWidget(textRenderer, x, top + 12, 260, 20, Text.literal("B站直播间房间号"));
        room.setMaxLength(18); room.setText(draft == null ? mod.config.roomId : draft);
        room.setChangedListener(value -> draft = value);
        addDrawableChild(room);
        ButtonWidget connect = addDrawableChild(ButtonWidget.builder(Text.literal("连接 / 重连"), button -> {
            String value = room.getText().trim();
            if (!value.matches("[1-9][0-9]{0,17}")) { validation = "请输入有效的正整数房间号"; return; }
            validation = ""; mod.config.roomId = value; mod.save(); mod.connect(value);
        }).dimensions(x, top + 36, 126, 20).build());
        // 不在世界中时聊天框不可见，消息会被丢弃，因此禁止连接（例如从 Mod Menu 打开时）。
        connect.active = client != null && client.world != null;
        addDrawableChild(ButtonWidget.builder(Text.literal("断开连接"), button -> mod.disconnect()).dimensions(x + 134, top + 36, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(filterLabel(), button -> {
            mod.config.filterDanmaku = !mod.config.filterDanmaku; button.setMessage(filterLabel()); mod.save();
        }).dimensions(x, top + 60, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(giftLabel(), button -> {
            mod.config.giftMessages = !mod.config.giftMessages; button.setMessage(giftLabel()); mod.save();
        }).dimensions(x, top + 84, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("消息与文字样式"), button -> {
            rememberRoom(); client.setScreen(new StyleScreen(this, mod));
        }).dimensions(x, top + 108, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("B站扫码登录"), button -> {
            rememberRoom(); client.setScreen(new LoginScreen(this, mod));
        }).dimensions(x + 134, top + 108, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), button -> close()).dimensions(x, top + 176, 260, 20).build());
        setInitialFocus(room);
    }
    private Text filterLabel() { return Text.literal("过滤滚动弹幕：" + (mod.config.filterDanmaku ? "开" : "关")); }
    private Text giftLabel() { return Text.literal("礼物提示（仅聊天框）：" + (mod.config.giftMessages ? "开" : "关")); }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBase(context, mouseX, mouseY, delta);
        int x = width / 2 - 130;
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top - 14, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, "B站直播间房间号", x, top + 1, 0xFFFFFF);
        String status = !validation.isEmpty() ? validation
            : client != null && client.world == null ? "请先进入世界，再连接直播间" : "状态：" + mod.connection.status();
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(mod.account.state(), 260), x, top + 132, 0xCCCCCC);
        context.drawTextWithShadow(textRenderer, mod.connection.diagnostics(), x, top + 143, 0xCCCCCC);
        var lines = textRenderer.wrapLines(Text.literal(status), 260);
        for (int i = 0; i < Math.min(2, lines.size()); i++) context.drawTextWithShadow(textRenderer, lines.get(i), x, top + 154 + i * 10, validation.isEmpty() ? 0xCCCCCC : 0xFF5555);
    }
    /** 只保存合法或清空的房间号，避免把无效输入写进配置。 */
    private void rememberRoom() {
        String value = room.getText().trim();
        if (value.isEmpty() || value.matches("[1-9][0-9]{0,17}")) { mod.config.roomId = value; mod.save(); }
    }
    @Override public void close() {
        rememberRoom();
        if (client != null) client.setScreen(parent);
    }
    @Override public boolean shouldPause() { return false; }
}
