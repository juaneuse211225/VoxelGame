package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.AIR_ID;
import static org.assertj.core.api.Assertions.assertThat;

class DirtyChunksTest {
    private static final ChunkPos ORIGIN = new ChunkPos(0, 0, 0);

    @Test
    void marksOnlyTheOwningChunkForAnInteriorEdit() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(48, 48, 48);

        world.setBlockId(20, 20, 20, (byte) 1);

        assertThat(world.getDirtyChunks()).containsExactly(new ChunkPos(1, 1, 1));
    }

    @ParameterizedTest
    @CsvSource({"15, 2, 2, 1, 0, 0", "2, 15, 2, 0, 1, 0", "2, 2, 15, 0, 0, 1",
        "16, 2, 2, 1, 0, 0", "2, 16, 2, 0, 1, 0", "2, 2, 16, 0, 0, 1"})
    void marksBothSidesOfValidFaceBoundaries(int x, int y, int z, int neighborX, int neighborY, int neighborZ) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);

        world.setBlockId(x, y, z, (byte) 1);

        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(ORIGIN,
                new ChunkPos(neighborX, neighborY, neighborZ));
    }

    @Test
    void marksOnlyFaceNeighborsAtEdgesAndCorners() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(32, 32, 32);
        ChunkPos x = new ChunkPos(1, 0, 0);
        ChunkPos y = new ChunkPos(0, 1, 0);
        ChunkPos z = new ChunkPos(0, 0, 1);

        world.setBlockId(15, 15, 2, (byte) 1);
        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(ORIGIN, x, y);
        world.setBlockId(15, 15, 15, (byte) 1);
        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(ORIGIN, x, y, z);
    }

    @Test
    void excludesNeighborsOutsideTheWorldAtPartialAndFullOuterEdges() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(18, 16, 19);

        world.setBlockId(17, 15, 18, (byte) 1);

        assertThat(world.getDirtyChunks()).containsExactly(new ChunkPos(1, 0, 1));
    }

    @Test
    void ignoresOutsideWritesAndUnchangedBlocks() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(16, 16, 16);
        world.setBlockId(3, 3, 3, (byte) 1);
        world.acknowledgeChunk(ORIGIN, world.dirtyRevision(ORIGIN));

        world.setBlockId(3, 3, 3, (byte) 1);
        world.setBlockId(0, 0, 0, AIR_ID);
        world.setBlockId(-1, 0, 0, (byte) 1);
        world.setBlockId(0, 16, 0, (byte) 1);
        world.setBlockId(0, 0, 16, (byte) 1);

        assertThat(world.getDirtyChunks()).isEmpty();
    }

    @Test
    void deduplicatesEditsAndKeepsPendingChunksUntilIndividuallyAcknowledged() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(32, 16, 16);
        ChunkPos neighbor = new ChunkPos(1, 0, 0);
        world.setBlockId(15, 2, 2, (byte) 1);
        world.setBlockId(15, 2, 2, (byte) 2);
        var snapshot = world.getDirtyChunks();
        assertThat(snapshot).containsExactlyInAnyOrder(ORIGIN, neighbor);
        assertThat(world.getDirtyChunks()).isEqualTo(snapshot);

        world.acknowledgeChunk(ORIGIN, world.dirtyRevision(ORIGIN));
        assertThat(snapshot).containsExactlyInAnyOrder(ORIGIN, neighbor);
        assertThat(world.getDirtyChunks()).containsExactly(neighbor);

        world.setBlockId(15, 2, 2, AIR_ID);
        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(ORIGIN, neighbor);
    }

    @Test
    void installationInvalidatesOnlyTheOwnerAndOccupiedFaces() {
        var world = new FiniteVoxelWorld(48, 48, 48);
        var source = new Chunk(new ChunkPos(1, 1, 1));
        source.setBlockId(15, 0, 15, (byte) 1);
        world.installChunk(source);
        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(
                source.position(), new ChunkPos(2, 1, 1), new ChunkPos(1, 0, 1), new ChunkPos(1, 1, 2));
        world.getDirtyChunks().forEach(position -> world.acknowledgeChunk(position, world.dirtyRevision(position)));
        world.setBlockId(31, 16, 31, (byte) 1);
        assertThat(world.getDirtyChunks()).isEmpty();
    }

    @Test
    void rejectsStaleRevisionsWithoutChangingOrderOrClearingNeighborWork() {
        var world = new FiniteVoxelWorld(32, 16, 16);
        var neighbor = new ChunkPos(1, 0, 0);
        world.setBlockId(15, 1, 1, (byte) 1);
        long first = world.dirtyRevision(ORIGIN);
        long firstNeighbor = world.dirtyRevision(neighbor);
        world.setBlockId(15, 1, 1, (byte) 1);
        assertThat(world.dirtyRevision(ORIGIN)).isEqualTo(first);
        world.setBlockId(15, 1, 1, (byte) 255);
        assertThat(world.acknowledgeChunk(ORIGIN, first)).isFalse();
        assertThat(world.acknowledgeChunk(neighbor, firstNeighbor)).isFalse();
        var order = new java.util.ArrayList<ChunkPos>();
        world.forEachDirtyChunk((p, revision) -> order.add(p));
        assertThat(order).containsExactly(ORIGIN, neighbor);
        assertThat(world.acknowledgeChunk(ORIGIN, world.dirtyRevision(ORIGIN))).isTrue();
        assertThat(world.dirtyRevision(ORIGIN)).isZero();
        assertThat(world.getDirtyChunks()).containsExactly(neighbor);
    }
}
