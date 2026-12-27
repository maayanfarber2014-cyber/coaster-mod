package dev.coaster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** Clicking a train or an operator booth with the key controls that ride only. */
final class Controls {
    static void register() {
        PlayerInteractEvent.EntityInteractSpecific.BUS.addListener(event -> {
            if (!event.getItemStack().is(CoasterMod.KEY.get())) {
                if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer rider)
                        || rider.getVehicle() != null || !event.getTarget().getPassengers().isEmpty()) return false;
                Ride ride = Ride.byEntity(event.getTarget());
                if (ride != null) return !Money.pay(rider, ride.owner, ride.kind.transit);
                Park park = Park.bySeat(event.getTarget());
                return park != null && !Money.pay(rider, park.owner, false);
            }
            if (event.getHand() != InteractionHand.MAIN_HAND) return false;
            if (event.getLevel().isClientSide()) {
                ScreenOpener.open(new KeyScreen());
            } else if (event.getEntity() instanceof ServerPlayer player) {
                choose(player, Ride.byEntity(event.getTarget()));
            }
            return true;
        });
        PlayerInteractEvent.RightClickBlock.BUS.addListener(event -> {
            if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(CoasterMod.KEY.get())
                    || !event.getLevel().getBlockState(event.getPos()).is(Blocks.LECTERN)) return false;
            if (event.getLevel().isClientSide()) {
                ScreenOpener.open(new KeyScreen());
            } else if (event.getEntity() instanceof ServerPlayer player) {
                var pos = event.getPos();
                choose(player, Ride.nearest(new Vec3(pos.getX(), pos.getY(), pos.getZ())));
            }
            return true;
        });
    }

    static void choose(ServerPlayer player, Ride ride) {
        if (ride == null) {
            Ride.SELECTED.remove(player.getUUID());
            return;
        }
        Ride.SELECTED.put(player.getUUID(), ride);
        player.sendSystemMessage(Component.literal(ride.allows(player.getUUID())
                ? "המפתח שולט ברכבת מספר " + ride.id : "אין לך הרשאה לרכבת הזאת"));
    }
}
