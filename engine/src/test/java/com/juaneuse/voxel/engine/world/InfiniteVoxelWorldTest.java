package com.juaneuse.voxel.engine.world;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.juaneuse.voxel.engine.world.VoxelAccess.AIR_ID;
import static com.juaneuse.voxel.engine.world.VoxelAccess.UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InfiniteVoxelWorldTest {
    private static final ChunkColumnPos WEST = new ChunkColumnPos(-1, 0);
    private static final ChunkColumnPos EAST = new ChunkColumnPos(0, 0);

    @Test
    void distinguishesMissingColumnsKnownAirAndTheWorldEnvelopeWithoutAllocating() {
        var world = new InfiniteVoxelWorld();
        assertThat(world.bounds()).isEqualTo(new VoxelBounds(Integer.MIN_VALUE, 0, Integer.MIN_VALUE,
                (long) Integer.MAX_VALUE + 1, 64, (long) Integer.MAX_VALUE + 1));
        assertThat(world.sample(-1, 0, 0)).isEqualTo(UNAVAILABLE);
        assertThat(world.sample(-1, 64, 0)).isZero();
        assertThat(world.sample(-1, -1, 0)).isZero();
        world.setBlockId(-1, 0, 0, (byte) 1);
        world.installColumn(WEST, List.of());
        world.setBlockId(-1, 64, 0, (byte) 1);
        world.setBlockId(-1, -1, 0, (byte) 1);
        world.setBlockId(-1, 0, 0, AIR_ID);
        for (int y = 0; y < 64; y++) {
            assertThat(world.sample(-1, y, 0)).isZero();
            assertThat(world.sample(0, y, 0)).isEqualTo(UNAVAILABLE);
        }
        var resident = new ArrayList<ChunkColumnPos>();
        world.forEachResidentColumn(resident::add);
        assertThat(resident).containsExactly(WEST);
        assertThat(world.getResidentColumnCount()).isOne();
        assertThat(world.getChunkCapacity()).isEqualTo(4);
        assertThat(world.getAllocatedChunkCount()).isZero();
        assertThat(world.getAllocatedVoxelArrayCount()).isZero();
        assertThat(world.getDirtyChunkCount()).isZero();
        assertThat(world.getRetainedEditCount()).isZero();
    }

    @Test
    void writesEveryUnsignedIdAndFreesTheVoxelArrayWhenTheChunkClears() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(WEST, List.of());
        var pos = new ChunkPos(-1, 3, 0);
        for (int id = 1; id <= 255; id++) {
            world.setBlockId(-2, 63, 4, (byte) id);
            assertThat(world.sample(-2, 63, 4)).isEqualTo(id);
        }
        assertThat(world.getAllocatedVoxelArrayCount()).isOne();
        assertThat(world.getDirtyChunkCount()).isOne();
        assertThat(world.getRetainedEditCount()).isOne();
        long revision = world.dirtyRevision(pos);
        world.setBlockId(-2, 63, 4, (byte) 255);
        assertThat(world.dirtyRevision(pos)).isEqualTo(revision);
        world.setBlockId(-2, 63, 4, AIR_ID);
        assertThat(world.sample(-2, 63, 4)).isZero();
        assertThat(world.getAllocatedVoxelArrayCount()).isZero();
        assertThat(world.getAllocatedChunkCount()).isOne();
        assertThat(world.getRetainedEditCount()).isZero();
        assertThat(world.dirtyRevision(pos)).isGreaterThan(revision);
        var allocated = new ArrayList<ChunkPos>();
        world.forEachAllocatedChunk(allocated::add);
        assertThat(allocated).containsExactly(pos);
    }

    @Test
    void copiesSuppliedChunksAndClipsThePartialTop() {
        var world = new InfiniteVoxelWorld(17);
        var bottom = new Chunk(new ChunkPos(-1, 0, 0));
        var top = new Chunk(new ChunkPos(-1, 1, 0));
        bottom.setBlockId(1, 0, 2, (byte) 2);
        top.setBlockId(1, 0, 2, (byte) 255);
        top.setBlockId(0, 1, 0, (byte) 55);
        var sources = new ArrayList<>(List.of(top, bottom));
        world.installColumn(WEST, sources);
        sources.clear();
        bottom.setBlockId(1, 0, 2, (byte) 3);
        top.setBlockId(1, 0, 2, AIR_ID);
        assertThat(world.sample(-15, 0, 2)).isEqualTo(2);
        assertThat(world.sample(-15, 16, 2)).isEqualTo(255);
        assertThat(world.sample(-16, 17, 0)).isZero();
        assertThat(world.getChunkCapacity()).isEqualTo(2);
        assertThat(world.getAllocatedVoxelArrayCount()).isEqualTo(2);
        world.setBlockId(-15, 16, 2, AIR_ID);
        assertThat(world.getAllocatedVoxelArrayCount()).isOne();
        assertThat(top.getBlockId(0, 1, 0)).isEqualTo((byte) 55);
    }

    @Test
    void validatesTheEntireColumnBeforePublishingOrInvalidatingIt() {
        var world = new InfiniteVoxelWorld(17);
        var neighbor = new Chunk(new ChunkPos(0, 0, 0));
        neighbor.setBlockId(0, 0, 3, (byte) 7);
        world.installColumn(EAST, List.of(neighbor));
        long revision = world.dirtyRevision(neighbor.position());
        var valid = new Chunk(new ChunkPos(-1, 0, 0));
        valid.setBlockId(15, 0, 3, (byte) 8);
        for (Chunk invalid : List.of(valid, new Chunk(new ChunkPos(-1, -1, 0)),
                new Chunk(new ChunkPos(-1, 2, 0)), neighbor, new Chunk(new ChunkPos(-1, 0, 1)))) {
            assertThatThrownBy(() -> world.installColumn(WEST, List.of(valid, invalid)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(world.sample(-1, 0, 3)).isEqualTo(UNAVAILABLE);
            assertThat(world.getResidentColumnCount()).isOne();
            assertThat(world.getDirtyChunkCount()).isOne();
            assertThat(world.dirtyRevision(neighbor.position())).isEqualTo(revision);
        }
        assertThatThrownBy(() -> world.installColumn(EAST, List.of())).isInstanceOf(IllegalStateException.class);
        assertThat(world.sample(0, 0, 3)).isEqualTo(7);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsNonPositiveHeights(int height) {
        assertThatThrownBy(() -> new InfiniteVoxelWorld(height)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keepsTheExtremeCoordinatesAndTallColumnEditsDistinct() {
        var world = new InfiniteVoxelWorld(Integer.MAX_VALUE);
        var min = ChunkColumnPos.fromBlock(Integer.MIN_VALUE, Integer.MIN_VALUE);
        var max = ChunkColumnPos.fromBlock(Integer.MAX_VALUE, Integer.MAX_VALUE);
        world.installColumn(min, List.of());
        world.installColumn(max, List.of());
        world.setBlockId(Integer.MIN_VALUE, 0, Integer.MIN_VALUE, (byte) 91);
        world.setBlockId(Integer.MIN_VALUE, 1 << 24, Integer.MIN_VALUE, (byte) 92);
        world.setBlockId(Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE, (byte) 93);
        assertThat(world.getAllocatedChunkCount()).isEqualTo(3);
        assertThat(world.removeColumn(min)).isTrue();
        assertThat(world.sample(Integer.MIN_VALUE, 0, Integer.MIN_VALUE)).isEqualTo(UNAVAILABLE);
        world.installColumn(min, List.of());
        assertThat(world.sample(Integer.MIN_VALUE, 0, Integer.MIN_VALUE)).isEqualTo(91);
        assertThat(world.sample(Integer.MIN_VALUE, 1 << 24, Integer.MIN_VALUE)).isEqualTo(92);
        assertThat(world.sample(Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE)).isEqualTo(93);
        assertThat(world.sample(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE)).isZero();
    }

    @Test
    void refusesToPublishAColumnIfRepresentedSlotCountWouldOverflow() {
        var world = new InfiniteVoxelWorld(Integer.MAX_VALUE);
        for (int x = 0; x < 15; x++) {
            world.installColumn(new ChunkColumnPos(x, 0), List.of());
        }
        var overflow = new ChunkColumnPos(15, 0);
        assertThatThrownBy(() -> world.installColumn(overflow, List.of())).isInstanceOf(ArithmeticException.class);
        assertThat(world.getResidentColumnCount()).isEqualTo(15);
        assertThat(world.getChunkCapacity()).isEqualTo(15 * (1 << 27));
        assertThat(world.sample(overflow.originX(), 0, 0)).isEqualTo(UNAVAILABLE);
        assertThat(world.getDirtyChunkCount()).isZero();
    }

    @Test
    void reappliesPlacedRemovedAndReplacedBlocksWithoutSharingEditsBetweenWorlds() {
        var world = new InfiniteVoxelWorld();
        var source = new Chunk(new ChunkPos(-1, 0, 0));
        source.setBlockId(1, 2, 3, (byte) 180);
        source.setBlockId(2, 2, 3, (byte) 201);
        world.installColumn(WEST, List.of(source));
        world.installColumn(EAST, List.of());
        world.setBlockId(-15, 2, 3, AIR_ID);
        world.setBlockId(-14, 2, 3, (byte) 227);
        world.setBlockId(-13, 50, 3, (byte) 255);
        for (int i = 0; i < 3; i++) {
            assertThat(world.removeColumn(WEST)).isTrue();
            assertThat(world.removeColumn(WEST)).isFalse();
            assertThat(world.sample(-15, 2, 3)).isEqualTo(UNAVAILABLE);
            assertThat(world.sample(0, 2, 3)).isZero();
            assertThat(world.getAllocatedChunkCount()).isZero();
            assertThat(world.getRetainedEditCount()).isEqualTo(3);
            world.installColumn(WEST, List.of(source));
            assertThat(world.sample(-15, 2, 3)).isZero();
            assertThat(world.sample(-14, 2, 3)).isEqualTo(227);
            assertThat(world.sample(-13, 50, 3)).isEqualTo(255);
            world.setBlockId(-14, 2, 3, (byte) 73);
            world.setBlockId(-14, 2, 3, (byte) 227);
        }
        var other = new InfiniteVoxelWorld();
        other.installColumn(WEST, List.of(source));
        assertThat(other.sample(-15, 2, 3)).isEqualTo(180);
        assertThat(other.sample(-14, 2, 3)).isEqualTo(201);
        assertThat(other.sample(-13, 50, 3)).isZero();
        assertThat(other.getRetainedEditCount()).isZero();

        world.setBlockId(-15, 2, 3, (byte) 180);
        world.setBlockId(-14, 2, 3, (byte) 201);
        world.setBlockId(-13, 50, 3, AIR_ID);
        assertThat(world.getRetainedEditCount()).isZero();
    }

    @Test
    void keepsOverridesOnDifferentBaseDataAndUsesTheNewBaseForUndo() {
        var world = new InfiniteVoxelWorld();
        var old = new Chunk(new ChunkPos(0, 0, 0));
        old.setBlockId(1, 0, 0, (byte) 7);
        world.installColumn(EAST, List.of(old));
        world.setBlockId(1, 0, 0, (byte) 8);
        world.removeColumn(EAST);
        var updated = new Chunk(new ChunkPos(0, 0, 0));
        updated.setBlockId(1, 0, 0, (byte) 9);
        world.installColumn(EAST, List.of(updated));
        assertThat(world.sample(1, 0, 0)).isEqualTo(8);
        world.setBlockId(1, 0, 0, (byte) 7);
        assertThat(world.getRetainedEditCount()).isOne();
        world.setBlockId(1, 0, 0, (byte) 9);
        assertThat(world.getRetainedEditCount()).isZero();
    }
}
