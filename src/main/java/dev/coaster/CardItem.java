package dev.coaster;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Rav-Kav: click to see the balance, Shift + click to load it from the wallet. */
final class CardItem extends Item {
    CardItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player) {
            if (player.isShiftKeyDown()) Money.loadCard(player);
            else Money.show(player);
        }
        return InteractionResult.SUCCESS;
    }
}
