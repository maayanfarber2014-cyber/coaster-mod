package dev.coaster;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** The ride: state machine, train movement, lap counting and saving. */
public final class Ride {
    public enum State { READY, RUNNING, FINISHING, STOPPED, EMERGENCY, MAINTENANCE }

    private static final double SPACING = 2.3, LIFT_SPEED = 0.15, MAX_SPEED = 1.5,
            MIN_SPEED = 0.3, CRUISE_SPEED = 0.4, GRAVITY = 0.02;
    private static final int PARTS = 12; // seat + 11 decorations

    /** Every coaster in the world; building a new one never touches the others. */
    static final List<Ride> ALL = new ArrayList<>();
    private static Path folder;

    int id;

    State state = State.READY;
    String fault = "";
    final List<Vec3> points = new ArrayList<>();
    final Set<UUID> operators = new HashSet<>();
    UUID owner;
    int targetLaps = 1, doneLaps = 0, maxRiders = 16, cars = 6, keyCode = 1;
    boolean built;
    Track track;
    double distance, speed;

    private final List<UUID> train = new ArrayList<>(); // PARTS ids per car
    private Path file;
    private int ticks;

    static void tick(MinecraftServer server) {
        for (Ride ride : ALL) ride.step(server);
    }

    static Ride create(UUID owner) {
        Ride ride = new Ride();
        ride.id = ALL.stream().mapToInt(r -> r.id).max().orElse(0) + 1;
        ride.owner = owner;
        ride.file = folder.resolve(ride.id + ".properties");
        ALL.add(ride);
        return ride;
    }

    /** The unfinished track of this player that is closest to the point, or null. */
    static Ride draft(UUID owner, Vec3 point) {
        Ride best = null;
        double nearest = Double.MAX_VALUE;
        for (Ride r : ALL) {
            if (r.built || r.points.isEmpty() || !owner.equals(r.owner)) continue;
            double d = Math.min(point.distanceTo(r.points.get(0)), point.distanceTo(r.points.get(r.points.size() - 1)));
            if (d < nearest) {
                best = r;
                nearest = d;
            }
        }
        return best;
    }

    static Ride nearest(Vec3 point) {
        Ride best = null;
        for (Ride r : ALL) {
            if (!r.points.isEmpty() && (best == null || point.distanceTo(r.points.get(0)) < point.distanceTo(best.points.get(0)))) best = r;
        }
        return best;
    }

    /** The ride the player is sitting in, otherwise the one with the closest station. */
    static Ride of(ServerPlayer player) {
        Entity vehicle = player.getVehicle();
        if (vehicle != null) {
            for (Ride r : ALL) {
                if (r.train.contains(vehicle.getUUID())) return r;
            }
        }
        return nearest(player.position());
    }

    private void step(MinecraftServer server) {
        if (!built) return;
        ServerLevel level = server.overworld();
        ticks++;
        // give the world a few seconds to load the entities before judging
        if (ticks < 100) return;
        if (missing(level) && state != State.EMERGENCY) emergency("חלק מהרכבת חסר");

        if (state == State.RUNNING || state == State.FINISHING) drive(server);
        place(level);
    }

    private void drive(MinecraftServer server) {
        double slope = track.direction(distance).y;
        if (track.lift(distance)) {
            // the chain catches the train and pulls it up slowly
            speed = speed > LIFT_SPEED ? Math.max(LIFT_SPEED, speed - 0.04) : LIFT_SPEED;
        } else {
            // energy: the further the train drops, the faster it gets
            speed = Math.sqrt(Math.max(MIN_SPEED * MIN_SPEED, speed * speed - 2 * GRAVITY * slope * speed));
            if (slope > -0.15) {
                // after the drop, ease back to the normal speed
                speed += (CRUISE_SPEED - speed) * (speed > CRUISE_SPEED ? 0.012 : 0.05);
            }
            speed = Math.min(MAX_SPEED, speed);
        }

        double remaining = targetLaps * track.length - (doneLaps * track.length + distance);
        state = doneLaps == targetLaps - 1 ? State.FINISHING : State.RUNNING;
        if (remaining < 15) speed = Math.min(speed, Math.max(0.05, remaining * 0.04));

        distance += Math.min(speed, remaining);
        if (distance >= track.length - 0.001) { // the lead car crossed the counting point
            distance = Math.max(0, distance - track.length);
            doneLaps++;
            if (doneLaps >= targetLaps) {
                distance = 0;
                speed = 0;
                state = State.READY;
                World.run(server, "playsound minecraft:block.bell.use master @a " + World.pos(points.get(0)) + " 2 1");
                save();
                return;
            }
            save();
        }
        if (ticks % 6 == 0 && track.lift(distance)) {
            World.run(server, "playsound minecraft:block.chain.step neutral @a " + World.pos(track.at(distance)) + " 1 0.7");
        }
        if (ticks % 10 == 0) {
            World.run(server, "playsound minecraft:entity.minecart.riding neutral @a " + World.pos(track.at(distance)) + " 1 1");
            if (slope < -0.4) {
                World.run(server, "particle minecraft:end_rod " + World.pos(track.at(distance)) + " 1 1 1 0.02 12");
            }
        }
    }

