package com.juaneuse.voxel.engine.physics;

import com.juaneuse.voxel.engine.world.VoxelAccess;

/** Sweeps X, then Z, then Y so the floor is evaluated under the final horizontal footprint. */
public final class VoxelCollider {
    private VoxelCollider() {
    }

    /**
     * Only newly crossed faces constrain an axis. If a body starts embedded, it can move out of
     * the intersecting solids, but other solids still block it. No automatic depenetration.
     * Unavailable voxel data blocks newly crossed faces like solid terrain. A body already
     * overlapping unavailable cells can move out under the same rule as embedded solids.
     */
    public static CollisionResult move(VoxelAccess world, Aabb box, double dx, double dy, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) {
            throw new IllegalArgumentException("Displacements must be finite");
        }
        var bounds = world.bounds();
        AxisMove x = sweep(world, Axis.X, dx, box.minX(), box.maxX(), bounds.minX(), bounds.maxX(),
                box.minY(), box.maxY(), bounds.minY(), bounds.maxY(), box.minZ(), box.maxZ(), bounds.minZ(), bounds.maxZ());
        double minX = box.minX() + x.distance;
        double maxX = box.maxX() + x.distance;
        AxisMove z = sweep(world, Axis.Z, dz, box.minZ(), box.maxZ(), bounds.minZ(), bounds.maxZ(),
                minX, maxX, bounds.minX(), bounds.maxX(), box.minY(), box.maxY(), bounds.minY(), bounds.maxY());
        AxisMove y = sweep(world, Axis.Y, dy, box.minY(), box.maxY(), bounds.minY(), bounds.maxY(),
                minX, maxX, bounds.minX(), bounds.maxX(), box.minZ() + z.distance, box.maxZ() + z.distance, bounds.minZ(), bounds.maxZ());
        return new CollisionResult(x.distance, y.distance, z.distance, x.hit, z.hit, y.hit && dy < 0, y.hit && dy > 0);
    }

    private enum Axis { X, Y, Z }

    private record AxisMove(double distance, boolean hit) {
        static final AxisMove STATIONARY = new AxisMove(0, false);
    }

    // Scan perpendicular slices from near to far. The transverse intervals are half-open:
    // an integer maximum must exclude the voxel on the other side of a touching edge.
    private static AxisMove sweep(VoxelAccess world, Axis axis, double delta,
            double min, double max, long axisLow, long axisHigh, double minU, double maxU, long lowU, long highU,
            double minV, double maxV, long lowV, long highV) {
        if (delta == 0) {
            return AxisMove.STATIONARY;
        }
        long fromU = Math.max(lowU, (long) Math.floor(minU));
        long untilU = Math.min(highU, (long) Math.ceil(maxU));
        long fromV = Math.max(lowV, (long) Math.floor(minV));
        long untilV = Math.min(highV, (long) Math.ceil(maxV));
        if (fromU >= untilU || fromV >= untilV) {
            return new AxisMove(delta, false);
        }

        int step = delta > 0 ? 1 : -1;
        long first = delta > 0 ? Math.max(axisLow, (long) Math.ceil(max))
                : Math.min(axisHigh - 1, (long) (Math.floor(min) - 1));
        for (long slice = first; slice >= axisLow && slice < axisHigh; slice += step) {
            double distance = delta > 0 ? slice - max : (slice + 1.0) - min;
            if (Math.abs(distance) > Math.abs(delta)) {
                break;
            }
            for (long v = fromV; v < untilV; v++) {
                for (long u = fromU; u < untilU; u++) {
                    int id = switch (axis) {
                        case X -> world.sample((int) slice, (int) u, (int) v);
                        case Z -> world.sample((int) u, (int) v, (int) slice);
                        case Y -> world.sample((int) u, (int) slice, (int) v);
                    };
                    if (id != VoxelAccess.AIR_ID) {
                        // A rounded subtraction followed by addition must not cross the plane.
                        if ((step > 0 && max + distance > slice)
                                || (step < 0 && min + distance < slice + 1.0)) {
                            distance = Math.nextAfter(distance, 0);
                        }
                        return new AxisMove(distance, true);
                    }
                }
            }
        }
        return new AxisMove(delta, false);
    }
}
