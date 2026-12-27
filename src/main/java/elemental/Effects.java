package elemental;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

// Draws domains on the viewer's own device, so no particle packets are sent
public class Effects {
    private static final class Active {
        Net.Field field; int ticks;
        Active(Net.Field f) { field = f; ticks = f.ticks(); }
    }

    private static final Map<Integer, Active> ACTIVE = new HashMap<>();

    static void add(Net.Field f) {
        if (f.ticks() <= 0) ACTIVE.remove(f.id());
        else ACTIVE.put(f.id(), new Active(f));
    }

    static void clear() { ACTIVE.clear(); }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) return;
        ACTIVE.values().removeIf(a -> --a.ticks <= 0);
        long time = mc.level.getGameTime();
        if (time % 4 != 0) return;
        for (Active a : ACTIVE.values()) draw(mc, a.field, time);
    }

    private static void draw(Minecraft mc, Net.Field f, long time) {
        Element e = switch (f.style()) {
            case "domain_VOID" -> Element.VOID;
            case "domain_ICE" -> Element.ICE;
            case "domain_LIGHT" -> Element.LIGHT;
            default -> Element.FLAME;
        };
        ParticleOptions main = new DustParticleOptions(e.color, 1.4f);
        ParticleOptions second = new DustParticleOptions(e == Element.VOID ? 0x3B0066 : e.color2, 1.8f);
        ParticleOptions special = switch (e) {
            case VOID -> ParticleTypes.REVERSE_PORTAL;
            case FLAME -> ParticleTypes.FLAME;
            case ICE -> ParticleTypes.SNOWFLAKE;
            case LIGHT -> ParticleTypes.END_ROD;
        };
        double r = f.radius(), spin = time * 0.025;

        // Magic circle: two rings and a turning six-pointed star
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI / 20 + spin;
            add(mc, f, main, r * Math.cos(a), 0.1, r * Math.sin(a));
            if (i % 2 == 0) add(mc, f, second, r * 0.6 * Math.cos(-a), 0.1, r * 0.6 * Math.sin(-a));
        }
        for (int k = 0; k < 6; k++) {
            double a = k * Math.PI / 3 - spin, b = (k + 2) * Math.PI / 3 - spin;
            for (int i = 0; i < 7; i++) {
                double t = i / 7.0;
                add(mc, f, main, r * 0.6 * (Math.cos(a) * (1 - t) + Math.cos(b) * t), 0.1,
                    r * 0.6 * (Math.sin(a) * (1 - t) + Math.sin(b) * t));
            }
        }
        // Dome: eight curved ribs that slowly turn
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + spin * 0.4;
            for (int i = 1; i < 9; i++) {
                double up = i * Math.PI / 18;
                add(mc, f, i % 2 == 0 ? main : second,
                    r * Math.cos(up) * Math.cos(a), r * 0.8 * Math.sin(up), r * Math.cos(up) * Math.sin(a));
            }
        }
        // Spiralling pillars and a glowing core overhead
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2 + spin, h = (time % 60) / 15.0;
            add(mc, f, special, r * 0.85 * Math.cos(a), h, r * 0.85 * Math.sin(a));
            add(mc, f, second, 1.2 * Math.cos(a * 3), r * 0.7, 1.2 * Math.sin(a * 3));
        }
        for (int i = 0; i < 6; i++) {
            double a = mc.level.random.nextDouble() * Math.PI * 2, d = Math.sqrt(mc.level.random.nextDouble()) * r;
            add(mc, f, special, d * Math.cos(a), 0.3 + mc.level.random.nextDouble() * 3, d * Math.sin(a));
        }
    }

    private static void add(Minecraft mc, Net.Field f, ParticleOptions p, double x, double y, double z) {
        mc.level.addParticle(p, f.x() + x, f.y() + y, f.z() + z, 0, 0, 0);
    }
}
