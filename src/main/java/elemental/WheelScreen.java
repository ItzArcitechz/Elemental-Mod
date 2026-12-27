package elemental;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class WheelScreen extends Screen {
    private static final int SPIN = 100;
    private final Element result;
    private int age;

    public WheelScreen(Element result) {
        super(Component.literal("Element Wheel"));
        this.result = result;
    }

    @Override
    public void tick() {
        if (++age > SPIN + 60) onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        double t = Math.min(1, (age + delta) / SPIN);
        // Eases out and stops with the result under the pointer at the top
        double end = 360 * 6 - (result.ordinal() * 90 + 45);
        double turn = end * (1 - Math.pow(1 - t, 3));
        int cx = width / 2, cy = height / 2, r = 70;
        for (int x = -r; x <= r; x += 2)
            for (int y = -r; y <= r; y += 2) {
                if (x * x + y * y > r * r) continue;
                double a = Math.toDegrees(Math.atan2(x, -y)) - turn;
                int i = (int) ((((a % 360) + 360) % 360) / 90) % 4;
                Element e = Element.values()[i];
                int color = i == 0 ? 0x6A0DAD : e.color2;
                g.fill(cx + x, cy + y, cx + x + 2, cy + y + 2, 0xFF000000 | color);
            }
        g.fill(cx - 2, cy - r - 10, cx + 2, cy - r + 8, 0xFFFF0000);
        if (t >= 1) g.drawCenteredString(font, "You got " + result.name() + "!", cx, cy + r + 12, 0xFF000000 | result.color);
    }
}
