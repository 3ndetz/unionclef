package kaptainwutax.tungsten.task;

import kaptainwutax.tungsten.combat.CombatPathfinder;
import kaptainwutax.tungsten.path.RouteHazards;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldView;

/**
 * Two bends in a running follow line. Baritone FollowProcess.java:57-65
 * separates the offset to chase from the entity. Here the offset lasts
 * only for the width of a hazard. Trying to follow the entity's exact
 * past positions over lava left stowTerrain waiting at the bank for 8 s.
 */
final class PursuitLane {
    private Vec3d entry, exit, heading;
    private Vec3d previous;
    private Vec3d velocity = Vec3d.ZERO;

    void clear() {
        entry = exit = heading = previous = null;
        velocity = Vec3d.ZERO;
    }

    void observe(Vec3d target) {
        Vec3d delta = previous == null ? Vec3d.ZERO : target.subtract(previous);
        previous = target;
        if (delta.lengthSquared() > 9) {
            clear();
            return;
        }
        // Some entities move by interpolation and report zero velocity.
        velocity = velocity.multiply(0.6).add(delta.x * 0.4, 0, delta.z * 0.4);
    }

    /** Null leaves ordinary live steering and all of its safety checks in charge. */
    Vec3d next(WorldView world, Vec3d pos, Vec3d target) {
        Vec3d toTarget = new Vec3d(target.x - pos.x, 0, target.z - pos.z);
        double speed = velocity.length();
        if (exit != null) {
            double remaining = exit.subtract(pos).dotProduct(heading);
            // Do not chase old waypoints if the runner turns or stops short.
            if (remaining < 0.45 || remaining > 18 || toTarget.dotProduct(heading) < -0.5
                    || velocity.dotProduct(heading) < -0.04
                    || (speed < 0.04 && toTarget.dotProduct(heading) < 1.0)) {
                clear();
                return null;
            }
            if (entry != null && (entry.subtract(pos).dotProduct(heading) < 0.6
                    || lateralDistance(pos, entry) < 0.30)) entry = null;
            return entry == null ? exit : entry;
        }
        if (speed < 0.10 || speed > 0.8 || toTarget.lengthSquared() > 144) return null;
        Vec3d axis = velocity.multiply(1 / speed);
        double ahead = toTarget.dotProduct(axis);
        if (ahead < 1 || ahead * ahead < 0.81 * toTarget.lengthSquared()) return null;

        BlockPos feet = BlockPos.ofFloored(pos);
        if (!CombatPathfinder.isWalkable(feet, world)) {
            feet = feet.down();
            if (!CombatPathfinder.isWalkable(feet, world)) return null;
        }
        int y = feet.getY();
        // One sprint jump of warning plus room to turn. A straight walk
        // does only the short forward probe, no path search or allocation
        // per sampled column.
        BlockPos.Mutable probe = new BlockPos.Mutable();
        double edge = 0.5;
        double range = Math.min(7, ahead + speed * 20);
        for (; edge <= range; edge += 0.5) {
            if (danger(world, pos, axis, y, edge, probe)) break;
        }
        if (edge > range || edge < 2) return null;
        double end = edge + 0.5;
        while (end <= edge + 8 && danger(world, pos, axis, y, end, probe)) end += 0.5;
        if (end > edge + 8) return null;
        Vec3d start = new Vec3d(pos.x, y, pos.z);
        // Keep the side for the whole crossing, including when the
        // target is directly over a cell we must refuse.
        for (int width = 2; width <= 5 && width <= edge; width++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                double offset = sign * width;
                Vec3d side = new Vec3d(-axis.z * offset, 0, axis.x * offset);
                Vec3d a = start.add(axis.multiply(edge - 1.25)).add(side);
                Vec3d b = start.add(axis.multiply(end + 1.25)).add(side);
                if (!dry(world, start, a, y) || !dry(world, a, b, y)) continue;
                entry = a;
                exit = b;
                heading = axis;
                return entry;
            }
        }
        return null;
    }

    private double lateralDistance(Vec3d a, Vec3d b) {
        return Math.abs((a.x - b.x) * heading.z - (a.z - b.z) * heading.x);
    }

    private static boolean danger(WorldView w, Vec3d p, Vec3d dir, int y, double dist, BlockPos.Mutable scratch) {
        int x = (int) Math.floor(p.x + dir.x * dist);
        int z = (int) Math.floor(p.z + dir.z * dist);
        return RouteHazards.lethalColumn(w, x, y, z, scratch);
    }

    // Baritone MovementDiagonal.java:135,158-165 rejects cutting either
    // corner over magma or lava. Sweep the body with steering clearance,
    // requiring a dry support at departure height or one below. No mining,
    // placement or jump on a bypass. Recheck the live segment in the walker.
    private static boolean dry(WorldView w, Vec3d start, Vec3d end, int y) {
        int steps = (int) Math.ceil(start.distanceTo(end) / 0.35);
        for (int i = 0; i <= steps; ++i) {
            double t = (double) i / steps;
            double x = start.x + t * (end.x - start.x);
            double z = start.z + t * (end.z - start.z);
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dz = -1; dz <= 1; dz += 2) {
                    BlockPos p = BlockPos.ofFloored(x + dx * 0.55, y, z + dz * 0.55);
                    if (CombatPathfinder.isWalkable(p, w)) continue;
                    if (!w.getBlockState(p).isAir() || !w.getBlockState(p.up()).isAir()
                            || !CombatPathfinder.isWalkable(p.down(), w)) return false;
                }
            }
        }
        return true;
    }
}
