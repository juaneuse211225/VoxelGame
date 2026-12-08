package com.juaneuse.voxel.engine.physics;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

/** Sweeps X, then Z, then Y so the floor is evaluated under the final horizontal footprint. */
public final class VoxelCollider {
    private VoxelCollider() {
    }

    /**
     * Only newly crossed faces constrain an axis. If a body starts embedded, it can move out of
     * the intersecting solids, but other solids still block it. No automatic depenetration.
     */
    public static CollisionResult move(FiniteVoxelWorld world, Aabb box, double dx, double dy, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) {
            throw new IllegalArgumentException("Displacements must be finite");
        }
        AxisMove x = sweep(world, Axis.X, dx, box.minX(), box.maxX(), world.getWidth(),
                box.minY(), box.maxY(), world.getHeight(), box.minZ(), box.maxZ(), world.getDepth());
        double minX = box.minX() + x.distance;
        double maxX = box.maxX() + x.distance;
        AxisMove z = sweep(world, Axis.Z, dz, box.minZ(), box.maxZ(), world.getDepth(),
                minX, maxX, world.getWidth(), box.minY(), box.maxY(), world.getHeight());
        AxisMove y = sweep(world, Axis.Y, dy, box.minY(), box.maxY(), world.getHeight(),
                minX, maxX, world.getWidth(), box.minZ() + z.distance, box.maxZ() + z.distance, world.getDepth());
        return new CollisionResult(x.distance, y.distance, z.distance, x.hit, z.hit, y.hit && dy < 0, y.hit && dy > 0);
    }

    private enum Axis { X, Y, Z }

    private record AxisMove(double distance, boolean hit) {
        static final AxisMove STATIONARY = new AxisMove(0, false);
    }

    // Scan perpendicular slices from near to far. The transverse intervals are half-open:
    // an integer maximum must exclude the voxel on the other side of a touching edge.
    private static AxisMove sweep(FiniteVoxelWorld world, Axis axis, double delta,
            double min, double max, int axisSize, double minU, double maxU, int sizeU,
            double minV, double maxV, int sizeV) {
        if (delta == 0) {
            return AxisMove.STATIONARY;
        }
        int fromU = Math.max(0, (int) Math.floor(minU));
        int untilU = Math.min(sizeU, (int) Math.ceil(maxU));
        int fromV = Math.max(0, (int) Math.floor(minV));
        int untilV = Math.min(sizeV, (int) Math.ceil(maxV));
        if (fromU >= untilU || fromV >= untilV) {
            return new AxisMove(delta, false);
        }

        int step = delta > 0 ? 1 : -1;
        int first = delta > 0 ? Math.max(0, (int) Math.ceil(max))
                : Math.min(axisSize - 1, (int) (Math.floor(min) - 1));
        for (int slice = first; slice >= 0 && slice < axisSize; slice += step) {
            double distance = delta > 0 ? slice - max : (slice + 1.0) - min;
            if (Math.abs(distance) > Math.abs(delta)) {
                break;
            }
            for (int v = fromV; v < untilV; v++) {
                for (int u = fromU; u < untilU; u++) {
                    byte id = switch (axis) {
                        case X -> world.getBlockId(slice, u, v);
                        case Z -> world.getBlockId(u, v, slice);
                        case Y -> world.getBlockId(u, slice, v);
                    };
                    if (id != FiniteVoxelWorld.AIR_ID) {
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
