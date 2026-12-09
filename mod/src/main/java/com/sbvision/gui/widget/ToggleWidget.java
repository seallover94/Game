package com.sbvision.gui.widget;

import com.sbvision.gui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/**
 * Clean toggle switch widget — Lunar Client style.
 */
public class ToggleWidget extends ClickableWidget {
    private boolean toggled;
    private final Consumer<Boolean> onChange;

    public ToggleWidget(int x, int y, String label, boolean initial, Consumer<Boolean> onChange) {
        super(x, y, 120, 20, Text.literal(label));
        this.toggled = initial;
        this.onChange = onChange;
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // Label
        ctx.drawTextWithShadow(
                net.minecraft.client.MinecraftClient.getInstance().textRenderer,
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
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {}
}
