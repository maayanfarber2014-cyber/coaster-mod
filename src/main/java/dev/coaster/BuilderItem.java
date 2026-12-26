package dev.coaster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Station and track tools: click point after point and the rail stretches between them. */
final class BuilderItem extends Item {
    private final boolean station;

    BuilderItem(Item.Properties properties, boolean station) {
        super(properties);
        this.station = station;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var pos = context.getClickedPos().relative(context.getClickedFace());
            place(player, new Vec3(pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5));
        }
        return InteractionResult.SUCCESS;
    }

    /** Click in the air (while flying) to put a point where you are, for hills and loops. */
    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player) place(player, player.position());
        return InteractionResult.SUCCESS;
    }

    private void place(ServerPlayer player, Vec3 point) {
        Ride ride = Ride.current;
        if (!player.getAbilities().instabuild || ride.owner != null && !ride.owner.equals(player.getUUID())) {
            say(player, "רק בעל המתקן, במצב Creative, יכול לבנות");
            return;
        }
        ride.owner = player.getUUID();
        var server = player.level().getServer();
        if (player.level() != server.overworld()) {
            say(player, "אפשר לבנות רק בעולם הרגיל");
        } else if (ride.state == Ride.State.RUNNING || ride.state == Ride.State.FINISHING) {
            say(player, "הרכבת בנסיעה");
        } else if (station) {
            say(player, ride.placeStation(server, point));
        } else {
            say(player, ride.addPoint(server, point, player.isShiftKeyDown()));
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }
}
