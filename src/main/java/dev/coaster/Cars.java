package dev.coaster;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** One private car per player. It drives where you look while you hold the car item. */
final class Cars {
    static final int PRICE = 300;

    static void place(ServerPlayer player, Vec3 point) {
        var server = player.level().getServer();
        String key = "car." + player.getUUID();
        String old = Money.DATA.getProperty(key);
        if (old == null && !Money.spend(player.getUUID(), PRICE)) {
            say(player, "מכונית עולה " + PRICE + " ₪");
            return;
        }
        if (old != null) {
            for (String s : old.split(",")) World.run(server, "kill " + s);
        }
        World.ride = 0;
        List<UUID> ids = new ArrayList<>();
        UUID seat = UUID.randomUUID();
        World.run(server, "summon minecraft:minecart " + World.pos(point) + " {" + World.uuid(seat)
                + ",NoGravity:1b,Invulnerable:1b}");
        ids.add(seat);
        Object[][] shape = {
            {"red_concrete", -0.9, 0.0, -1.3, 1.8, 0.45, 2.6}, {"red_concrete", -0.85, 1.35, -0.8, 1.7, 0.15, 1.3},
            {"glass", -0.8, 0.45, 0.45, 1.6, 0.9, 0.08}, {"glass", -0.8, 0.45, -0.8, 1.6, 0.9, 0.08},
            {"black_concrete", -1.05, -0.2, 0.6, 0.25, 0.5, 0.5}, {"black_concrete", 0.8, -0.2, 0.6, 0.25, 0.5, 0.5},
            {"black_concrete", -1.05, -0.2, -1.1, 0.25, 0.5, 0.5}, {"black_concrete", 0.8, -0.2, -1.1, 0.25, 0.5, 0.5},
            {"sea_lantern", -0.7, 0.15, 1.3, 0.35, 0.2, 0.05}, {"sea_lantern", 0.35, 0.15, 1.3, 0.35, 0.2, 0.05}
        };
        for (Object[] p : shape) {
            UUID id = UUID.randomUUID();
            World.box(server, id, "coaster_train", point, player.getYRot(), 0, (String) p[0], (double) p[1], (double) p[2],
                    (double) p[3], (double) p[4], (double) p[5], (double) p[6]);
            ids.add(id);
        }
        Money.DATA.setProperty(key, String.join(",", ids.stream().map(UUID::toString).toList()));
        Money.save();
        say(player, "המכונית שלך כאן. שב בה והחזק את פריט המכונית כדי לנסוע");
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Entity seat = player.getVehicle();
            String data = Money.DATA.getProperty("car." + player.getUUID());
            if (seat == null || data == null || !data.startsWith(seat.getUUID().toString())) continue;
            seat.setDeltaMovement(Vec3.ZERO);
            if (!player.getMainHandItem().is(CoasterMod.CAR.get())) continue;
            float yaw = player.getYRot();
            double r = Math.toRadians(yaw);
            Vec3 next = seat.position().add(-Math.sin(r) * 0.35, 0, Math.cos(r) * 0.35);
            BlockPos at = BlockPos.containing(next.x, next.y + 0.1, next.z);
            if (solid(level, at)) {
                if (solid(level, at.above())) continue; // a wall
                next = new Vec3(next.x, at.getY() + 1, next.z);
            } else if (!solid(level, at.below())) {
                next = next.add(0, -0.3, 0);
            }
            for (String s : data.split(",")) {
                Entity part = level.getEntity(UUID.fromString(s));
                if (part == null) continue;
                part.setPos(next.x, next.y, next.z);
                part.setYRot(yaw);
            }
        }
    }

    private static boolean solid(ServerLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }
}
