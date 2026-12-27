package dev.coaster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Click in the air while building a coaster to add a loop. */
final class LoopItem extends Item {
    LoopItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player && player.getAbilities().instabuild) {
            Ride draft = Ride.draft(player.getUUID(), player.position());
            String text = draft == null ? "אין מסלול בבנייה" : draft.addLoop(player.level().getServer());
            player.sendSystemMessage(Component.literal(text));
        }
        return InteractionResult.SUCCESS;
    }
}
