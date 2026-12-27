package dev.coaster;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import net.minecraft.core.BlockPos;
import java.util.HashMap;
import java.util.Map;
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

    private static final double SPACING = 2.3, LIFT_SPEED = 0.15, MAX_SPEED = 1.9,
            MIN_SPEED = 0.3, CRUISE_SPEED = 0.4, GRAVITY = 0.03;
    private static final double LINK = 0.8;
    private static final int DWELL = 160; // ticks a train waits with open doors

    /** Every coaster in the world; building a new one never touches the others. */
    static final List<Ride> ALL = new ArrayList<>();
    private static Path folder;

    int id;
    Kind kind = Kind.COASTER;
    final List<Vec3> stops = new ArrayList<>();          // extra stations of a transit line
    private final List<Double> stopAt = new ArrayList<>();
    private int parts = 12, dwell, nextStop;
    private UUID driver;
    final List<Vec3> branch = new ArrayList<>(); // the second route of a switch
    private int from = -1, to = -1;              // main points where it leaves and rejoins
    private Track main;
    private final List<String> switches = new ArrayList<>(); // "from#to#x,y,z;x,y,z"
    private final List<Track> alts = new ArrayList<>();
    private int route, wanted; // 0 is the main line
    private String driverText = "";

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
    private final List<UUID> chain = new ArrayList<>();      // moving chain links
    private final List<Double> chainAt = new ArrayList<>();  // where each link starts
    static final Map<UUID, Ride> SELECTED = new HashMap<>(); // the ride each player last clicked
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

    static Ride byEntity(Entity entity) {
        for (Ride r : ALL) {
            if (r.train.contains(entity.getUUID())) return r;
        }
        return null;
    }

    boolean allows(UUID player) {
        return player.equals(owner) || operators.contains(player);
    }

    /** The player's built ride that has a track point closest to here. */
    static Ride nearestTrack(UUID owner, Vec3 point) {
        Ride best = null;
        double nearest = 40;
        for (Ride r : ALL) {
            if (!r.built || !owner.equals(r.owner)) continue;
            for (Vec3 p : r.points) {
                if (p.distanceTo(point) < nearest) {
                    nearest = p.distanceTo(point);
                    best = r;
                }
            }
        }
        return best;
    }

    /** Adds a ready vertical loop to the end of an unfinished coaster. */
    String addLoop(MinecraftServer server) {
        if (kind.transit) return "לולאה מתאימה רק לרכבת הרים";
        if (points.size() < 2) return "קודם הנח תחנה ולפחות נקודה אחת";
        Vec3 last = points.get(points.size() - 1), step = last.subtract(points.get(points.size() - 2));
        Vec3 f = new Vec3(step.x, 0, step.z).normalize(), side = new Vec3(-f.z, 0, f.x);
        double[][] shape = { // forward, side, up
            {4, 0, 0.3}, {11, 0.5, 3}, {12, 1, 9}, {8, 1.5, 12}, {4, 2, 9}, {5, 2.5, 3}, {12, 3, 0.3}, {18, 3, 0}
        };
        for (double[] p : shape) points.add(last.add(f.scale(p[0])).add(side.scale(p[1])).add(0, p[2], 0));
        preview(server);
        save();
        return "נוספה לולאה. המשך להניח מסילה";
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
        Ride clicked = SELECTED.get(player.getUUID());
        if (clicked != null && ALL.contains(clicked)) return clicked;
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

        if (kind.transit) {
            if (state == State.READY || state == State.RUNNING) line(server);
        } else if (state == State.RUNNING || state == State.FINISHING) drive(server);
        place(level);
        moveChain(level);
    }

    /** The links crawl up the hill at the speed the train is pulled. */
    private void moveChain(ServerLevel level) {
        double offset = (ticks * LIFT_SPEED) % LINK;
        for (int i = 0; i < chain.size(); i++) {
            Entity link = level.getEntity(chain.get(i));
            if (link == null) continue;
            Vec3 p = track.at(chainAt.get(i) + offset);
            link.setPos(p.x, p.y, p.z);
        }
    }

    /** A transit line drives itself: slows into each station, opens the doors, moves on. */
    /** Lays the second route: start on a track point, click freely, end on a later track point. */
    String addSwitch(MinecraftServer server, Vec3 point) {
        if (!built || kind == Kind.CABLE) return kind == Kind.CABLE ? "לרכבל אין מסילה מתפצלת" : "קודם בנה מסילה";
        int near = -1;
        for (int i = 0; i < points.size(); i++) {
            if (points.get(i).distanceTo(point) < 3) near = i;
        }
        if (from < 0) {
            if (near < 0) return "התחל את המסוט ליד נקודה של המסילה";
            from = near;
            return "המסוט התחיל. לחץ על נקודות, וסיים ליד נקודה מאוחרת יותר במסילה";
        }
        int end = near == 0 ? points.size() : near;
        if (near >= 0 && end > from && !branch.isEmpty()) {
            to = end;
            switches.add(from + "#" + to + "#" + String.join(";", branch.stream().map(v -> v.x + "," + v.y + "," + v.z).toList()));
            Track alt = makeAlt(switches.get(switches.size() - 1));
            alts.add(alt);
            World.ride = id;
            World.rails(server, alt, main);
            branch.clear();
            from = to = -1;
            save();
            return "מסוט " + alts.size() + " מוכן. להחלפה: מקש W בלוח הבקרה";
        }
        if (near >= 0) return "סיים ליד נקודה מאוחרת יותר";
        branch.add(point);
        return "נקודת מסוט " + branch.size();
    }

    private Track makeAlt(String data) {
        String[] parts = data.split("#");
        List<Vec3> line = new ArrayList<>(points.subList(0, Integer.parseInt(parts[0]) + 1));
        for (String s : parts[2].split(";")) {
            String[] a = s.split(",");
            line.add(new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
        }
        line.addAll(points.subList(Integer.parseInt(parts[1]), points.size()));
        return new Track(line);
    }

    /** Cycles main line, switch 1, switch 2 and so on. */
    String toggleSwitch() {
        if (alts.isEmpty()) return "אין מסוט במסילה הזאת";
        wanted = (wanted + 1) % (alts.size() + 1);
        return null;
    }

    /** The points only move while the train is at the first station, where all routes meet. */
    private void applySwitch() {
        if (route == wanted || wanted > alts.size()) return;
        route = wanted;
        track = route == 0 ? main : alts.get(route - 1);
        findStops();
    }

    private void findStops() {
        stopAt.clear();
        for (Vec3 stop : stops) {
            double best = 0;
            for (double d = 0; d < track.length; d += 0.5) {
                if (track.at(d).distanceTo(stop) < track.at(best).distanceTo(stop)) best = d;
            }
            stopAt.add(best);
        }
        stopAt.add(0.0);
        Collections.sort(stopAt);
        nextStop = stopAt.size() > 1 ? 1 : 0;
    }

    private void announce(MinecraftServer server, String text) {
        if (driver == null || text.equals(driverText)) return;
        driverText = text;
        World.run(server, "data merge entity " + driver + " {CustomName:\"נהג: " + text + "\",CustomNameVisible:1b}");
    }

    private void line(MinecraftServer server) {
        state = State.RUNNING;
        if (dwell > 0) {
            dwell--;
            return;
        }
        Vec3 here = track.at(distance);
        ServerLevel level = server.overworld();
        double wanted = !level.canSeeSky(BlockPos.containing(here.x, here.y + 1, here.z)) && kind != Kind.CABLE ? 0.9
                : here.y > 100 ? 0.15 : kind == Kind.CABLE ? 0.3 : 0.45;
        wanted *= kind.pace;
        double target = stopAt.get(nextStop % stopAt.size());
        double left = ((target - distance) % track.length + track.length) % track.length;
        if (left < 0.001) left = track.length;
        String mode = wanted > 0.6 ? "מהירות מלאה" : wanted < 0.25 ? "לאט, זהירות" : "מהירות בינונית";
        Vec3 ahead = track.at(distance + 5);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.getVehicle() == null && player.position().distanceTo(ahead) < 1.5) {
                speed = 0;
                if (ticks % 30 == 0) World.run(server, "playsound minecraft:block.note_block.bass master @a " + World.pos(ahead) + " 2 0.6");
                announce(server, "עוצר! מישהו על המסילה");
                return;
            }
        }
        announce(server, mode);
        speed = Math.min(wanted, speed + 0.01);
        speed = Math.min(speed, Math.max(0.04, left * 0.035));
        if (left <= speed) {
            distance = target;
            speed = 0;
            dwell = DWELL;
            announce(server, "תחנה, הדלתות נפתחות");
            if (target == 0) applySwitch();
            nextStop = (nextStop + 1) % stopAt.size();
            World.run(server, "playsound minecraft:block.note_block.chime master @a " + World.pos(here) + " 2 1");
        } else {
            distance = (distance + speed) % track.length;
        }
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

        speed = Math.min(speed, MAX_SPEED);
        double remaining = targetLaps * track.length - (doneLaps * track.length + distance);
        state = doneLaps == targetLaps - 1 ? State.FINISHING : State.RUNNING;
        if (remaining < 15) speed = Math.min(speed, Math.max(0.05, remaining * 0.04));

        distance += Math.min(speed * kind.pace, remaining);
        if (distance >= track.length - 0.001) { // the lead car crossed the counting point
            distance = Math.max(0, distance - track.length);
            doneLaps++;
            applySwitch();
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
        double gap = kind.transit ? 3.4 : SPACING;
        // doors: 0 closed, 1 fully open
        double open = dwell == 0 ? 0 : Math.max(0, Math.min(1, Math.min(DWELL - dwell - 10, dwell - 10) / 30.0));
        for (int i = 0; i < train.size(); i++) {
            Entity part = level.getEntity(train.get(i));
            if (part == null) continue;
            double d = distance - (i / parts) * gap;
            int slot = i % parts;
            Vec3 p = track.at(d).add(0, -kind.drop(), 0), dir = track.direction(d);
            float yaw = Track.yaw(dir);
            if (kind == Kind.SPINNING) yaw += (ticks * 6 + i / parts * 60) % 360;
            if (kind.transit && slot >= 1 && slot <= 8) { // door leaves come first after the seat
                int leaf = slot - 1;
                double side = leaf < 4 ? 1 : -1, entrance = leaf % 4 < 2 ? 0.85 : -0.85, half = leaf % 2 == 0 ? 1 : -1;
                double a = side > 0 ? open : 0; // only the platform side opens
                double out = 0.92 - 0.12 * Math.min(1, a * 4);
                double slide = Math.max(0, a * 4 - 1) / 3 * 0.45;
                Vec3 right = new Vec3(-dir.z, 0, dir.x).normalize();
                p = p.add(dir.scale(entrance + half * (0.22 + slide))).add(right.scale(side * out));
            }
            part.setDeltaMovement(Vec3.ZERO);
            part.setPos(p.x, p.y, p.z);
            part.setYRot(yaw);
            part.setXRot(Track.pitch(dir));
        }
        Entity npc = driver == null ? null : level.getEntity(driver);
        if (npc != null) {
            Vec3 p = track.at(distance + 1.1);
            npc.setDeltaMovement(Vec3.ZERO);
            npc.setPos(p.x, p.y + 0.15 - kind.drop(), p.z);
            npc.setYRot(Track.yaw(track.direction(distance)));
        }
    }

    int riders(ServerLevel level) {
        int total = 0;
        for (int i = 0; i < train.size(); i += parts) {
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
        if (track.length < cars * (kind.transit ? 3.4 : SPACING) + 20) return "המסלול קצר מדי";
        World.ride = id;
        double gap = kind.transit ? 3.4 : SPACING;
        if (kind == Kind.CABLE) World.rope(server, track);
        else if (kind == Kind.BUS) World.road(server, track);
        else World.rails(server, track, null);
        main = track;
        switches.clear();
        alts.clear();
        branch.clear();
        from = to = -1;
        route = wanted = 0;
        findStops();
        for (double d : stopAt) World.station(server, track, d, kind);
        dwell = 0;
        for (int car = 0; car < cars; car++) {
            double d = -car * gap;
            Vec3 p = track.at(d).add(0, -kind.drop(), 0), dir = track.direction(d);
            float yaw = Track.yaw(dir), pitch = Track.pitch(dir);
            UUID seat = UUID.randomUUID();
            World.run(server, "summon minecraft:minecart " + World.pos(p) + " {" + World.uuid(seat)
                    + ",Tags:[\"coaster\",\"coaster_train\",\"coaster_r" + id + "\"],NoGravity:1b,Invulnerable:1b}");
            train.add(seat);
            int before = train.size() - 1;
            if (kind.transit) {
                TrainModel.closed(server, train, kind, car, p, yaw, pitch);
            } else {
                TrainModel.open(server, train, car, p, yaw, pitch);
            }
            parts = train.size() - before;
        }
        driver = null;
        if (kind.transit) {
            driver = UUID.randomUUID();
            World.run(server, "summon minecraft:villager " + World.pos(track.at(1.1).add(0, -kind.drop(), 0)) + " {" + World.uuid(driver)
                    + ",Tags:[\"coaster\",\"coaster_r" + id + "\"],NoAI:1b,NoGravity:1b,Invulnerable:1b,Silent:1b}");
        }
        chain.clear();
        chainAt.clear();
        for (double d = 0; !kind.transit && d < track.length - LINK; d += LINK) {
            if (!track.lift(d) || !track.lift(d + LINK)) continue;
            Vec3 p = track.at(d), dir = track.direction(d);
            UUID link = UUID.randomUUID();
            World.box(server, link, "coaster_rail", p, Track.yaw(dir), Track.pitch(dir), "iron_block",
                    -0.14, -0.2, 0, 0.28, 0.16, 0.45);
            chain.add(link);
            chainAt.add(d);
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
        stops.clear();
        points.add(point);
        preview(server);
        save();
        return "התחנה של " + kind.title + " הוצבה. עכשיו קח את כלי המסילה ולחץ לכיוון הנסיעה";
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
        chain.clear();
        chainAt.clear();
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
        SELECTED.clear();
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
            ride.kind = Kind.valueOf(p.getProperty("kind", "COASTER"));
            ride.parts = Integer.parseInt(p.getProperty("parts", "12"));
            if (p.containsKey("driver")) ride.driver = UUID.fromString(p.getProperty("driver"));
            for (String s : p.getProperty("stops", "").split(";")) {
                if (s.isEmpty()) continue;
                String[] a = s.split(",");
                ride.stops.add(new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
            }
            for (String s : p.getProperty("stopAt", "").split(",")) {
                if (!s.isEmpty()) ride.stopAt.add(Double.parseDouble(s));
            }
            for (String s : p.getProperty("points", "").split(";")) {
                if (s.isEmpty()) continue;
                String[] a = s.split(",");
                ride.points.add(new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
            }
            for (String s : p.getProperty("train", "").split(",")) {
                if (!s.isEmpty()) ride.train.add(UUID.fromString(s));
            }
            for (String s : p.getProperty("chain", "").split(",")) {
                if (s.isEmpty()) continue;
                String[] a = s.split("@");
                ride.chain.add(UUID.fromString(a[0]));
                ride.chainAt.add(Double.parseDouble(a[1]));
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
            if (ride.built) ride.track = ride.main = new Track(ride.points);
            for (String s : p.getProperty("switches", "").split("\\|")) {
                if (s.isEmpty() || !ride.built) continue;
                ride.switches.add(s);
                ride.alts.add(ride.makeAlt(s));
            }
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
        p.setProperty("switches", String.join("|", switches));
        p.setProperty("kind", kind.name());
        p.setProperty("parts", Integer.toString(parts));
        if (driver != null) p.setProperty("driver", driver.toString());
        p.setProperty("stops", String.join(";", stops.stream().map(v -> v.x + "," + v.y + "," + v.z).toList()));
        p.setProperty("stopAt", String.join(",", stopAt.stream().map(String::valueOf).toList()));
        p.setProperty("points", String.join(";", points.stream().map(v -> v.x + "," + v.y + "," + v.z).toList()));
        p.setProperty("train", String.join(",", train.stream().map(UUID::toString).toList()));
        List<String> links = new ArrayList<>();
        for (int i = 0; i < chain.size(); i++) links.add(chain.get(i) + "@" + chainAt.get(i));
        p.setProperty("chain", String.join(",", links));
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
