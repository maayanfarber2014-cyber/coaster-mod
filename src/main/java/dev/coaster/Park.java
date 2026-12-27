package dev.coaster;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** Amusement park rides: seats and gondolas that move by a formula. */
final class Park {
    static final String[] TYPES = {"גלגל ענק", "נפילה חופשית", "נדנדות ענק", "כיסאות מעופפים", "ספינת פיראטים",
            "אנטרפרייז", "טופ ספין", "פריזבי ענק", "קולנוע 4D", "סירות התזה", "ראפטינג", "מגלשת מים"};
    private static final int[] SEATS = {8, 8, 6, 10, 8, 10, 8, 10, 9, 4, 6, 4};
    private static final int RUN = 700, WAIT = 100;

    static final List<Park> ALL = new ArrayList<>();
    private static Path folder;

    int id, type;
    UUID owner;
    Vec3 center;
    private final List<UUID> parts = new ArrayList<>();
    private final List<int[]> spots = new ArrayList<>(); // seat index, percent of the arm
    private int time, waiting;
    private double angle;

    static Park near(Vec3 point, double radius) {
        for (Park p : ALL) {
            if (p.center.distanceTo(point) < radius) return p;
        }
        return null;
    }

    static Park bySeat(Entity entity) {
        for (Park p : ALL) {
            int i = p.parts.indexOf(entity.getUUID());
            if (i >= 0 && p.spots.get(i)[1] == 0) return p;
        }
        return null;
    }

    static void build(MinecraftServer server, UUID owner, int type, Vec3 center) {
        Park park = new Park();
        park.id = ALL.stream().mapToInt(p -> p.id).max().orElse(0) + 1;
        park.owner = owner;
        park.type = type;
        park.center = center;
        ALL.add(park);
        World.ride = 1000 + park.id;
        World.run(server, "forceload add " + (int) Math.floor(center.x) + " " + (int) Math.floor(center.z));
        World.text(server, center.add(0, 2.5, 7), TYPES[type] + " - " + Money.RIDE_PRICE + " ₪");
        park.pool(server, false);
        park.structure(server);
        for (int i = 0; i < SEATS[type]; i++) {
            UUID seat = UUID.randomUUID();
            World.run(server, "summon minecraft:minecart " + World.pos(park.spot(i, 1)) + " {" + World.uuid(seat)
                    + ",Tags:[\"coaster\",\"coaster_r" + World.ride + "\"],NoGravity:1b,Invulnerable:1b}");
            park.parts.add(seat);
            park.spots.add(new int[] {i, 0}); // 0 marks a seat
            park.piece(server, i, 100, type % 2 == 0 ? "magenta_concrete" : "light_blue_concrete", -0.7, -0.3, 1.4, 0.3);
            if (type == 8 && i == 0) { // the actors of the film: a sun and a little train
                for (int actor = 0; actor < 4; actor++) {
                    park.piece(server, 100 + actor, 100, actor == 0 ? "glowstone" : actor == 1 ? "red_concrete" : "blue_concrete", -0.35, 0, 0.7, 0.6);
                }
            }
            if (type < 8) { // arm or rope from the middle to the gondola
                for (int f = 20; f < 100; f += 20) park.piece(server, i, f, "iron_block", -0.1, 0, 0.2, 0.2);
            }
        }
        park.save();
    }

    private void piece(MinecraftServer server, int seat, int percent, String block, double x, double y, double w, double h) {
        UUID uuid = UUID.randomUUID();
        World.box(server, uuid, "coaster_park", spot(seat, percent / 100.0), 0, 0, block, x, y, x, w, h, w);
        parts.add(uuid);
        spots.add(new int[] {seat, percent});
    }

    private void still(MinecraftServer server, String block, double x, double y, double z, double w, double h, double l) {
        World.box(server, UUID.randomUUID(), "coaster_support", center, 0, 0, block, x, y, z, w, h, l);
    }

    private void structure(MinecraftServer server) {
        if (type < 9) still(server, "gray_concrete", -6, -0.6, -6, 12, 0.2, 12);
        switch (type) {
            case 0 -> { still(server, "light_gray_concrete", -0.4, 0, -1.2, 0.8, 9, 0.4); still(server, "light_gray_concrete", -0.4, 0, 0.8, 0.8, 9, 0.4); }
            case 1 -> { still(server, "light_gray_concrete", -0.6, 0, -0.6, 1.2, 22, 1.2); still(server, "sea_lantern", -0.8, 22, -0.8, 1.6, 1, 1.6); }
            case 2, 4, 6, 7 -> { still(server, "red_concrete", -5, 0, -0.3, 0.5, 9, 0.6); still(server, "red_concrete", 4.5, 0, -0.3, 0.5, 9, 0.6); still(server, "red_concrete", -5, 9, -0.3, 10, 0.5, 0.6); }
            case 3, 5 -> still(server, "yellow_concrete", -0.5, 0, -0.5, 1, 8, 1);
            case 8 -> { still(server, "black_concrete", -4, 0, 4, 8, 5, 0.3); still(server, "white_concrete", -3.6, 0.5, 3.9, 7.2, 4, 0.1); still(server, "black_concrete", -4.5, 5, -3, 9, 0.3, 7.3); }
            default -> { if (type == 11) still(server, "cyan_concrete", -0.6, 0, -0.6, 1.2, 9, 1.2); }
        }
    }

