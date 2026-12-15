package dev.jinkra.danmaku;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.Map;

/** Local QR rendering, no browser injection and no third-party QR service. */
public final class LoginScreen extends Screen {
    private final Screen parent;
    private final JinkraClient mod;
    private String rendered = "", error = "";
    private BitMatrix matrix;
    public LoginScreen(Screen parent, JinkraClient mod) {
        super(Text.literal("B站扫码登录")); this.parent = parent; this.mod = mod;
        // 已登录时不自动发起新的扫码流程；需要切换账号可点“刷新二维码”。
        if (!mod.account.loggedIn()) mod.account.start();
    }
    @Override protected void init() {
        int y = height - 26;
        addDrawableChild(ButtonWidget.builder(Text.literal("刷新二维码"), b -> mod.account.start()).dimensions(width / 2 - 155, y, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("退出登录"), b -> { mod.disconnect(); mod.account.logout(); }).dimensions(width / 2 - 50, y, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("返回"), b -> close()).dimensions(width / 2 + 55, y, 100, 20).build());
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        String url = mod.account.qrUrl();
        if (!url.equals(rendered)) {
            rendered = url; matrix = null; error = "";
            if (!url.isEmpty()) try { matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 1, 1, Map.of(EncodeHintType.MARGIN, 4)); }
            catch (Exception e) { error = "二维码生成失败，请刷新"; }
        }
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFF);
        if (matrix != null) {
            int scale = Math.max(1, Math.min(4, (height - 110) / matrix.getHeight()));
            int size = matrix.getWidth() * scale, left = (width - size) / 2;
            for (int y = 0; y < matrix.getHeight(); y++) for (int x = 0; x < matrix.getWidth(); x++)
                context.fill(left + x * scale, 26 + y * scale, left + (x + 1) * scale, 26 + (y + 1) * scale, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
        }
        context.drawCenteredTextWithShadow(textRenderer, error.isEmpty() ? mod.account.state() : error, width / 2, height - 68, 0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, "凭据仅存内存；关闭游戏即清除。返回后重新连接直播间。", width / 2, height - 52, 0xAAAAAA);
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public void removed() { mod.account.cancel(); }
    @Override public void close() { if (client != null) client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
