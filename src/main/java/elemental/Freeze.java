package elemental;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

// Locks an enemy inside an ice block
public class Freeze {
    private static class Frozen {
        LivingEntity entity; ServerLevel level; Vec3 at; int ticks; boolean hadNoAi;
    }

    private static final Map<UUID, Frozen> FROZEN = new HashMap<>();

    static boolean isFrozen(UUID id) { return FROZEN.containsKey(id); }

    static void add(LivingEntity t, int seconds) {
        thaw(t.getUUID());
        Frozen f = new Frozen();
        f.entity = t; f.level = (ServerLevel) t.level(); f.at = t.position(); f.ticks = seconds * 20;
        if (t instanceof Mob mob) { f.hadNoAi = mob.isNoAi(); mob.setNoAi(true); }
        t.stopRiding();
        FROZEN.put(t.getUUID(), f);
        float w = t.getBbWidth() + 0.4f, h = t.getBbHeight() + 0.3f;
        run(f.level, String.format(Locale.ROOT,
            "summon minecraft:block_display %f %f %f {Tags:[\"%s\"],block_state:{Name:\"minecraft:ice\"},"
            + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
            + "translation:[%ff,0f,%ff],scale:[%ff,%ff,%ff]}}",
            f.at.x, f.at.y, f.at.z, tag(t.getUUID()), -w / 2, -w / 2, w, h, w));
    }

    private static String tag(UUID id) { return "elemental_ice_" + id.toString().replace("-", ""); }

    private static void run(ServerLevel level, String command) {
        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(
            server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);
    }

    private static void lock(LivingEntity t, boolean on) {
        for (var type : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            AttributeInstance a = t.getAttribute(type);
            if (a == null) continue;
            if (on) a.addOrUpdateTransientModifier(new AttributeModifier(ElementalMod.id("frozen"), -1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            else a.removeModifier(ElementalMod.id("frozen"));
        }
    }

    static void thaw(UUID id) {
        Frozen f = FROZEN.remove(id);
        if (f == null) return;
        lock(f.entity, false);
        if (f.entity instanceof Mob mob) mob.setNoAi(f.hadNoAi);
        run(f.level, "kill @e[type=minecraft:block_display,tag=" + tag(id) + "]");
    }

    static void tick(MinecraftServer server) {
        for (UUID id : new ArrayList<>(FROZEN.keySet())) {
            Frozen f = FROZEN.get(id);
            ServerPlayer rejoined = server.getPlayerList().getPlayer(id);
            if (rejoined != null) f.entity = rejoined; // logging out does not break the ice
            if (--f.ticks <= 0 || (!f.entity.isAlive() && f.entity.isDeadOrDying())) { thaw(id); continue; }
            LivingEntity t = f.entity;
            if (t.isRemoved()) continue;
            lock(t, true);
            t.setTicksFrozen(200);
            if (t.level() != f.level || t.position().distanceToSqr(f.at) > 0.01) {
                t.teleportTo(f.level, f.at.x, f.at.y, f.at.z, Set.of(), t.getYRot(), t.getXRot(), false);
                t.setDeltaMovement(Vec3.ZERO);
                t.hurtMarked = true;
            }
        }
    }

    // Frozen players cannot attack, use items or touch blocks
    static void register() {
        AttackEntityCallback.EVENT.register((p, level, hand, entity, hit) -> result(p.getUUID()));
        UseEntityCallback.EVENT.register((p, level, hand, entity, hit) -> result(p.getUUID()));
        AttackBlockCallback.EVENT.register((p, level, hand, pos, side) -> result(p.getUUID()));
        UseBlockCallback.EVENT.register((p, level, hand, hit) -> result(p.getUUID()));
        UseItemCallback.EVENT.register((p, level, hand) -> result(p.getUUID()));
        PlayerBlockBreakEvents.BEFORE.register((level, p, pos, state, blockEntity) -> !isFrozen(p.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> new ArrayList<>(FROZEN.keySet()).forEach(Freeze::thaw));
    }

    private static InteractionResult result(UUID id) {
        return isFrozen(id) ? InteractionResult.FAIL : InteractionResult.PASS;
    }
}
