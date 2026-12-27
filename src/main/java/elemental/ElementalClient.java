package elemental;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class ElementalClient implements ClientModInitializer {
    private boolean wasLeft, wasRight;
    private Element pending;
    private Net.Hud hud;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Net.Wheel.TYPE,
            (payload, ctx) -> pending = Element.valueOf(payload.element()));
        ClientPlayNetworking.registerGlobalReceiver(Net.Hud.TYPE, (payload, ctx) -> hud = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { hud = null; Effects.clear(); });
        ClientPlayNetworking.registerGlobalReceiver(Net.Field.TYPE, (payload, ctx) -> Effects.add(payload));
        ClientTickEvents.END_CLIENT_TICK.register(Effects::tick);
        HudElementRegistry.addLast(ElementalMod.id("moves"), (g, delta) -> {
            if (hud != null) drawMoves(g);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null) return;
            // Wait for the loading screen to close before showing the wheel
            if (pending != null && mc.screen == null) {
                mc.setScreen(new WheelScreen(pending));
                pending = null;
            }
            boolean left = mc.screen == null && mc.options.keyAttack.isDown();
            boolean right = mc.screen == null && mc.options.keyUse.isDown();
            if (left && !wasLeft) ClientPlayNetworking.send(new Net.Click(true));
            if (right && !wasRight) ClientPlayNetworking.send(new Net.Click(false));
            wasLeft = left;
            wasRight = right;
        });
    }

    private void drawMoves(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        Element e = Element.valueOf(hud.element());
        String[] names = switch (e) {
            case VOID -> new String[] {"Chains (2x use)", "Blind (sneak+use)", "Endless Void (sneak+hit)"};
            case FLAME -> new String[] {"Fire Beam (2x use)", "Fire Wall (sneak+use)", "Inferno (sneak+hit)"};
            case ICE -> new String[] {"Freeze Beam (2x use)", "Ice Chains (sneak+use)", "Blizzard (sneak+hit)"};
            case LIGHT -> new String[] {"Heal (2x use)", "Flash (sneak+use)", "Judgment (sneak+hit)"};
        };
        int first = e == Element.FLAME ? 2 : 1;
        int[] left = {hud.basic(), hud.special(), hud.ultimate()};
        int y = g.guiHeight() - 48;
        g.drawString(mc.font, e.name() + " Lv " + hud.level(), 4, y, 0xFF000000 | e.color);
        for (int i = 0; i < 3; i++) {
            y += 11;
            boolean locked = hud.level() < first + i;
            String state = locked ? "LOCKED" : left[i] > 0 ? left[i] + "s" : "READY";
            int color = locked ? 0xFF888888 : left[i] > 0 ? 0xFFFF5555 : 0xFF55FF55;
            g.drawString(mc.font, names[i] + ": ", 4, y, 0xFFFFFFFF);
            g.drawString(mc.font, state, 4 + mc.font.width(names[i] + ": "), y, color);
        }
    }
}
