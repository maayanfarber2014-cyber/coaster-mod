package dev.coaster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

/** The switch tool and the car: both act where you click on the ground. */
final class Tools extends Item {
    private final boolean car;

    Tools(Item.Properties properties, boolean car) {
        super(properties);
        this.car = car;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var server = player.level().getServer();
            if (player.level() != server.overworld()) return InteractionResult.SUCCESS;
            var pos = context.getClickedPos().relative(context.getClickedFace());
            Vec3 point = new Vec3(pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5);
            if (car) {
                Cars.place(player, point);
            } else {
                Ride ride = Ride.nearestTrack(player.getUUID(), point);
                String text = ride == null ? "אין מסילה שלך כאן" : ride.addSwitch(server, point);
                player.sendSystemMessage(Component.literal(text));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
