package dev.coaster;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/** Builds things in the overworld through ordinary game commands. */
final class World {
    static int ride; // whose entities are being drawn right now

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
                "summon minecraft:block_display %s {%s,"
                        + (!tag.equals("coaster_support") ? "brightness:{sky:15,block:15}," : "") + "Tags:[\"coaster\",\"%s\",\"coaster_r" + ride + "\"],Rotation:[%.2ff,%.2ff],teleport_duration:2,"
                        + "block_state:{Name:\"minecraft:%s\"},transformation:{translation:[%.3ff,%.3ff,%.3ff],scale:[%.3ff,%.3ff,%.3ff],"
                        + "left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}",
                pos(at), uuid(id), tag, yaw, pitch, block, x, y, z, w, h, l));
    }

    static void text(MinecraftServer server, Vec3 at, String text) {
        run(server, "summon minecraft:text_display " + pos(at)
                + " {Tags:[\"coaster\",\"coaster_station\",\"coaster_r" + ride + "\"],billboard:\"center\",text:\"" + text + "\"}");
    }

    static void rails(MinecraftServer server, Track track) {
        int n = (int) track.length;
        double piece = track.length / n;
        for (int i = 0; i < n; i++) {
            double d = i * piece;
            Vec3 p = track.at(d), dir = track.direction(d);
            float yaw = Track.yaw(dir), pitch = Track.pitch(dir);
            run(server, "forceload add " + (int) Math.floor(p.x) + " " + (int) Math.floor(p.z));
            if (track.lift(d)) { // the chain between the rails
                box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "iron_chain\",Properties:{axis:\"z",
                        -0.5, -0.72, -0.5, 1, 1, 1);
            }
            // neon rails: purple with white marks on one side, light blue on the other
            box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch,
                    i % 6 == 5 ? "white_concrete" : "purple_concrete", -0.62, -0.18, -0.6, 0.18, 0.18, 1.2);
            box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch,
                    "light_blue_concrete", 0.44, -0.18, -0.6, 0.18, 0.18, 1.2);
            box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "blue_concrete", -0.12, -0.55, -0.6, 0.24, 0.2, 1.2);
            if (i % 2 == 0) {
                box(server, UUID.randomUUID(), "coaster_rail", p, yaw, pitch, "magenta_concrete", -0.55, -0.34, -0.1, 1.1, 0.12, 0.2);
            }
            // twin support towers down to the station's ground level
            double height = p.y - (track.at(0).y - 1.35) - 0.5;
            if (i % 6 == 0 && height > 1 && Math.abs(dir.y) < 0.5) {
                for (double side : new double[] {-0.8, 0.6}) {
                    box(server, UUID.randomUUID(), "coaster_support", p, yaw, 0, "gray_concrete",
                            side, -0.5 - height, -0.1, 0.2, height, 0.2);
                }
                box(server, UUID.randomUUID(), "coaster_support", p, yaw, 0, "gray_concrete", -0.8, -0.75, -0.1, 1.6, 0.2, 0.2);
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