    /** Where seat i is now; reach 1 is the seat itself, less is a point on its arm. */
    private Vec3 spot(int i, double reach) {
        if (i >= 100) { // an actor on the cinema screen
            int actor = i - 100;
            double x = actor == 0 ? Math.sin(angle * 0.2) * 3 : 3 - ((angle * 1.2 + actor * 0.9) % 6);
            double y = actor == 0 ? 3.6 : 1.6 + Math.sin(angle + x) * 0.8;
            return center.add(x, y, 3.8);
        }
        int n = SEATS[type];
        double turn = i * Math.PI * 2 / n, a = Math.min(1, Math.min(time, RUN - time) / 120.0);
        double swing = Math.sin(angle) * a, x = 0, y = 1, z = 0;
        switch (type) {
            case 0 -> { double r = angle * 0.3 + turn; x = Math.cos(r) * 7 * reach; y = 9 + Math.sin(r) * 7 * reach; }
            case 1 -> { double h = time == 0 ? 0 : time % 160 < 110 ? (time % 160) / 110.0 : Math.max(0, 1 - Math.pow((time % 160 - 110) / 18.0, 2));
                        x = Math.cos(turn) * 1.8 * reach; z = Math.sin(turn) * 1.8 * reach; y = 1 + 19 * h * a; }
            case 2, 4, 7 -> { double t = swing * (type == 4 ? 1.2 : 1.6), r = 8 * reach;
                        x = (i - (n - 1) / 2.0) * 0.8 * (type == 7 ? 0 : 1); y = 9 - Math.cos(t) * r; z = Math.sin(t) * r;
                        if (type == 7) { x = Math.cos(turn + angle) * 2 * reach; z += Math.sin(turn + angle) * 2 * reach; } }
            case 3, 5 -> { double r = (3 + (type == 3 ? 3 : 2) * a) * reach, t = turn + angle * 0.8;
                        x = Math.cos(t) * r; z = Math.sin(t) * r; y = 8 - (7 - 3 * a) * reach;
                        if (type == 5) y = 1 + a * 4 * reach * (1 + Math.sin(t)); }
            case 6 -> { double t = angle * a, r = 5 * reach; x = (i - (n - 1) / 2.0) * 0.8; y = 9 - Math.cos(t) * r; z = Math.sin(t) * r; }
            case 8 -> { x = (i % 3 - 1) * 2.0; z = (i / 3 - 1) * 2.0 - 1; y = 0.3 + Math.abs(Math.sin(angle * 7 + i)) * 0.25 * a; }
            case 11 -> { double s = ((angle * 0.08) + (double) i / n) % 1.0, t = s * Math.PI * 6;
                        double r = 4.5; x = Math.cos(t) * r; z = Math.sin(t) * r; y = 9 - 8.7 * s; }
            default -> { double t = turn + angle * 0.35; x = Math.cos(t) * 5; z = Math.sin(t) * 3.5;
                        y = 0.2 + (type == 10 ? Math.abs(Math.sin(t * 6)) * 0.5 : Math.pow(Math.max(0, Math.sin(t)), 4) * 3); }
        }
        return center.add(x, y, z);
    }

    static void tick(MinecraftServer server) {
        for (Park park : ALL) park.step(server, server.overworld());
    }

    private void step(MinecraftServer server, ServerLevel level) {
        boolean riders = false;
        for (UUID uuid : parts) {
            Entity e = level.getEntity(uuid);
            if (e != null && !e.getPassengers().isEmpty()) riders = true;
        }
        if (time == 0) {
            waiting = riders ? waiting + 1 : 0;
            if (waiting >= WAIT) {
                time = 1;
                angle = 0;
                World.run(server, "playsound minecraft:block.bell.use master @a " + World.pos(center) + " 2 1");
            }
        } else if (++time >= RUN) {
            time = 0;
            waiting = 0;
            angle = 0;
        } else {
            angle += 0.07;
            if (type == 8 && time % 100 == 1) scene(server, time / 100);
            if ((type == 8 || type >= 9) && time % 8 == 0) {
                World.run(server, "particle minecraft:splash " + World.pos(spot(0, 1)) + " 1.5 0.3 1.5 0.1 40");
            }
        }
        for (int i = 0; i < parts.size(); i++) {
            Entity e = level.getEntity(parts.get(i));
            if (e == null) continue;
            int[] s = spots.get(i);
            Vec3 p = spot(s[0], s[1] == 0 ? 1 : s[1] / 100.0);
            e.setDeltaMovement(Vec3.ZERO);
            e.setPos(p.x, p.y, p.z);
        }
    }

