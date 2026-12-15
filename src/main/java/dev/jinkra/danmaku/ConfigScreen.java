package dev.jinkra.danmaku;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class ConfigScreen extends Screen {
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
        top = Math.max(26, height / 2 - 105);
        int x = width / 2 - 130;
        room = new TextFieldWidget(textRenderer, x, top + 18, 260, 20, Text.literal("B站直播间房间号"));
        room.setMaxLength(18); room.setText(draft == null ? mod.config.roomId : draft);
        room.setChangedListener(value -> draft = value);
        addDrawableChild(room);
        addDrawableChild(ButtonWidget.builder(Text.literal("连接 / 重连"), button -> {
            String value = room.getText().trim();
            if (!value.matches("[1-9][0-9]{0,17}")) { validation = "请输入有效的正整数房间号"; return; }
            validation = ""; mod.config.roomId = value; mod.save(); mod.connect(value);
        }).dimensions(x, top + 44, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("断开连接"), button -> mod.disconnect()).dimensions(x + 134, top + 44, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(filterLabel(), button -> {
            mod.config.filterDanmaku = !mod.config.filterDanmaku; button.setMessage(filterLabel()); mod.save();
        }).dimensions(x, top + 70, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(giftLabel(), button -> {
            mod.config.giftMessages = !mod.config.giftMessages; button.setMessage(giftLabel()); mod.save();
        }).dimensions(x, top + 96, 260, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("消息与文字样式"), button -> {
            rememberRoom(); client.setScreen(new StyleScreen(this, mod));
        }).dimensions(x, top + 122, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("B站扫码登录"), button -> {
            rememberRoom(); client.setScreen(new LoginScreen(this, mod));
        }).dimensions(x + 134, top + 122, 126, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), button -> close()).dimensions(x, top + 194, 260, 20).build());
        setInitialFocus(room);
    }
    private Text filterLabel() { return Text.literal("过滤滚动弹幕：" + (mod.config.filterDanmaku ? "开" : "关")); }
    private Text giftLabel() { return Text.literal("礼物提示（仅聊天框）：" + (mod.config.giftMessages ? "开" : "关")); }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top - 20, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, "B站直播间房间号", width / 2 - 130, top + 3, 0xFFFFFF);
        String status = validation.isEmpty() ? "状态：" + mod.connection.status() : validation;
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(mod.account.state(), 260), width / 2 - 130, top + 146, 0xCCCCCC);
        context.drawTextWithShadow(textRenderer, mod.connection.diagnostics(), width / 2 - 130, top + 157, 0xCCCCCC);
        context.drawTextWrapped(textRenderer, Text.literal(status), width / 2 - 130, top + 168, 260, 0xCCCCCC);
        super.render(context, mouseX, mouseY, delta);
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