    private boolean missing(ServerLevel level) {
        for (UUID id : train) {
            if (level.getEntity(id) == null) return true;
        }
        return false;
    }

    private void place(ServerLevel level) {
        for (int i = 0; i < train.size(); i++) {
            Entity part = level.getEntity(train.get(i));
            if (part == null) continue;
            double d = distance - (i / PARTS) * SPACING;
            Vec3 p = track.at(d), dir = track.direction(d);
            part.setDeltaMovement(Vec3.ZERO);
            part.setPos(p.x, p.y, p.z);
            part.setYRot(Track.yaw(dir));
            part.setXRot(Track.pitch(dir));
        }
    }

    int riders(ServerLevel level) {
        int total = 0;
        for (int i = 0; i < train.size(); i += PARTS) {
            Entity seat = level.getEntity(train.get(i));
            if (seat != null) total += seat.getPassengers().size();
        }
        return total;
    }

    // ---------- operator actions (null means success) ----------

    String check(MinecraftServer server) {
        if (!built) return "המסלול לא נבנה";
        if (state != State.READY) return "המתקן במצב " + state;
        ServerLevel level = server.overworld();
        if (missing(level)) return "חלק מהרכבת חסר, בצע build מחדש";
        if (distance > 0.5) return "הרכבת לא בתחנה";
        if (riders(level) > maxRiders) return "יותר מדי נוסעים";
        return null;
    }

    String start(MinecraftServer server) {
        String problem = check(server);
        if (problem != null) return problem;
        doneLaps = 0;
        distance = 0;
        speed = LIFT_SPEED;
        state = State.RUNNING;
        World.run(server, "playsound minecraft:block.note_block.bell master @a " + World.pos(points.get(0)) + " 2 1");
        save();
        return null;
    }

    void stop() {
        state = State.STOPPED;
        speed = 0;
        save();
    }

    void emergency(String reason) {
        state = State.EMERGENCY;
        speed = 0;
        fault = reason;
        save();
    }

    String reset(MinecraftServer server) {
        if (!built) return "המסלול לא נבנה";
        if (missing(server.overworld())) return "חלק מהרכבת חסר, בצע build מחדש";
        distance = 0;
        speed = 0;
        doneLaps = 0;
        fault = "";
        state = State.READY;
        save();
        return null;
    }

    // ---------- building ----------

