package dev.jinkra.danmaku;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class StyleScreen extends Screen {
    private final Screen parent;
    private final JinkraClient mod;
    private int category, x, y;
    private String error = "";
    private TextFieldWidget color;
    private TextFieldWidget usernameColor, bodyColor;
    public StyleScreen(Screen parent, JinkraClient mod) { super(Text.literal("消息与文字样式")); this.parent = parent; this.mod = mod; }
    private String on(boolean value) { return value ? "开" : "关"; }
    private void button(String text, int dx, int dy, int width, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x + dx, y + dy, width, 20).build());
    }
    private void refresh() { mod.save(); clearChildren(); init(); }
    @Override protected void init() {
        x = width / 2 - 150; y = Math.max(25, height / 2 - 105);
        ModConfig.MessageStyle s = mod.config.styles[category];
        button("<", 0, 0, 30, () -> { category = (category + 5) % 6; refresh(); });
        button(MessageParser.CATEGORY_NAMES[category] + "：" + on(s.enabled), 35, 0, 230, () -> { s.enabled = !s.enabled; refresh(); });
        button(">", 270, 0, 30, () -> { category = (category + 1) % 6; refresh(); });
        color = new TextFieldWidget(textRenderer, x, y + 26, 145, 20, Text.literal("颜色 #RRGGBB"));
        color.setMaxLength(7); color.setText(String.format("#%06X", s.color)); addDrawableChild(color);
        button("应用颜色 #RRGGBB", 155, 26, 145, () -> {
            if (!color.getText().matches("#?[a-fA-F0-9]{6}")) { error = "请输入六位颜色，例如 #55FF55"; return; }
            s.color = Integer.parseInt(color.getText().replace("#", ""), 16); error = ""; mod.save();
        });
        usernameColor = new TextFieldWidget(textRenderer, x, y + 52, 145, 20, Text.literal("用户名色"));
        usernameColor.setMaxLength(7); usernameColor.setText(String.format("#%06X", mod.config.usernameColor)); addDrawableChild(usernameColor);
        bodyColor = new TextFieldWidget(textRenderer, x + 155, y + 52, 145, 20, Text.literal("正文色"));
        bodyColor.setMaxLength(7); bodyColor.setText(String.format("#%06X", s.bodyColor)); addDrawableChild(bodyColor);
        button("应用用户名/正文颜色", 0, 78, 300, () -> {
            if (!usernameColor.getText().matches("#?[a-fA-F0-9]{6}") || !bodyColor.getText().matches("#?[a-fA-F0-9]{6}")) { error = "颜色请输入六位十六进制，例如 #FFFFFF"; return; }
            mod.config.usernameColor = Integer.parseInt(usernameColor.getText().replace("#", ""), 16);
            s.bodyColor = Integer.parseInt(bodyColor.getText().replace("#", ""), 16); error = ""; mod.save();
        });
        button("粗体：" + on(s.bold), 0, 104, 96, () -> { s.bold = !s.bold; refresh(); });
        button("斜体：" + on(s.italic), 102, 104, 96, () -> { s.italic = !s.italic; refresh(); });
        button("下划线：" + on(s.underline), 204, 104, 96, () -> { s.underline = !s.underline; refresh(); });
        button("SC额外提示：" + on(mod.config.superChatNotice), 0, 130, 145, () -> { mod.config.superChatNotice = !mod.config.superChatNotice; refresh(); });
        button("每tick输出：" + mod.config.messagesPerTick, 155, 130, 145, () -> { mod.config.messagesPerTick = mod.config.messagesPerTick >= 30 ? 1 : mod.config.messagesPerTick + 1; refresh(); });
        button("自动重连：" + on(mod.config.autoReconnect), 0, 156, 145, () -> { mod.config.autoReconnect = !mod.config.autoReconnect; refresh(); });
        button("重置本类样式", 155, 156, 145, () -> { mod.config.styles[category] = ModConfig.defaults()[category]; refresh(); });
        button("发送聊天预览", 0, 182, 300, () -> mod.preview(category));
        button("返回", 0, 215, 300, this::close);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, y - 17, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, "聊天框预览", x, y + 242, 0xAAAAAA);
        context.drawTextWithShadow(textRenderer, mod.styled(new MessageParser.Line("【" + MessageParser.CATEGORY_NAMES[category] + "】用户名：你好！", 0, category)), x, y + 258, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, error, x, y + 274, 0xFF5555);
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public void close() { mod.save(); if (client != null) client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
