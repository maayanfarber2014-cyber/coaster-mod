package dev.coaster;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A closed smooth (Catmull-Rom) track through the control points, sampled every STEP blocks. */
final class Track {
    static final double STEP = 0.25;
    private final List<Vec3> samples = new ArrayList<>();
    final double length;
    final double top;

    Track(List<Vec3> points) {
        int n = points.size();
        List<Vec3> fine = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Vec3 a = points.get((i + n - 1) % n), b = points.get(i), c = points.get((i + 1) % n), d = points.get((i + 2) % n);
            for (int k = 0; k < 100; k++) {
                double t = k / 100.0;
                fine.add(new Vec3(spline(a.x, b.x, c.x, d.x, t), spline(a.y, b.y, c.y, d.y, t), spline(a.z, b.z, c.z, d.z, t)));
            }
        }
        fine.add(points.get(0));
        samples.add(fine.get(0));
        double walked = 0, next = STEP, highest = fine.get(0).y;
        for (int i = 1; i < fine.size(); i++) {
            Vec3 from = fine.get(i - 1), to = fine.get(i);
            double part = from.distanceTo(to);
            while (part > 0 && walked + part >= next) {
                samples.add(from.add(to.subtract(from).scale((next - walked) / part)));
                next += STEP;
            }
            walked += part;
            highest = Math.max(highest, to.y);
        }
        length = samples.size() * STEP;
        top = highest;
    }

    private static double spline(double a, double b, double c, double d, double t) {
        return 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
    }

    Vec3 at(double distance) {
        double wrapped = ((distance % length) + length) % length;
        double index = wrapped / STEP;
        int i = (int) index % samples.size();
        Vec3 a = samples.get(i), b = samples.get((i + 1) % samples.size());
        return a.add(b.subtract(a).scale(index - (int) index));
    }

    Vec3 direction(double distance) {
        return at(distance + 0.5).subtract(at(distance - 0.5)).normalize();
    }

    /** A climb that gets a chain lift. Climbing into a loop does not count. */
    boolean lift(double distance) {
        Vec3 dir = direction(distance);
        if (dir.y <= 0.2) return false;
        double flat = Math.hypot(dir.x, dir.z);
        if (flat < 0.3) return false;
        Vec3 here = at(distance);
        for (int o = -16; o <= 16; o++) {
            Vec3 d = direction(distance + o), p = at(distance + o);
            double other = Math.hypot(d.x, d.z);
            boolean backwards = other > 0.3 && (d.x * dir.x + d.z * dir.z) / (flat * other) < -0.5;
            if (backwards && Math.hypot(p.x - here.x, p.z - here.z) < 8 && p.y - here.y > 3) return false;
        }
        return true;
    }

    static float yaw(Vec3 d) {
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    static float pitch(Vec3 d) {
        return (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
    }

    /** Which part of the ride this is, for the control panel. */
    String zone(double distance) {
        double wrapped = ((distance % length) + length) % length;
        if (wrapped < 10 || wrapped > length - 6) return "תחנה";
        if (wrapped < 16) return "יציאה מהתחנה";
        if (wrapped > length - 20) return "אזור החזרה";
        Vec3 dir = direction(distance);
        if (at(distance).y > top - 1.5) return "הנקודה הגבוהה";
        if (dir.y > 0.25) return "עלייה";
        if (dir.y < -0.25) return "ירידה";
        Vec3 ahead = direction(distance + 3);
        if (dir.x * ahead.x + dir.z * ahead.z < 0.95) return "פניות";
        return "קטע מהיר";
    }
}
