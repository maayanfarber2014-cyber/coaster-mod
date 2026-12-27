package dev.coaster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class KeyItem extends Item {
    KeyItem(Item.Properties properties) {
        super(properties);
    }

    /** Sitting in the train and clicking opens the control window. */
    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && user.getVehicle() instanceof AbstractMinecart) {
            ScreenOpener.open(new KeyScreen());
        }
        return InteractionResult.SUCCESS;
    }

    /** The builder clicks a friend with the key to allow or block them. */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player user, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof Player)) return InteractionResult.PASS;
        if (user instanceof ServerPlayer owner && target instanceof ServerPlayer friend) {
            Ride ride = Ride.current;
            String name = friend.getName().getString();
            String text;
            if (!owner.getUUID().equals(ride.owner)) {
                text = "רק מי שבנה את הרכבת יכול לתת הרשאות";
            } else if (ride.operators.remove(friend.getUUID())) {
                text = "ההרשאה בוטלה: " + name;
            } else {
                ride.operators.add(friend.getUUID());
                text = "ניתנה הרשאה: " + name;
            }
            ride.save();
            owner.sendSystemMessage(Component.literal(text));
        }
        return InteractionResult.SUCCESS;
    }
}
