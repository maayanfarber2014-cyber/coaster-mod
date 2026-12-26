package dev.coaster;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The one ride of the world: state machine, train tracking and lap counting. */
public final class Ride {
    public enum State { READY, RUNNING, FINISHING, STOPPED, EMERGENCY, MAINTENANCE }

    private static final double STATION_RADIUS = 10, LEFT_DISTANCE = 6, LAP_DISTANCE = 1.5, LAUNCH_SPEED = 0.4;
    private static final int STALL_TICKS = 100;

    static Ride current = new Ride();

    State state = State.READY;
    String dimension = "", fault = "";
    Vec3 station, direction = Vec3.ZERO;
    UUID owner;
    final Set<UUID> operators = new HashSet<>();
    int targetLaps = 1, doneLaps = 0, maxRiders = 16;

    private final List<UUID> train = new ArrayList<>();   // index 0 = lead cart
    private final List<Vec3> homes = new ArrayList<>();
    private boolean leftStation;
    private Vec3 lastLead;
    private int stalled;
    private Path file;

    // ---------- tick ----------

    static void tick(MinecraftServer server) {
        current.step(server);
    }

    private void step(MinecraftServer server) {
        if (station == null) return;
        ServerLevel level = level(server);
        if (level == null) return;

        switch (state) {
            case READY, MAINTENANCE -> nearby(level).forEach(c -> c.setDeltaMovement(Vec3.ZERO));
            case STOPPED, EMERGENCY -> carts(level).forEach(c -> c.setDeltaMovement(Vec3.ZERO));
            case RUNNING, FINISHING -> drive(level);
        }
    }

    private void drive(ServerLevel level) {
        List<AbstractMinecart> carts = carts(level);
        if (carts.size() != train.size() || train.isEmpty()) {
            emergency("קרון חסר (נהרס, או שהאזור לא טעון)");
            return;
        }
        Vec3 lead = carts.get(0).position();
        stalled = lastLead != null && lead.distanceTo(lastLead) < 0.02 ? stalled + 1 : 0;
        lastLead = lead;
        if (stalled > STALL_TICKS) {
            emergency("הרכבת נתקעה");
            return;
        }

        double distance = lead.distanceTo(homes.get(0));
        if (distance > LEFT_DISTANCE) leftStation = true;
        if (leftStation && distance <= LAP_DISTANCE) {
            leftStation = false;
            doneLaps++;
            if (doneLaps >= targetLaps) {
                park(level);
                state = State.READY;
                save();
                return;
            }
            save();
        }
        state = doneLaps == targetLaps - 1 ? State.FINISHING : State.RUNNING;
    }

    // ---------- operator actions (return null on success, else the reason) ----------

    String check(MinecraftServer server) {
        if (station == null) return "לא הוגדרה תחנה";
        if (state != State.READY) return "המתקן במצב " + state;
        ServerLevel level = level(server);
        if (level == null) return "ממד התחנה לא נמצא";
        List<AbstractMinecart> carts = nearby(level);
        if (carts.isEmpty()) return "אין קרונות בתחנה";
        int riders = riders(carts);
        if (riders > maxRiders) return "יותר מדי נוסעים: " + riders + "/" + maxRiders;
        return null;
    }

    String start(MinecraftServer server) {
        String problem = check(server);
        if (problem != null) return problem;

        List<AbstractMinecart> carts = new ArrayList<>(nearby(level(server)));
        // the cart furthest forward leads the train
        carts.sort(Comparator.comparingDouble((AbstractMinecart c) -> c.position().subtract(station).dot(direction)).reversed());
        train.clear();
        homes.clear();
        for (AbstractMinecart cart : carts) {
            train.add(cart.getUUID());
            homes.add(cart.position());
            cart.setDeltaMovement(direction.scale(LAUNCH_SPEED));
        }
        doneLaps = 0;
        leftStation = false;
        lastLead = null;
        stalled = 0;
        fault = "";
        state = State.RUNNING;
        save();
        return null;
    }

    void stop() {
        state = State.STOPPED;
        save();
    }

    void emergency(String reason) {
        state = State.EMERGENCY;
        fault = reason;
        save();
    }

    /** Brings the train back to its start positions and clears faults. */
    String reset(MinecraftServer server) {
        if (station == null) return "לא הוגדרה תחנה";
        ServerLevel level = level(server);
        if (level == null) return "ממד התחנה לא נמצא";
        if (carts(level).size() != train.size()) {
            train.clear();   // carts were removed: forget the old train
            homes.clear();
        } else {
            park(level);
        }
        doneLaps = 0;
        fault = "";
        state = State.READY;
        save();
        return null;
    }

