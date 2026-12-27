package elemental;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public class Net {
    public record Wheel(String element) implements CustomPacketPayload {
        public static final Type<Wheel> TYPE = new Type<>(ElementalMod.id("wheel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Wheel> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Wheel::element, Wheel::new);
        public Type<Wheel> type() { return TYPE; }
    }
    public record Hud(String element, int level, int basic, int special, int ultimate) implements CustomPacketPayload {
        public static final Type<Hud> TYPE = new Type<>(ElementalMod.id("hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hud> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Hud::element, ByteBufCodecs.VAR_INT, Hud::level, ByteBufCodecs.VAR_INT, Hud::basic,
            ByteBufCodecs.VAR_INT, Hud::special, ByteBufCodecs.VAR_INT, Hud::ultimate, Hud::new);
        public Type<Hud> type() { return TYPE; }
    }
    public record Field(int id, String style, double x, double y, double z, double radius, int ticks) implements CustomPacketPayload {
        public static final Type<Field> TYPE = new Type<>(ElementalMod.id("field"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Field> CODEC = StreamCodec.of(
            (b, f) -> { b.writeInt(f.id); b.writeUtf(f.style); b.writeDouble(f.x); b.writeDouble(f.y);
                b.writeDouble(f.z); b.writeDouble(f.radius); b.writeInt(f.ticks); },
            b -> new Field(b.readInt(), b.readUtf(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readInt()));
        public Type<Field> type() { return TYPE; }
    }
    public record Click(boolean left) implements CustomPacketPayload {
        public static final Type<Click> TYPE = new Type<>(ElementalMod.id("click"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Click> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, Click::left, Click::new);
        public Type<Click> type() { return TYPE; }
    }
}
