package com.sbvision.gui.widget;

import com.sbvision.gui.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Clean toggle switch widget — Lunar Client style.
 */
public class ToggleWidget extends AbstractWidget {
    private boolean toggled;
    private final Consumer<Boolean> onChange;

    public ToggleWidget(int x, int y, String label, boolean initial, Consumer<Boolean> onChange) {
        super(x, y, 120, 20, Component.literal(label));
        this.toggled = initial;
        this.onChange = onChange;
    }

    @Override
    protected void renderWidget(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        // Label
        ctx.drawString(
                net.minecraft.client.Minecraft.getInstance().font,
                getMessage().getString(),
                getX(), getY() + 5, Theme.TEXT_PRIMARY);

        // Toggle switch on the right
        int toggleX = getX() + getWidth() - 32;
        int toggleY = getY() + 3;
        Theme.toggle(ctx, toggleX, toggleY, toggled);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        toggled = !toggled;
        onChange.accept(toggled);
    }

    public boolean isToggled() { return toggled; }
    public void setToggled(boolean value) { this.toggled = value; }

    @Override
    protected void appendClickableNarrations(NarrationElementOutput builder) {}
}
