package dev.coaster;

import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

final class TrainModel {
    private static void box(MinecraftServer server, List<UUID> train, Vec3 p, float yaw, float pitch, String block,
                            double x, double y, double z, double w, double h, double l) {
        UUID id = UUID.randomUUID();
        World.box(server, id, "coaster_train", p, yaw, pitch, block, x, y, z, w, h, l);
        train.add(id);
    }

    /** Closed car. The eight door leaves must be added first: the ride animates them. */
    static void closed(MinecraftServer server, List<UUID> train, Kind kind, int car, Vec3 p, float yaw, float pitch) {
        for (int leaf = 0; leaf < 8; leaf++) {
            box(server, train, p, yaw, pitch, "light_blue_stained_glass", -0.04, 0, -0.22, 0.08, 1.7, 0.44);
        }
        String c = car == 0 && kind == Kind.FREIGHT ? "black_concrete" : kind.color;
        box(server, train, p, yaw, pitch, "gray_concrete", -0.95, -0.2, -1.6, 1.9, 0.2, 3.2);
        box(server, train, p, yaw, pitch, c, -0.95, 1.75, -1.6, 1.9, 0.2, 3.2);
        box(server, train, p, yaw, pitch, c, -0.95, 0, 1.45, 1.9, 0.7, 0.15);
        box(server, train, p, yaw, pitch, c, -0.95, 0, -1.6, 1.9, 1.75, 0.15);
        for (double side : new double[] {-0.95, 0.83}) {
            box(server, train, p, yaw, pitch, c, side, 0, -0.4, 0.12, 0.8, 0.8);
            box(server, train, p, yaw, pitch, "glass", side, 0.8, -0.4, 0.12, 0.95, 0.8);
            box(server, train, p, yaw, pitch, c, side, 0, 1.3, 0.12, 1.75, 0.15);
        }
    }

    /** Open coaster car. */
    static void open(MinecraftServer server, List<UUID> train, int car, Vec3 p, float yaw, float pitch) {
        String c = car % 2 == 0 ? "purple_concrete" : "blue_concrete";
        String trim = car % 2 == 0 ? "magenta_concrete" : "light_blue_concrete";
        box(server, train, p, yaw, pitch, "black_concrete", -0.75, -0.2, -0.95, 1.5, 0.3, 1.9);
        box(server, train, p, yaw, pitch, c, -0.82, 0.1, -0.95, 0.22, 0.65, 1.9);
        box(server, train, p, yaw, pitch, c, 0.6, 0.1, -0.95, 0.22, 0.65, 1.9);
        box(server, train, p, yaw, pitch, trim, -0.84, 0.08, -0.96, 1.68, 0.1, 1.92);
        box(server, train, p, yaw, pitch, c, -0.6, 0.15, -1.0, 1.2, 0.75, 0.25);
        box(server, train, p, yaw, pitch, car == 0 ? c : trim, -0.6, 0.15, 0.9, 1.2, 0.4, car == 0 ? 0.75 : 0.2);
        box(server, train, p, yaw, pitch, "sea_lantern", -0.5, 0.25, car == 0 ? 1.64 : 1.05, 0.3, 0.2, 0.06);
        box(server, train, p, yaw, pitch, "sea_lantern", 0.2, 0.25, car == 0 ? 1.64 : 1.05, 0.3, 0.2, 0.06);
    }
}