    String build(MinecraftServer server) {
        if (points.size() < 4) return "צריך לפחות 4 נקודות";
        remove(server);
        track = new Track(points);
        if (track.length < cars * SPACING + 20) return "המסלול קצר מדי";
        World.ride = id;
        World.rails(server, track);
        World.station(server, track);
        for (int car = 0; car < cars; car++) {
            double d = -car * SPACING;
            Vec3 p = track.at(d), dir = track.direction(d);
            float yaw = Track.yaw(dir), pitch = Track.pitch(dir);
            UUID seat = UUID.randomUUID();
            World.run(server, "summon minecraft:minecart " + World.pos(p) + " {" + World.uuid(seat)
                    + ",Tags:[\"coaster\",\"coaster_train\",\"coaster_r" + id + "\"],NoGravity:1b,Invulnerable:1b}");
            train.add(seat);
            String c = car % 2 == 0 ? "purple_concrete" : "blue_concrete";
            String trim = car % 2 == 0 ? "magenta_concrete" : "light_blue_concrete";
            // block, x, y, z, width, height, length (relative to the seat, +z is forward)
            Object[][] shape = {
                {"black_concrete", -0.75, -0.2, -0.95, 1.5, 0.3, 1.9},    // chassis and wheels
                {c, -0.82, 0.1, -0.95, 0.22, 0.65, 1.9},                  // side
                {c, 0.6, 0.1, -0.95, 0.22, 0.65, 1.9},                    // side
                {trim, -0.84, 0.08, -0.96, 1.68, 0.1, 1.92},              // bright trim
                {c, -0.6, 0.15, -1.0, 1.2, 0.75, 0.25},                   // back
                {"black_concrete", -0.52, 0.9, -1.0, 0.42, 0.35, 0.22},   // headrest
                {"black_concrete", 0.1, 0.9, -1.0, 0.42, 0.35, 0.22},     // headrest
                car == 0 ? new Object[] {c, -0.75, 0.15, 0.9, 1.5, 0.5, 0.75} : new Object[] {trim, -0.6, 0.55, 0.65, 1.2, 0.15, 0.3},
                car == 0 ? new Object[] {trim, -0.55, 0.65, 0.9, 1.1, 0.15, 0.45} : new Object[] {"iron_block", -0.1, 0.0, 0.95, 0.2, 0.12, 0.45},
                // front car: two headlights; other cars: a light strip on each side
                car == 0 ? new Object[] {"sea_lantern", -0.6, 0.25, 1.64, 0.35, 0.25, 0.06} : new Object[] {trim, -0.86, 0.5, -0.8, 0.08, 0.1, 1.6},
                car == 0 ? new Object[] {"sea_lantern", 0.25, 0.25, 1.64, 0.35, 0.25, 0.06} : new Object[] {trim, 0.78, 0.5, -0.8, 0.08, 0.1, 1.6}
            };
            for (Object[] part : shape) {
                UUID id = UUID.randomUUID();
                World.box(server, id, "coaster_train", p, yaw, pitch, (String) part[0], (double) part[1], (double) part[2],
                        (double) part[3], (double) part[4], (double) part[5], (double) part[6]);
                train.add(id);
            }
        }
        built = true;
        ticks = 0;
        distance = 0;
        speed = 0;
        doneLaps = 0;
        fault = "";
        state = State.READY;
        save();
        return null;
    }

    String placeStation(MinecraftServer server, Vec3 point) {
        remove(server);
        points.clear();
        points.add(point);
        preview(server);
        save();
        return "התחנה הוצבה. עכשיו קח את כלי המסילה ולחץ לכיוון הנסיעה";
    }

    String addPoint(MinecraftServer server, Vec3 point, boolean undo) {
        if (points.isEmpty()) return "קודם הצב תחנה";
        if (built) {
            if (!undo) return "המסלול כבר בנוי. לעריכה: Shift + לחיצה";
            String problem = edit(server);
            return problem == null ? "מצב עריכה" : problem;
        }
        if (undo) {
            if (points.size() > 1) points.remove(points.size() - 1);
        } else if (points.size() >= 4 && point.distanceTo(points.get(0)) < 3) {
            String problem = build(server);
            return problem == null ? "המסלול נסגר והרכבת מוכנה!" : problem;
        } else if (point.distanceTo(points.get(points.size() - 1)) < 1.5) {
            return "קרוב מדי לנקודה הקודמת";
        } else {
            points.add(point);
        }
        preview(server);
        save();
        return "נקודות: " + points.size() + " (לסיום לחץ ליד התחנה)";
    }

    /** Takes the train and rails away but keeps the points, so the track can be changed. */
    String edit(MinecraftServer server) {
        if (points.isEmpty()) return "אין מסלול לעריכה";
        remove(server);
        preview(server);
        return null;
    }

    /** Straight red lines between the points while the track is being laid. */
    private void preview(MinecraftServer server) {
        World.run(server, "kill @e[tag=coaster_preview,tag=coaster_r" + id + "]");
        World.ride = id;
        World.box(server, UUID.randomUUID(), "coaster_preview", points.get(0), 0, 0, "gold_block", -0.4, -0.3, -0.4, 0.8, 0.2, 0.8);
        for (int i = 1; i < points.size(); i++) {
            Vec3 from = points.get(i - 1), line = points.get(i).subtract(from), dir = line.normalize();
            for (double side : new double[] {-0.55, 0.45}) {
                World.box(server, UUID.randomUUID(), "coaster_preview", from, Track.yaw(dir), Track.pitch(dir),
                        "purple_concrete", side, -0.15, 0, 0.1, 0.12, line.length());
            }
        }
    }

