package elemental;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public class ElementPointItem extends Item {
    public ElementPointItem(Properties properties) { super(properties); }

    @Override
    public Component getName(net.minecraft.world.item.ItemStack stack) { return Component.literal("Element Point"); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) {
            ElementalMod.Data d = p.getAttached(ElementalMod.DATA);
            if (!p.isCreative()) {
                p.displayClientMessage(Component.literal("Creative mode only"), true);
            } else if (d != null) {
                ElementalMod.update(p, new ElementalMod.Data(d.element(), d.kills(), d.type().maxLevel));
                ElementalMod.giveWeapon(p);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
