package elemental;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.enchantment.Enchantments;

public class ElementalMod implements ModInitializer {
    public record Data(String element, int kills, int points) {
        static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("element").forGetter(Data::element),
            Codec.INT.fieldOf("kills").forGetter(Data::kills),
            Codec.INT.fieldOf("points").forGetter(Data::points)).apply(i, Data::new));
        Element type() { return Element.valueOf(element); }
        int level() { return Math.min(type().maxLevel, kills / 3 + points); }
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elemental", path); }

    public static AttachmentType<Data> DATA;

    @Override
    public void onInitialize() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id("element_point"));
        Item point = Registry.register(BuiltInRegistries.ITEM, key, new ElementPointItem(new Item.Properties().setId(key)));
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.OP_BLOCKS).register(entries -> entries.accept(point));
        DATA = AttachmentRegistry.create(id("data"), b -> b.persistent(Data.CODEC).copyOnDeath());
        PayloadTypeRegistry.playS2C().register(Net.Wheel.TYPE, Net.Wheel.CODEC);
        PayloadTypeRegistry.playS2C().register(Net.Hud.TYPE, Net.Hud.CODEC);
        PayloadTypeRegistry.playS2C().register(Net.Field.TYPE, Net.Field.CODEC);
        PayloadTypeRegistry.playC2S().register(Net.Click.TYPE, Net.Click.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Net.Click.TYPE,
            (payload, ctx) -> Abilities.click(ctx.player(), payload.left()));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (p.getAttached(DATA) == null) roll(p);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> giveWeapon(p));
        ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
            if (dead instanceof ServerPlayer victim && source.getEntity() instanceof ServerPlayer killer && killer != victim) {
                Data d = killer.getAttached(DATA);
                if (d != null) update(killer, new Data(d.element(), d.kills() + 1, d.points()));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(Abilities::tick);
        ServerTickEvents.END_SERVER_TICK.register(Freeze::tick);
        Freeze.register();
        // Every hit from an Ice user slows the victim for 2 seconds
        ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
            if (!blocked && source.getEntity() instanceof ServerPlayer attacker && attacker != victim) {
                Data d = attacker.getAttached(DATA);
                if (d != null && d.type() == Element.ICE)
                    victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0));
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
            Commands.literal("element").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("point").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Data d = p.getAttached(DATA);
                    if (d != null && p.isCreative()) update(p, new Data(d.element(), d.kills(), d.points() + 1));
                    else p.sendSystemMessage(Component.literal("Element points only work in creative mode."));
                    return 1;
                }))
                .then(Commands.literal("reroll").executes(c -> { roll(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "name").toUpperCase(java.util.Locale.ROOT);
                    for (Element e : Element.values())
                        if (e.name().equals(name)) assign(c.getSource().getPlayerOrException(), e);
                    return 1;
                })))));
    }

    static void roll(ServerPlayer p) {
        Element e = Element.values()[p.getRandom().nextInt(Element.values().length)];
        assign(p, e);
        ServerPlayNetworking.send(p, new Net.Wheel(e.name()));
    }

    static void assign(ServerPlayer p, Element e) {
        removeWeapons(p);
        Abilities.reset(p);
        p.setAttached(DATA, new Data(e.name(), 0, 0));
    }

    static void update(ServerPlayer p, Data d) {
        int before = p.getAttached(DATA).level();
        p.setAttached(DATA, d);
        if (d.level() > before) {
            p.sendSystemMessage(gradient(d.type().name() + " upgrade " + d.level() + " unlocked!", d.type()));
            if (before == 0) giveWeapon(p);
        }
    }

    static void removeWeapons(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (isWeapon(p.getInventory().getItem(i))) p.getInventory().setItem(i, ItemStack.EMPTY);
    }

    static boolean isWeapon(ItemStack s) {
        Identifier model = s.get(DataComponents.ITEM_MODEL);
        return s.is(Items.NETHERITE_SWORD) && model != null && model.getNamespace().equals("elemental");
    }

    static void giveWeapon(ServerPlayer p) {
        Data d = p.getAttached(DATA);
        if (d == null || d.level() < 1) return;
        Element e = d.type();
        removeWeapons(p);
        ItemStack s = new ItemStack(Items.NETHERITE_SWORD);
        s.set(DataComponents.CUSTOM_NAME, gradient(e.weapon, e));
        s.set(DataComponents.ITEM_MODEL, id(e.model));
        s.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        var reg = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        s.enchant(reg.getOrThrow(Enchantments.SHARPNESS), 5);
        if (e == Element.VOID) s.enchant(reg.getOrThrow(Enchantments.FIRE_ASPECT), 2);
        if (e == Element.FLAME) s.enchant(reg.getOrThrow(Enchantments.FIRE_ASPECT), 5);
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    static MutableComponent gradient(String text, Element e) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < text.length(); i++) {
            int color = i % 2 == 0 ? e.color : e.color2;
            out.append(Component.literal(String.valueOf(text.charAt(i))).withStyle(s -> s.withColor(color).withItalic(false)));
        }
        return out;
    }
}
