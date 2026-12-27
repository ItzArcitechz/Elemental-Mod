package elemental;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class ElementalClient implements ClientModInitializer {
    private boolean wasLeft, wasRight;
    private Element pending;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Net.Wheel.TYPE,
            (payload, ctx) -> pending = Element.valueOf(payload.element()));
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
}