    /** Removes rails, train and signs. Station blocks stay in the world. */
    void remove(MinecraftServer server) {
        World.run(server, "kill @e[tag=coaster_r" + id + "]");
        train.clear();
        built = false;
        state = State.READY;
        save();
    }

    /** A ready-made ride: lift, top, big drop, loop, turns and return. */
    void demo(Vec3 start, Vec3 forward) {
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        double[][] shape = { // forward, side, up
            {0, 0, 0}, {10, 0, 0}, {18, 0, 2}, {34, 0, 18}, {40, 0, 20}, {46, 0, 18}, {58, 0, 2},
            {66, 0, 1}, {73, 0.5, 4}, {74, 1, 10}, {70, 1.5, 13}, {66, 2, 10}, {67, 2.5, 4}, {74, 3, 1},
            {86, 6, 2}, {92, 16, 6}, {84, 26, 8}, {68, 24, 3}, {52, 30, 9}, {36, 22, 3},
            {20, 30, 6}, {0, 28, 2}, {-18, 20, 1}, {-22, 8, 0}, {-14, 0, 0}
        };
        points.clear();
        for (double[] p : shape) {
            points.add(start.add(forward.scale(p[0])).add(side.scale(p[1])).add(0, p[2], 0));
        }
    }

    // ---------- saving ----------

    static void load(MinecraftServer server) {
        ALL.clear();
        folder = server.getWorldPath(LevelResource.ROOT).resolve("coaster-rides");
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            return;
        }
        for (int i = 1; i <= 100; i++) {
            if (Files.exists(folder.resolve(i + ".properties"))) read(i);
        }
    }

    private static void read(int number) {
        Ride ride = new Ride();
        ride.id = number;
        ride.file = folder.resolve(number + ".properties");
        ALL.add(ride);
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(ride.file, StandardCharsets.UTF_8)) {
            p.load(in);
            for (String s : p.getProperty("points", "").split(";")) {
                if (s.isEmpty()) continue;
                String[] a = s.split(",");
                ride.points.add(new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
            }
            for (String s : p.getProperty("train", "").split(",")) {
                if (!s.isEmpty()) ride.train.add(UUID.fromString(s));
            }
            for (String s : p.getProperty("operators", "").split(",")) {
                if (!s.isEmpty()) ride.operators.add(UUID.fromString(s));
            }
            if (p.containsKey("owner")) ride.owner = UUID.fromString(p.getProperty("owner"));
            ride.targetLaps = Integer.parseInt(p.getProperty("laps", "1"));
            ride.doneLaps = Integer.parseInt(p.getProperty("done", "0"));
            ride.maxRiders = Integer.parseInt(p.getProperty("max", "16"));
            ride.cars = Integer.parseInt(p.getProperty("cars", "6"));
            ride.keyCode = Integer.parseInt(p.getProperty("key", "1"));
            ride.distance = Double.parseDouble(p.getProperty("distance", "0"));
            ride.built = Boolean.parseBoolean(p.getProperty("built", "false"));
            if (ride.built) ride.track = new Track(ride.points);
            State saved = State.valueOf(p.getProperty("state", "READY"));
            ride.state = saved == State.RUNNING || saved == State.FINISHING ? State.STOPPED : saved;
        } catch (IOException | RuntimeException e) {
            ride.built = false;
            ride.state = State.EMERGENCY;
            ride.fault = "קובץ ההגדרות פגום";
        }
    }

    static void unload() {
        ALL.forEach(Ride::save);
        ALL.clear();
    }

    void save() {
        if (file == null) return;
        Properties p = new Properties();
        p.setProperty("points", String.join(";", points.stream().map(v -> v.x + "," + v.y + "," + v.z).toList()));
        p.setProperty("train", String.join(",", train.stream().map(UUID::toString).toList()));
        p.setProperty("operators", String.join(",", operators.stream().map(UUID::toString).toList()));
        if (owner != null) p.setProperty("owner", owner.toString());
        p.setProperty("laps", Integer.toString(targetLaps));
        p.setProperty("done", Integer.toString(doneLaps));
        p.setProperty("max", Integer.toString(maxRiders));
        p.setProperty("cars", Integer.toString(cars));
        p.setProperty("key", Integer.toString(keyCode));
        p.setProperty("distance", Double.toString(distance));
        p.setProperty("built", Boolean.toString(built));
        p.setProperty("state", state.name());
        try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            p.store(out, "coaster");
        } catch (IOException e) {
            fault = "שמירת ההגדרות נכשלה";
        }
    }
}
