package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.world.*;
import java.util.List;

/** Standalone CPU workload; publishing each snapshot prevents allocation elimination. */
public final class SnapshotBenchmark {
    private static volatile ChunkSnapshot result;
    public static void main(String[] args) {
        var world = new InfiniteVoxelWorld(31);
        var positions = new ChunkPos[12];
        for (int i = 0; i < positions.length; i++) {
            int x = i - 6;
            positions[i] = new ChunkPos(x, i % 2, 0);
            world.installColumn(new ChunkColumnPos(x, 0), List.of());
            world.setBlockId(x * 16, i % 2 * 16, 0, (byte) 255);
        }
        VoxelAccess source = args.length > 0 && args[0].equals("scalar") ? new VoxelAccess() {
            public VoxelBounds bounds() { return world.bounds(); }
            public int sample(int x, int y, int z) { return world.sample(x, y, z); }
        } : world;
        for (int round = 0; round < 5; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 2400; i++) result = new ChunkSnapshot(source, positions[i % positions.length]);
            System.out.printf("round %d: %.1f ms%n", round, (System.nanoTime() - start) / 1e6);
        }
    }
}
