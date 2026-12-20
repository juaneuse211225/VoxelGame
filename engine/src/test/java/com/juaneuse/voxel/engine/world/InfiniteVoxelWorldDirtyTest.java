package com.juaneuse.voxel.engine.world;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InfiniteVoxelWorldDirtyTest {
    private static final ChunkColumnPos WEST = new ChunkColumnPos(-1, 0);
    private static final ChunkColumnPos EAST = new ChunkColumnPos(0, 0);
    private static final ChunkPos WEST_LOWER = new ChunkPos(-1, 0, 0);
    private static final ChunkPos EAST_LOWER = new ChunkPos(0, 0, 0);

    @Test
    void dirtiesTheOwnerAndOnlyResidentFaceNeighborsOfACornerEdit() {
        var world = new InfiniteVoxelWorld();
        var upper = new ChunkPos(0, 1, 0);
        var north = new ChunkPos(0, 0, -1);
        var diagonal = new ChunkPos(-1, 0, -1);
        world.installColumn(EAST, List.of(solid(upper, 0, 0, 0)));
        world.installColumn(WEST, List.of(solid(WEST_LOWER, 15, 15, 0)));
        world.installColumn(new ChunkColumnPos(0, -1), List.of(solid(north, 0, 15, 15)));
        world.installColumn(new ChunkColumnPos(-1, -1), List.of(solid(diagonal, 15, 15, 15)));
        pending(world).forEach(world::acknowledgeChunk);
        world.setBlockId(0, 15, 0, (byte) 1);
        assertThat(pending(world).keySet()).containsExactly(EAST_LOWER, WEST_LOWER, upper, north);
        assertThat(world.dirtyRevision(diagonal)).isZero();
    }

    @Test
    void preservesFirstDirtiedOrderAndRejectsStaleAcknowledgments() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(EAST, List.of());
        world.installColumn(WEST, List.of());
        world.setBlockId(1, 2, 3, (byte) 1);
        long firstRevision = world.dirtyRevision(EAST_LOWER);
        world.setBlockId(-2, 2, 3, (byte) 1);
        world.setBlockId(1, 2, 3, (byte) 2);
        assertThat(world.dirtyRevision(EAST_LOWER)).isGreaterThan(firstRevision);
        assertThat(world.acknowledgeChunk(EAST_LOWER, firstRevision)).isFalse();
        assertThat(pending(world).keySet()).containsExactly(EAST_LOWER, WEST_LOWER);
        assertThat(world.acknowledgeChunk(EAST_LOWER, world.dirtyRevision(EAST_LOWER))).isTrue();
        assertThat(pending(world).keySet()).containsExactly(WEST_LOWER);
    }

    @Test
    void emptyColumnTransitionsInvalidateOnlyNeighborLayersWithBlocksOnTheSharedFace() {
        var world = new InfiniteVoxelWorld();
        var westUpper = new ChunkPos(-1, 1, 0);
        world.installColumn(WEST, List.of(solid(WEST_LOWER, 15, 1, 2), solid(westUpper, 2, 1, 2)));
        pending(world).forEach(world::acknowledgeChunk);
        world.installColumn(EAST, List.of());
        assertThat(pending(world).keySet()).containsExactly(WEST_LOWER);
        long afterInstall = world.dirtyRevision(WEST_LOWER);
        assertThat(world.removeColumn(EAST)).isTrue();
        long afterRemove = world.dirtyRevision(WEST_LOWER);
        assertThat(afterRemove).isGreaterThan(afterInstall);
        assertThat(world.acknowledgeChunk(WEST_LOWER, afterInstall)).isFalse();
        assertThat(world.removeColumn(EAST)).isFalse();
        assertThat(world.dirtyRevision(WEST_LOWER)).isEqualTo(afterRemove);
    }

    @Test
    void removalDropsClearedAndSolidChunkWorkAndReinstallationUsesNewRevisions() {
        var world = new InfiniteVoxelWorld();
        var westUpper = new ChunkPos(-1, 1, 0);
        var west = List.of(solid(WEST_LOWER, 15, 1, 2), solid(westUpper, 5, 1, 2));
        world.installColumn(WEST, west);
        world.installColumn(EAST, List.of(solid(EAST_LOWER, 0, 1, 2)));
        world.setBlockId(-11, 17, 2, VoxelAccess.AIR_ID);
        long oldRevision = world.dirtyRevision(WEST_LOWER);
        long oldNeighbor = world.dirtyRevision(EAST_LOWER);
        assertThat(world.dirtyRevision(westUpper)).isPositive();
        assertThat(world.removeColumn(WEST)).isTrue();
        assertThat(pending(world).keySet()).containsExactly(EAST_LOWER);
        assertThat(world.dirtyRevision(EAST_LOWER)).isGreaterThan(oldNeighbor);
        world.installColumn(WEST, west);
        assertThat(pending(world).keySet()).containsExactly(EAST_LOWER, WEST_LOWER);
        assertThat(world.acknowledgeChunk(WEST_LOWER, oldRevision)).isFalse();
        assertThat(world.dirtyRevision(WEST_LOWER)).isGreaterThan(oldRevision);
    }

    private static Map<ChunkPos, Long> pending(InfiniteVoxelWorld world) {
        var entries = new LinkedHashMap<ChunkPos, Long>();
        world.forEachDirtyChunk(entries::put);
        return entries;
    }

    private static Chunk solid(ChunkPos position, int x, int y, int z) {
        var chunk = new Chunk(position);
        chunk.setBlockId(x, y, z, (byte) 3);
        return chunk;
    }
}
