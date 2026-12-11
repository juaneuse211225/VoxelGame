package com.juaneuse.voxel.engine.raycast;

import com.juaneuse.voxel.engine.world.VoxelAccess;

public final class VoxelRaycaster {
    private VoxelRaycaster() {
    }

    /**
     * Returns the first solid voxel, or null on a miss. The direction can have any finite nonzero
     * length. The maximum distance is inclusive and measured in world units.
     *
     * Traversal stops at unavailable data and returns null, without querying behind it.
     * On a grid plane, traversal chooses the cell ahead of the ray, or the positive-side cell
     * for an axis parallel to that plane. At ties it crosses all tied planes together, skipping
     * cells touched only at an edge or corner. X, then Y, then Z chooses the reported entry face.
     */
    public static RaycastResult cast(VoxelAccess world, double originX, double originY, double originZ,
            double directionX, double directionY, double directionZ, double maxDistance) {
        if (!Double.isFinite(originX) || !Double.isFinite(originY) || !Double.isFinite(originZ)
                || !Double.isFinite(directionX) || !Double.isFinite(directionY) || !Double.isFinite(directionZ)
                || !Double.isFinite(maxDistance) || maxDistance < 0) {
            throw new IllegalArgumentException("Ray coordinates and distance must be finite, with non-negative distance");
        }
        double scale = Math.max(Math.abs(directionX), Math.max(Math.abs(directionY), Math.abs(directionZ)));
        if (scale == 0) {
            throw new IllegalArgumentException("Ray direction must be nonzero");
        }

        double[] origin = {originX, originY, originZ};
        double[] direction = {directionX / scale, directionY / scale, directionZ / scale};
        double rayLength = Math.sqrt(direction[0] * direction[0] + direction[1] * direction[1]
                + direction[2] * direction[2]);
        var bounds = world.bounds();
        long[] lower = {bounds.minX(), bounds.minY(), bounds.minZ()};
        long[] upper = {bounds.maxX(), bounds.maxY(), bounds.maxZ()};
        int[] step = new int[3];
        double[] nearPlanes = new double[3];
        double enter = 0;
        double exit = Double.POSITIVE_INFINITY;

        // Clip against the query envelope first, even when the origin is far outside it.
        for (int axis = 0; axis < 3; axis++) {
            double component = direction[axis];
            double start = origin[axis];
            if (component == 0) {
                if (start < lower[axis] || start >= upper[axis]) {
                    return null;
                }
                nearPlanes[axis] = Double.NEGATIVE_INFINITY;
                continue;
            }
            step[axis] = component > 0 ? 1 : -1;
            long nearPlane = component > 0 ? lower[axis] : upper[axis];
            long farPlane = component > 0 ? upper[axis] : lower[axis];
            nearPlanes[axis] = (nearPlane - start) / component;
            enter = Math.max(enter, nearPlanes[axis]);
            exit = Math.min(exit, (farPlane - start) / component);
        }
        if (enter >= exit || enter * rayLength > maxDistance) {
            return null;
        }

        long[] cell = new long[3];
        double[] nextCrossing = new double[3];
        int entryAxis = -1;
        for (int axis = 0; axis < 3; axis++) {
            double start = origin[axis];
            double component = direction[axis];
            double position = nearPlanes[axis] == enter
                    ? (step[axis] > 0 ? lower[axis] : upper[axis])
                    : start + enter * component;
            double floor = Math.floor(position);
            boolean onPlane = position == floor && step[axis] != 0;
            cell[axis] = (long) floor;
            if (onPlane) {
                if (entryAxis == -1) {
                    entryAxis = axis;
                }
                if (step[axis] < 0) {
                    cell[axis]--;
                }
            }
            nextCrossing[axis] = nextPlane(cell[axis], step[axis], start, component);
        }

        double travelled = enter * rayLength;
        while (bounds.contains(cell[0], cell[1], cell[2])) {
            int x = (int) cell[0], y = (int) cell[1], z = (int) cell[2];
            int sample = world.sample(x, y, z);
            if (sample == VoxelAccess.UNAVAILABLE) {
                return null;
            }
            if (sample != VoxelAccess.AIR_ID) {
                return new RaycastResult(x, y, z,
                        entryAxis == 0 ? -step[0] : 0,
                        entryAxis == 1 ? -step[1] : 0,
                        entryAxis == 2 ? -step[2] : 0, travelled);
            }

            double crossing = Math.min(nextCrossing[0], Math.min(nextCrossing[1], nextCrossing[2]));
            travelled = crossing * rayLength;
            if (crossing >= exit || travelled > maxDistance) {
                return null;
            }
            entryAxis = -1;
            for (int axis = 0; axis < 3; axis++) {
                if (nextCrossing[axis] == crossing) {
                    if (entryAxis == -1) {
                        entryAxis = axis;
                    }
                    cell[axis] += step[axis];
                    nextCrossing[axis] = nextPlane(cell[axis], step[axis], origin[axis], direction[axis]);
                }
            }
        }
        return null;
    }

    private static double nextPlane(long cell, int step, double origin, double direction) {
        if (step == 0) {
            return Double.POSITIVE_INFINITY;
        }
        return (cell + (step > 0 ? 1 : 0) - origin) / direction;
    }
}
