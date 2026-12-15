package dev.jinkra.danmaku;

import dev.jinkra.danmaku.compat.BaseScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class StyleScreen extends BaseScreen {
    private static final int CONTENT_HEIGHT = 212;
    private static final int[] MERGE_STEPS = {0, 2, 3, 5, 10};
    private final Screen parent;
    private final JinkraClient mod;
    private int category, x, y;
    private String error = "";
    /** 未点“应用”的颜色输入；切换开关重建界面时保留，切换分类时丢弃。 */
    private String titleDraft, usernameDraft, bodyDraft;
    private TextFieldWidget titleColor, usernameColor, bodyColor;
    public StyleScreen(Screen parent, JinkraClient mod) { super(Text.literal("消息与文字样式")); this.parent = parent; this.mod = mod; }
    private String on(boolean value) { return value ? "开" : "关"; }
    private void button(String text, int dx, int dy, int width, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x + dx, y + dy, width, 20).build());
    }
    private void refresh() { mod.save(); clearChildren(); init(); }
    private void switchCategory(int delta) {
        int count = MessageParser.CATEGORY_COUNT;
        category = (category + delta + count) % count;
        titleDraft = usernameDraft = bodyDraft = null; error = "";
        refresh();
    }
    private TextFieldWidget colorField(int dx, String label, String draft, int value, java.util.function.Consumer<String> listener) {
        TextFieldWidget field = new TextFieldWidget(textRenderer, x + dx, y + 34, 96, 18, Text.literal(label));
        field.setMaxLength(7); field.setText(draft != null ? draft : String.format("#%06X", value));
        field.setChangedListener(listener);
        return addDrawableChild(field);
    }
    @Override protected void init() {
        x = width / 2 - 150; y = Math.max(20, (height - CONTENT_HEIGHT) / 2 + 8);
        ModConfig.MessageStyle s = mod.config.styles[category];
        button("<", 0, 0, 30, () -> switchCategory(-1));
        button(MessageParser.CATEGORY_NAMES[category] + "：" + on(s.enabled) + "  (" + (category + 1) + "/" + MessageParser.CATEGORY_COUNT + ")", 35, 0, 230, () -> { s.enabled = !s.enabled; refresh(); });
        button(">", 270, 0, 30, () -> switchCategory(1));
        titleColor = colorField(0, "头衔色", titleDraft, s.color, v -> titleDraft = v);
        usernameColor = colorField(102, "用户名色", usernameDraft, mod.config.usernameColor, v -> usernameDraft = v);
        bodyColor = colorField(204, "正文色", bodyDraft, s.bodyColor, v -> bodyDraft = v);
        button("应用颜色", 0, 58, 147, () -> {
            String pattern = "#?[a-fA-F0-9]{6}";
            if (!titleColor.getText().matches(pattern) || !usernameColor.getText().matches(pattern) || !bodyColor.getText().matches(pattern)) {
                error = "颜色请输入六位十六进制，例如 #55FF55"; return;
            }
            s.color = Integer.parseInt(titleColor.getText().replace("#", ""), 16);
            mod.config.usernameColor = Integer.parseInt(usernameColor.getText().replace("#", ""), 16);
            s.bodyColor = Integer.parseInt(bodyColor.getText().replace("#", ""), 16);
            titleDraft = usernameDraft = bodyDraft = null; error = ""; refresh();
        });
        button("重置本类样式", 153, 58, 147, () -> { mod.config.styles[category] = ModConfig.defaults()[category]; titleDraft = bodyDraft = null; refresh(); });
        button("粗体：" + on(s.bold), 0, 82, 96, () -> { s.bold = !s.bold; refresh(); });
        button("斜体：" + on(s.italic), 102, 82, 96, () -> { s.italic = !s.italic; refresh(); });
        button("下划线：" + on(s.underline), 204, 82, 96, () -> { s.underline = !s.underline; refresh(); });
        button("SC提示：" + on(mod.config.superChatNotice), 0, 106, 96, () -> { mod.config.superChatNotice = !mod.config.superChatNotice; refresh(); });
        button("每tick：" + mod.config.messagesPerTick, 102, 106, 96, () -> { mod.config.messagesPerTick = mod.config.messagesPerTick >= 30 ? 1 : mod.config.messagesPerTick + 1; refresh(); });
        button("自动重连：" + on(mod.config.autoReconnect), 204, 106, 96, () -> { mod.config.autoReconnect = !mod.config.autoReconnect; refresh(); });
        button("粉丝勋章：" + on(mod.config.showMedal), 0, 130, 147, () -> { mod.config.showMedal = !mod.config.showMedal; refresh(); });
        button("礼物连击合并：" + (mod.config.giftMergeSeconds == 0 ? "关" : mod.config.giftMergeSeconds + "秒"), 153, 130, 147, () -> {
            int next = MERGE_STEPS[0];
            for (int step : MERGE_STEPS) if (step > mod.config.giftMergeSeconds) { next = step; break; }
            mod.config.giftMergeSeconds = next; refresh();
        });
        button("发送聊天预览", 0, 154, 147, () -> mod.preview(category));
        button("返回", 153, 154, 147, this::close);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBase(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, y - 14, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, "头衔色", x, y + 24, 0xAAAAAA);
        context.drawTextWithShadow(textRenderer, "用户名色", x + 102, y + 24, 0xAAAAAA);
        context.drawTextWithShadow(textRenderer, "正文色", x + 204, y + 24, 0xAAAAAA);
        context.drawTextWithShadow(textRenderer, "聊天框预览", x, y + 180, 0xAAAAAA);
        context.drawTextWithShadow(textRenderer, mod.styled(MessageParser.sample(category)), x, y + 192, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, error, x, y + 204, 0xFF5555);
    }
    @Override public void close() { mod.save(); if (client != null) client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
