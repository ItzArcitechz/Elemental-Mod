package elemental;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

public class Abilities {
    // A lasting effect in the world: domain, fire ring, chains or boost
    private static class Zone {
        String kind; ServerPlayer owner; ServerLevel level; Vec3 center; double radius; int age, life;
        List<LivingEntity> trapped = new ArrayList<>();
    }

    private static final List<Zone> ZONES = new ArrayList<>();
    private static final Map<String, Long> COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> LAST_RIGHT = new HashMap<>();

    static void click(ServerPlayer p, boolean left) {
        ElementalMod.Data d = p.getAttached(ElementalMod.DATA);
        if (d == null || p.isSpectator() || !ElementalMod.isWeapon(p.getMainHandItem())) return;
        Element e = d.type();
        int lvl = d.level();
        boolean sneak = p.isShiftKeyDown();

        if (left) {
            if (!sneak) return;
            int need = e == Element.FLAME ? 4 : 3;
            if (lvl >= need && ready(p, "ultimate", 120)) ultimate(p, e);
        } else if (sneak) {
            int need = e == Element.FLAME ? 3 : 2;
            if (lvl >= need && ready(p, "special", 60)) special(p, e);
        } else {
            long now = p.level().getGameTime();
            Long last = LAST_RIGHT.put(p.getUUID(), now);
            if (last == null || now - last > 10) return;
            LAST_RIGHT.remove(p.getUUID());
            int need = e == Element.FLAME ? 2 : 1;
            if (lvl >= need) basic(p, e);
        }
    }

    private static void basic(ServerPlayer p, Element e) {
        LivingEntity t = target(p, 20);
        if (e == Element.LIGHT) {
            if (!ready(p, "basic", 45)) return;
            p.heal(8);
            effect(p, MobEffects.SPEED, 10, 2);
            burst(p, e);
            return;
        }
        if (t == null) { tell(p, "No target"); return; }
        if (!ready(p, "basic", 60)) return;
        beam(p, t, e);
        if (e == Element.VOID) {
            effect(t, MobEffects.BLINDNESS, 40, 0);
            effect(p, MobEffects.STRENGTH, 29, 2);
        } else if (e == Element.FLAME) {
            t.hurtServer(p.level(), p.damageSources().indirectMagic(p, p), 7);
            t.setRemainingFireTicks(100);
        } else {
            t.hurtServer(p.level(), p.damageSources().indirectMagic(p, p), 4);
            effect(t, MobEffects.SLOWNESS, 8, 2);
            t.setTicksFrozen(300);
        }
    }

    private static void special(ServerPlayer p, Element e) {
        if (e == Element.FLAME) { zone(p, "ring", 5, 45); return; }
        Zone z = zone(p, e == Element.LIGHT ? "flash" : "chains", 8, e == Element.LIGHT ? 1 : 4);
        for (LivingEntity t : nearby(p, 8)) {
            z.trapped.add(t);
            if (e == Element.VOID) t.hurtServer(p.level(), p.damageSources().indirectMagic(p, p), 3);
            if (e == Element.LIGHT) {
                effect(t, MobEffects.BLINDNESS, 6, 0);
                effect(t, MobEffects.GLOWING, 15, 0);
            } else {
                if (e == Element.ICE) effect(t, MobEffects.SLOWNESS, 4, 6);
            }
        }
        burst(p, e);
    }

