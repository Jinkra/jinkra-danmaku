package dev.jinkra.danmaku;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import dev.jinkra.danmaku.compat.BaseScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.Map;

/** Local QR rendering, no browser injection and no third-party QR service. */
public final class LoginScreen extends BaseScreen {
    private final Screen parent;
    private final JinkraClient mod;
    private String rendered = "", error = "";
    private BitMatrix matrix;
    public LoginScreen(Screen parent, JinkraClient mod) {
        super(Text.literal("B站扫码登录")); this.parent = parent; this.mod = mod;
        // 已登录时不自动发起新的扫码流程；需要切换账号可点“切换账号”。
        if (!mod.account.loggedIn()) mod.account.start();
    }
    @Override protected void init() {
        int y = height - 26;
        addDrawableChild(ButtonWidget.builder(Text.literal(mod.account.loggedIn() ? "切换账号" : "刷新二维码"), b -> mod.account.start()).dimensions(width / 2 - 155, y, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("退出登录"), b -> { mod.disconnect(); mod.account.logout(); }).dimensions(width / 2 - 50, y, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("返回"), b -> close()).dimensions(width / 2 + 55, y, 100, 20).build());
        ButtonWidget remember = addDrawableChild(ButtonWidget.builder(rememberLabel(), b -> {
            mod.setRememberLogin(!mod.config.rememberLogin); b.setMessage(rememberLabel());
        }).dimensions(width / 2 - 155, y - 24, 310, 20).build());
        remember.active = mod.credentialStore.available();
    }
    private Text rememberLabel() {
        if (!mod.credentialStore.available()) return Text.literal("记住登录：仅 Windows 可用（系统加密）");
        return Text.literal("记住登录（Windows DPAPI 加密保存）：" + (mod.config.rememberLogin ? "开" : "关"));
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBase(context, mouseX, mouseY, delta);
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
                context.fill(left + x * scale, 22 + y * scale, left + (x + 1) * scale, 22 + (y + 1) * scale, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
        }
        context.drawCenteredTextWithShadow(textRenderer, error.isEmpty() ? mod.account.state() : error, width / 2, height - 76, 0xFFFFFF);
        String hint = mod.config.rememberLogin ? "登录凭据已加密保存在本机；退出登录会删除。" : "凭据仅存内存；关闭游戏即清除。返回后重新连接直播间。";
        context.drawCenteredTextWithShadow(textRenderer, hint, width / 2, height - 62, 0xAAAAAA);
    }
    @Override public void removed() { mod.account.cancel(); }
    @Override public void close() { if (client != null) client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