    void setStation(ServerLevel level, Vec3 pos, Vec3 facing) {
        dimension = level.dimension().toString();
        station = pos;
        direction = facing;
        train.clear();
        homes.clear();
        state = State.READY;
        save();
    }

    // ---------- helpers ----------

    private void park(ServerLevel level) {
        List<AbstractMinecart> carts = carts(level);
        for (int i = 0; i < carts.size(); i++) {
            Vec3 home = homes.get(i);
            carts.get(i).setDeltaMovement(Vec3.ZERO);
            carts.get(i).setPos(home.x, home.y, home.z);
        }
    }

    ServerLevel level(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().toString().equals(dimension)) return level;
        }
        return null;
    }

    List<AbstractMinecart> nearby(ServerLevel level) {
        Vec3 s = station;
        double r = STATION_RADIUS;
        return level.getEntitiesOfClass(AbstractMinecart.class,
                new AABB(s.x - r, s.y - 2, s.z - r, s.x + r, s.y + 2, s.z + r));
    }

    List<AbstractMinecart> carts(ServerLevel level) {
        List<AbstractMinecart> result = new ArrayList<>();
        for (UUID id : train) {
            if (level.getEntity(id) instanceof AbstractMinecart cart && !cart.isRemoved()) result.add(cart);
        }
        return result;
    }

    static int riders(List<AbstractMinecart> carts) {
        return carts.stream().mapToInt(c -> c.getPassengers().size()).sum();
    }

    // ---------- persistence ----------

    static void load(MinecraftServer server) {
        Ride ride = new Ride();
        ride.file = server.getWorldPath(LevelResource.ROOT).resolve("coaster.properties");
        current = ride;
        if (!Files.exists(ride.file)) return;

        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(ride.file, StandardCharsets.UTF_8)) {
            p.load(in);
            ride.dimension = p.getProperty("dimension", "");
            if (p.containsKey("station")) ride.station = vec(p.getProperty("station"));
            if (p.containsKey("direction")) ride.direction = vec(p.getProperty("direction"));
            if (p.containsKey("owner")) ride.owner = UUID.fromString(p.getProperty("owner"));
            for (String id : p.getProperty("operators", "").split(",")) {
                if (!id.isEmpty()) ride.operators.add(UUID.fromString(id));
            }
            ride.targetLaps = Integer.parseInt(p.getProperty("laps", "1"));
            ride.maxRiders = Integer.parseInt(p.getProperty("max", "16"));
            for (String entry : p.getProperty("train", "").split(";")) {
                if (entry.isEmpty()) continue;
                String[] parts = entry.split("@");
                ride.train.add(UUID.fromString(parts[0]));
                ride.homes.add(vec(parts[1]));
            }
            State saved = State.valueOf(p.getProperty("state", "READY"));
            // never resume a ride by itself after a restart
            ride.state = saved == State.RUNNING || saved == State.FINISHING ? State.STOPPED : saved;
        } catch (IOException | RuntimeException e) {
            ride.state = State.EMERGENCY;
            ride.fault = "קובץ ההגדרות פגום";
        }
    }

    static void unload() {
        current.save();
        current = new Ride();
    }

    void save() {
        if (file == null) return;
        Properties p = new Properties();
        p.setProperty("dimension", dimension);
        if (station != null) p.setProperty("station", text(station));
        p.setProperty("direction", text(direction));
        if (owner != null) p.setProperty("owner", owner.toString());
        p.setProperty("operators", String.join(",", operators.stream().map(UUID::toString).toList()));
        p.setProperty("laps", Integer.toString(targetLaps));
        p.setProperty("max", Integer.toString(maxRiders));
        p.setProperty("state", state.name());
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < train.size(); i++) entries.add(train.get(i) + "@" + text(homes.get(i)));
        p.setProperty("train", String.join(";", entries));
        try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            p.store(out, "coaster");
        } catch (IOException e) {
            fault = "שמירת ההגדרות נכשלה";
        }
    }

    private static String text(Vec3 v) {
        return v.x + "," + v.y + "," + v.z;
    }

    private static Vec3 vec(String s) {
        String[] a = s.split(",");
        return new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]));
    }
}
