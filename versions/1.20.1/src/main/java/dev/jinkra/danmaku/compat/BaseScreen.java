package dev.jinkra.danmaku.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** 1.20.1：Screen.render 不画背景，需先手动绘制。 */
public abstract class BaseScreen extends Screen {
    protected BaseScreen(Text title) { super(title); }
    protected final void renderBase(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
    }
}