    private static void ultimate(ServerPlayer p, Element e) {
        if (e == Element.FLAME) {
            zone(p, "boost", 0, 30);
            effect(p, MobEffects.STRENGTH, 30, 2);
            effect(p, MobEffects.SPEED, 30, 2);
            modify(p, true, 3);
            return;
        }
        Zone z = zone(p, "domain_" + e.name(), 8, 45);
        z.trapped.addAll(nearby(p, 8));
        effect(p, MobEffects.STRENGTH, 45, 2);
        effect(p, MobEffects.SPEED, 45, 2);
        modify(p, true, 0);
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ElementalMod.Data d = p.getAttached(ElementalMod.DATA);
            if (d != null && p.tickCount % 5 == 0)
                ServerPlayNetworking.send(p, new Net.Hud(d.element(), d.level(),
                    left(p, "basic"), left(p, "special"), left(p, "ultimate")));
            if (d != null && d.type() == Element.VOID && d.level() >= 2 && p.tickCount % 20 == 0) {
                // Short and refreshed, so it never cancels a stronger Strength
                effect(p, MobEffects.STRENGTH, 3, 1);
            }
        }
        for (Iterator<Zone> it = ZONES.iterator(); it.hasNext();) {
            Zone z = it.next();
            z.age++;
            if (z.age > z.life || !z.owner.isAlive() || z.owner.hasDisconnected() || z.owner.level() != z.level) {
                if (z.kind.startsWith("domain") || z.kind.equals("boost")) modify(z.owner, false, 0);
                it.remove();
                continue;
            }
            Element e = z.owner.getAttached(ElementalMod.DATA).type();
            if (z.radius > 0 && z.age % 5 == 0) ring(z, e);
            if (z.kind.equals("chains")) {
                for (LivingEntity t : z.trapped) {
                    if (!t.isAlive() || t.level() != z.level) continue;
                    Vec3 pull = Vec3.ZERO;
                    if (e == Element.VOID) {
                        // Drag toward the user, stopping just in front of them
                        Vec3 gap = z.owner.position().subtract(t.position());
                        if (gap.length() > 2) pull = gap.normalize().scale(Math.min(0.6, gap.length() - 2));
                        Vec3 from = z.owner.position().add(0, 1, 0), to = t.position().add(0, 1, 0);
                        if (z.age % 2 == 0)
                            for (int i = 0; i <= 20; i++) dust(z.level, from.lerp(to, i / 20.0), i % 2 == 0 ? e.color : e.color2);
                    }
                    t.setDeltaMovement(pull.x, e == Element.VOID ? pull.y : Math.min(0, t.getDeltaMovement().y), pull.z);
                    t.hurtMarked = true;
                    for (double y = 0; y < 2; y += 0.4) dust(z.level, t.position().add(0, y, 0), e.color);
                }
            } else if (z.kind.equals("ring")) {
                if (z.owner.position().distanceTo(z.center) <= z.radius) effect(z.owner, MobEffects.STRENGTH, 1, 1);
                if (z.age % 20 == 0)
                    for (LivingEntity t : nearby(z.owner, 16))
                        if (t.position().distanceTo(z.center) <= z.radius) {
                            t.setRemainingFireTicks(60);
                            t.hurtServer(z.level, z.level.damageSources().onFire(), 1);
                        }
            } else if (z.kind.startsWith("domain")) {
                domain(z, e);
            }
        }
    }

    private static void domain(Zone z, Element e) {
        for (LivingEntity t : z.trapped) {
            if (!t.isAlive() || t.level() != z.level) continue;
            if (t.position().distanceTo(z.center) > z.radius) t.teleportTo(z.center.x, z.center.y, z.center.z);
            if (z.age % 20 == 0) {
                effect(t, MobEffects.SLOWNESS, 2, 1);
                effect(t, MobEffects.WEAKNESS, 2, 0);
            }
            if (z.age % 200 != 0) continue;
            if (e == Element.VOID) {
                t.hurtServer(z.level, z.level.damageSources().indirectMagic(z.owner, z.owner), 6);
                effect(t, MobEffects.POISON, 5, 1);
            } else if (e == Element.ICE) {
                t.setTicksFrozen(300);
                t.hurtServer(z.level, z.level.damageSources().freeze(), 6);
            } else {
                var bolt = EntityType.LIGHTNING_BOLT.create(z.level, EntitySpawnReason.TRIGGERED);
                if (bolt != null) {
                    bolt.setVisualOnly(true);
                    bolt.snapTo(t.getX(), t.getY(), t.getZ());
                    z.level.addFreshEntity(bolt);
                }
                t.hurtServer(z.level, z.level.damageSources().indirectMagic(z.owner, z.owner), 6);
            }
        }
    }

    // Longer reach, plus optional extra damage (3 = 1.5 hearts)
    private static void modify(ServerPlayer p, boolean on, double damage) {
        AttributeInstance reach = p.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
        AttributeInstance attack = p.getAttribute(Attributes.ATTACK_DAMAGE);
        reach.removeModifier(ElementalMod.id("reach"));
        attack.removeModifier(ElementalMod.id("damage"));
        if (!on) return;
        reach.addTransientModifier(new AttributeModifier(ElementalMod.id("reach"), 1.5, AttributeModifier.Operation.ADD_VALUE));
        if (damage > 0)
            attack.addTransientModifier(new AttributeModifier(ElementalMod.id("damage"), damage, AttributeModifier.Operation.ADD_VALUE));
    }

    static void reset(ServerPlayer p) {
        ZONES.removeIf(z -> z.owner == p);
        modify(p, false, 0);
    }

    private static Zone zone(ServerPlayer p, String kind, double radius, int seconds) {
        Zone z = new Zone();
        z.kind = kind; z.owner = p; z.level = p.level(); z.center = p.position();
        z.radius = radius; z.life = seconds * 20;
        ZONES.add(z);
        return z;
    }

    private static boolean ready(ServerPlayer p, String move, int seconds) {
        String key = p.getUUID() + move;
        long now = p.level().getGameTime();
        long until = COOLDOWNS.getOrDefault(key, 0L);
        // The second check clears stale cooldowns after switching worlds
        if (now < until && until - now <= seconds * 20L) {
            tell(p, "Cooldown: " + ((until - now) / 20 + 1) + "s");
            return false;
        }
        COOLDOWNS.put(key, now + seconds * 20L);
        return true;
    }

    // Seconds of cooldown left, 0 when ready
    private static int left(ServerPlayer p, String move) {
        long ticks = COOLDOWNS.getOrDefault(p.getUUID() + move, 0L) - p.level().getGameTime();
        return ticks <= 0 || ticks > 2400 ? 0 : (int) ((ticks + 19) / 20);
    }

    private static void tell(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), true); }

    private static List<LivingEntity> nearby(ServerPlayer p, double r) {
        return p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r),
            t -> t != p && t.isAlive() && !t.isSpectator() && !p.isAlliedTo(t) && p.distanceTo(t) <= r);
    }

    private static LivingEntity target(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        return nearby(p, range).stream()
            .filter(t -> t.getBoundingBox().inflate(0.5).clip(eye, eye.add(look.scale(range))).isPresent() && p.hasLineOfSight(t))
            .min(Comparator.comparingDouble(p::distanceTo)).orElse(null);
    }

    private static void effect(LivingEntity t, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> type, int seconds, int amp) {
        t.addEffect(new MobEffectInstance(type, seconds * 20, amp));
    }

    private static void dust(ServerLevel level, Vec3 at, int color) {
        level.sendParticles(new DustParticleOptions(color, 1.5f), at.x, at.y, at.z, 1, 0, 0, 0, 0);
    }

    private static void beam(ServerPlayer p, LivingEntity t, Element e) {
        Vec3 from = p.getEyePosition().add(0, -0.3, 0), to = t.getBoundingBox().getCenter();
        for (int i = 1; i <= 40; i++) dust(p.level(), from.lerp(to, i / 40.0), i % 2 == 0 ? e.color : e.color2);
    }

    private static void burst(ServerPlayer p, Element e) {
        p.level().sendParticles(new DustParticleOptions(e.color, 2f), p.getX(), p.getY() + 1, p.getZ(), 100, 2, 1, 2, 0);
    }

    private static void ring(Zone z, Element e) {
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            for (double y = 0.2; y < 3; y += 0.9)
                dust(z.level, z.center.add(Math.cos(a) * z.radius, y, Math.sin(a) * z.radius), i % 2 == 0 ? e.color : e.color2);
        }
    }
}
