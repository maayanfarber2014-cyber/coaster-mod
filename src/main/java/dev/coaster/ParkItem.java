package dev.coaster;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Shift + click in the air picks a ride; click the ground to build it; Shift + click a ride to remove it. */
final class ParkItem extends Item {
    private static final Map<UUID, Integer> CHOICE = new HashMap<>();

    ParkItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player && player.isShiftKeyDown()) {
            int next = (CHOICE.getOrDefault(player.getUUID(), -1) + 1) % Park.TYPES.length;
            CHOICE.put(player.getUUID(), next);
            player.sendSystemMessage(Component.literal("מתקן: " + Park.TYPES[next]));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player && player.getAbilities().instabuild) {
            var server = player.level().getServer();
            if (player.level() != server.overworld()) return InteractionResult.SUCCESS;
            var pos = context.getClickedPos().relative(context.getClickedFace());
            Vec3 point = new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5);
            Park near = Park.near(point, 13);
            if (player.isShiftKeyDown()) {
                if (near != null && near.owner.equals(player.getUUID())) near.remove(server);
            } else if (near != null) {
                player.sendSystemMessage(Component.literal("קרוב מדי למתקן אחר"));
            } else {
                Park.build(server, player.getUUID(), CHOICE.getOrDefault(player.getUUID(), 0), point);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
