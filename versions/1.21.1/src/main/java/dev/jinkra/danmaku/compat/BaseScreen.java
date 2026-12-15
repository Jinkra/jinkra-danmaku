package dev.jinkra.danmaku.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** 1.20.5+：Screen.render 已自带背景（含模糊），重复绘制会触发“每帧只能模糊一次”的崩溃。 */
public abstract class BaseScreen extends Screen {
    protected BaseScreen(Text title) { super(title); }
    protected final void renderBase(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
    }
}