    /** One scene of the film: a caption, a sound and an effect in the hall. */
    private void scene(MinecraftServer server, int number) {
        String[][] film = {
            {"הרכבת יוצאת לדרך", "block.bell.use", "cloud"}, {"טסים בין העננים", "item.elytra.flying", "cloud"},
            {"סופת ברקים!", "entity.lightning_bolt.thunder", "electric_spark"}, {"צוללים לים", "ambient.underwater.enter", "splash"},
            {"דרקון!", "entity.ender_dragon.growl", "flame"}, {"בורחים מההר הגעשי", "entity.generic.explode", "lava"},
            {"זיקוקים", "entity.firework_rocket.large_blast", "firework"}
        };
        String[] s = film[number % film.length];
        World.run(server, "title @a[x=" + (int) center.x + ",y=" + (int) center.y + ",z=" + (int) center.z
                + ",distance=..8] actionbar \"" + s[0] + "\"");
        World.run(server, "playsound minecraft:" + s[1] + " master @a " + World.pos(center) + " 1 1");
        World.run(server, "particle minecraft:" + s[2] + " " + World.pos(center.add(0, 1.5, 0)) + " 2.5 0.8 2.5 0.05 80");
    }

    /** A real pool: stone rim with water inside. With empty set, it is cleared again. */
    private void pool(MinecraftServer server, boolean empty) {
        if (type < 9) return;
        int x = (int) Math.floor(center.x), y = (int) Math.floor(center.y), z = (int) Math.floor(center.z);
        fill(server, x - 7, y - 1, z - 6, x + 7, y - 1, z + 6, empty ? "grass_block" : "smooth_stone");
        fill(server, x - 7, y, z - 6, x + 7, y, z + 6, empty ? "air" : "smooth_stone");
        if (!empty) fill(server, x - 6, y, z - 5, x + 6, y, z + 5, "water");
    }

    private static void fill(MinecraftServer server, int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        World.run(server, "fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " minecraft:" + block);
    }

    void remove(MinecraftServer server) {
        pool(server, true);
        World.run(server, "kill @e[tag=coaster_r" + (1000 + id) + "]");
        ALL.remove(this);
        try {
            Files.deleteIfExists(folder.resolve(id + ".properties"));
        } catch (IOException e) {
            System.err.println("MEGAMOTION: ride file not deleted");
        }
    }

    static void load(MinecraftServer server) {
        ALL.clear();
        folder = server.getWorldPath(LevelResource.ROOT).resolve("megamotion-park");
        try {
            Files.createDirectories(folder);
            for (int i = 1; i <= 100; i++) {
                Path file = folder.resolve(i + ".properties");
                if (!Files.exists(file)) continue;
                Properties p = new Properties();
                try (Reader in = Files.newBufferedReader(file)) {
                    p.load(in);
                }
                Park park = new Park();
                park.id = i;
                park.type = Integer.parseInt(p.getProperty("type"));
                park.owner = UUID.fromString(p.getProperty("owner"));
                park.center = new Vec3(Double.parseDouble(p.getProperty("x")), Double.parseDouble(p.getProperty("y")), Double.parseDouble(p.getProperty("z")));
                for (String s : p.getProperty("parts").split(",")) {
                    String[] a = s.split("@");
                    park.parts.add(UUID.fromString(a[0]));
                    park.spots.add(new int[] {Integer.parseInt(a[1]), Integer.parseInt(a[2])});
                }
                ALL.add(park);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("MEGAMOTION: park not loaded");
        }
    }

    private void save() {
        Properties p = new Properties();
        p.setProperty("type", Integer.toString(type));
        p.setProperty("owner", owner.toString());
        p.setProperty("x", Double.toString(center.x));
        p.setProperty("y", Double.toString(center.y));
        p.setProperty("z", Double.toString(center.z));
        List<String> list = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) list.add(parts.get(i) + "@" + spots.get(i)[0] + "@" + spots.get(i)[1]);
        p.setProperty("parts", String.join(",", list));
        try (Writer out = Files.newBufferedWriter(folder.resolve(id + ".properties"))) {
            p.store(out, "park");
        } catch (IOException e) {
            System.err.println("MEGAMOTION: ride not saved");
        }
    }
}
