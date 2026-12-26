package dev.coaster;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/** Builds things in the overworld through ordinary game commands. */
final class World {
    static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    static String pos(Vec3 p) {
        return String.format(Locale.ROOT, "%.3f %.3f %.3f", p.x, p.y, p.z);
    }

    static String uuid(UUID id) {
        long a = id.getMostSignificantBits(), b = id.getLeastSignificantBits();
        return "UUID:[I;" + (int) (a >> 32) + "," + (int) a + "," + (int) (b >> 32) + "," + (int) b + "]";
    }

    /** A coloured box shown relative to the entity's position and rotation. */
    static void box(MinecraftServer server, UUID id, String tag, Vec3 at, float yaw, float pitch, String block,
                    double x, double y, double z, double w, double h, double l) {
        run(server, String.format(Locale.ROOT,
                "summon minecraft:block_display %s {%s,Tags:[\"coaster\",\"%s\"],Rotation:[%.2ff,%.2ff],teleport_duration:2,"
                        + "block_state:{Name:\"minecraft:%s\"},transformation:{translation:[%.3ff,%.3ff,%.3ff],scale:[%.3ff,%.3ff,%.3ff],"
                        + "left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}",
                pos(at), uuid(id), tag, yaw, pitch, block, x, y, z, w, h, l));
    }

    static void text(MinecraftServer server, Vec3 at, String text) {
        run(server, "summon minecraft:text_display " + pos(at)
                + " {Tags:[\"coaster\",\"coaster_station\"],billboard:\"center\",text:\"" + text + "\"}");
    }

    static void rails(MinecraftServer server, Track track) {
        int n = (int) track.length;
        double piece = track.length / n;
        for (int i = 0; i < n; i++) {
            double d = i * piece;
            Vec3 p = track.at(d), dir = track.direction(d);
            float yaw = Track.yaw(dir), pitch = Track.pitch(dir);
            run(server, "forceload add " + (int) Math.floor(p.x) + " " + (int) Math.floor(p.z));
            for (double side : new double[] {-0.55, 0.45}) {
                box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "red_concrete", side, -0.15, -0.6, 0.1, 0.12, 1.2);
            }
            if (i % 2 == 0) {
                box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "gray_concrete", -0.6, -0.25, -0.1, 1.2, 0.1, 0.2);
            }
            if (i % 8 == 0 && dir.y > -0.5 && dir.y < 0.5) {
                box(server, UUID.randomUUID(), "coaster_rail", p, 0, 0, "light_gray_concrete", -0.1, -4.25, -0.1, 0.2, 4, 0.2);
            }
            if (i % 12 == 0) {
                box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "sea_lantern", -0.15, -0.35, -0.15, 0.3, 0.12, 0.3);
            }
        }
    }

    /** Platform, fences, lights, operator booth and signs beside the start of the track. */
    static void station(MinecraftServer server, Track track) {
        Vec3 s = track.at(0), f = track.direction(0);
        Vec3 forward = Math.abs(f.x) > Math.abs(f.z) ? new Vec3(Math.signum(f.x), 0, 0) : new Vec3(0, 0, Math.signum(f.z));
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        for (int i = -10; i <= 6; i++) {
            for (int w = -4; w <= 4; w++) {
                if (Math.abs(w) < 2) continue;
                Vec3 p = s.add(forward.scale(i)).add(side.scale(w));
                run(server, "setblock " + block(p.add(0, -1, 0)) + " smooth_quartz");
                if (Math.abs(w) == 4) {
                    run(server, "setblock " + block(p) + (i % 5 == 0 ? " sea_lantern" : " iron_bars"));
                }
            }
        }
        text(server, s.add(0, 4, 0), "🎢 רכבת ההרים");
        text(server, s.add(forward.scale(-9)).add(side.scale(3)).add(0, 1.5, 0), "כניסה לתור");
        text(server, s.add(forward.scale(-3)).add(side.scale(2.5)).add(0, 1.5, 0), "עלייה לרכבת");
        text(server, s.add(forward.scale(-3)).add(side.scale(-2.5)).add(0, 1.5, 0), "ירידה ויציאה");
        text(server, s.add(forward.scale(5)).add(side.scale(3)).add(0, 1.5, 0), "תא מפעיל");
        Vec3 booth = s.add(forward.scale(5)).add(side.scale(3));
        run(server, "setblock " + block(booth) + " lectern");
    }

    private static String block(Vec3 p) {
        return (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z);
    }
}
