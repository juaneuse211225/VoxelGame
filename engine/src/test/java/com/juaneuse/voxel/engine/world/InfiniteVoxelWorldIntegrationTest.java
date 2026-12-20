package com.juaneuse.voxel.engine.world;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.terrain.TerrainSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.VoxelAccess.AIR_ID;
import static com.juaneuse.voxel.engine.world.VoxelAccess.UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class InfiniteVoxelWorldIntegrationTest {
    private static final int HEIGHT = 64;
    private static final long SEED = 742019L;

    @Test
    void meshesBetweenColumnsAndVerticalChunksAsAvailabilityChanges() {
        var world = new InfiniteVoxelWorld(17);
        var west = new ChunkColumnPos(-1, 0);
        var east = new ChunkColumnPos(0, 0);
        var westLow = new Chunk(new ChunkPos(-1, 0, 0));
        var westHigh = new Chunk(new ChunkPos(-1, 1, 0));
        var eastHigh = new Chunk(new ChunkPos(0, 1, 0));
        westLow.setBlockId(15, 15, 4, (byte) 3);
        westHigh.setBlockId(15, 0, 4, (byte) 3);
        eastHigh.setBlockId(0, 0, 4, (byte) 3);
        world.installColumn(west, List.of(westLow, westHigh));
        assertThat(faceCount(world, westLow.position())).isEqualTo(4);
        assertThat(faceCount(world, westHigh.position())).isEqualTo(4);
        assertThat(world.getResidentColumnCount()).isOne();

        world.installColumn(east, List.of());
        assertThat(faceCount(world, westLow.position())).isEqualTo(5);
        assertThat(faceCount(world, westHigh.position())).isEqualTo(5);
        world.removeColumn(east);
        assertThat(faceCount(world, westHigh.position())).isEqualTo(4);
        world.installColumn(east, List.of(eastHigh));
        assertThat(faceCount(world, westLow.position())).isEqualTo(5);
        assertThat(faceCount(world, westHigh.position())).isEqualTo(4);
        assertThat(faceCount(world, eastHigh.position())).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, Integer.MAX_VALUE})
    void meshesAtBothIntegerEdgesWithoutSamplingWrappedCoordinates(int x) {
        var world = new InfiniteVoxelWorld(1);
        var column = ChunkColumnPos.fromBlock(x, 1);
        world.installColumn(column, List.of());
        world.setBlockId(x, 0, 1, (byte) 3);
        assertThat(faceCount(world, new ChunkPos(column.x(), 0, column.z()))).isEqualTo(6);
        assertThat(world.getResidentColumnCount()).isOne();
        assertThat(world.getDirtyChunkCount()).isOne();
    }

    @ParameterizedTest
    @ValueSource(ints = {-16, 0, 16})
    void raysAndCollisionRespectAvailabilityAndSeeEditsImmediately(int boundary) {
        var world = new InfiniteVoxelWorld();
        var left = ChunkColumnPos.fromBlock(boundary - 1, 1);
        var right = ChunkColumnPos.fromBlock(boundary, 1);
        var far = ChunkColumnPos.fromBlock(boundary + SIZE, 1);
        world.installColumn(left, List.of());
        world.installColumn(far, List.of());
        world.setBlockId(boundary + SIZE, 1, 1, (byte) 3);
        var body = new Aabb(boundary - .8, 1.1, 1.1, boundary - .2, 1.9, 1.9);
        assertThat(VoxelRaycaster.cast(world, boundary - .5, 1.5, 1.5, 1, 0, 0, 40)).isNull();
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isCloseTo(.2, within(1e-12));
        assertThat(world.getResidentColumnCount()).isEqualTo(2);
        assertThat(world.sample(boundary, 1, 1)).isEqualTo(UNAVAILABLE);

        world.installColumn(right, List.of());
        assertThat(VoxelRaycaster.cast(world, boundary - .5, 1.5, 1.5, 1, 0, 0, 40).x())
                .isEqualTo(boundary + SIZE);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isEqualTo(2);
        world.setBlockId(boundary + 1, 1, 1, (byte) 255);
        assertThat(VoxelRaycaster.cast(world, boundary - .5, 1.5, 1.5, 1, 0, 0, 3).x())
                .isEqualTo(boundary + 1);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isCloseTo(1.2, within(1e-12));
        world.setBlockId(boundary + 1, 1, 1, AIR_ID);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isEqualTo(2);
        assertThat(world.getResidentColumnCount()).isEqualTo(3);
    }

    @Test
    void independentlyGeneratedTerrainIsDeterministicAndRetainsOverridesOnRegeneration() {
        var west = new ChunkColumnPos(-1, -1);
        var east = new ChunkColumnPos(0, -1);
        var forward = new InfiniteVoxelWorld();
        var reverse = new InfiniteVoxelWorld();
        var different = new InfiniteVoxelWorld();
        install(forward, generator(SEED), west);
        install(forward, generator(SEED), east);
        install(reverse, generator(SEED), east);
        install(reverse, generator(SEED), west);
        install(different, generator(SEED + 1), west);
        byte[] original = snapshot(forward, west);
        assertThat(snapshot(reverse, west)).isEqualTo(original);
        assertThat(snapshot(reverse, east)).isEqualTo(snapshot(forward, east));
        assertThat(snapshot(different, west)).isNotEqualTo(original);
        forward.removeColumn(west);
        install(forward, generator(SEED), west);
        assertThat(snapshot(forward, west)).isEqualTo(original);
        assertThat(forward.getRetainedEditCount()).isZero();
        forward.setBlockId(-16, 0, -16, AIR_ID);
        forward.setBlockId(-16, HEIGHT - 1, -16, (byte) 99);
        forward.removeColumn(west);
        install(forward, generator(SEED), west);
        assertThat(forward.sample(-16, 0, -16)).isZero();
        assertThat(forward.sample(-16, HEIGHT - 1, -16)).isEqualTo(99);
        assertThat(forward.getRetainedEditCount()).isEqualTo(2);
    }

    @Test
    void boundedManualTraversalRetainsOnlyResidentChunksAndDistinctEdits() {
        var world = new InfiniteVoxelWorld();
        var generator = generator(SEED);
        var window = new ArrayDeque<ChunkColumnPos>();
        int maximumColumns = 0, maximumSlots = 0, maximumChunks = 0, maximumArrays = 0, maximumDirty = 0;
        long generationNs = 0, storageNs = 0;
        for (int x = -256; x < 256; x++) {
            var position = new ChunkColumnPos(x, 0);
            long start = System.nanoTime();
            var source = generator.generateColumn(x, 0, HEIGHT);
            generationNs += System.nanoTime() - start;
            if (window.size() == 8) {
                var discarded = window.removeFirst();
                start = System.nanoTime();
                boolean removed = world.removeColumn(discarded);
                storageNs += System.nanoTime() - start;
                assertThat(removed).isTrue();
                assertThat(world.sample(discarded.originX(), 0, 0)).isEqualTo(UNAVAILABLE);
                for (int y = 0; y < HEIGHT / SIZE; y++) {
                    assertThat(world.dirtyRevision(new ChunkPos(discarded.x(), y, 0))).isZero();
                }
            }
            start = System.nanoTime();
            world.installColumn(position, source);
            storageNs += System.nanoTime() - start;
            window.addLast(position);
            maximumColumns = Math.max(maximumColumns, world.getResidentColumnCount());
            maximumSlots = Math.max(maximumSlots, world.getChunkCapacity());
            maximumChunks = Math.max(maximumChunks, world.getAllocatedChunkCount());
            maximumArrays = Math.max(maximumArrays, world.getAllocatedVoxelArrayCount());
            maximumDirty = Math.max(maximumDirty, world.getDirtyChunkCount());
            assertThat(world.getDirtyChunkCount()).isLessThanOrEqualTo(world.getAllocatedChunkCount());
        }
        assertThat(world.getRetainedEditCount()).isZero();
        window.forEach(world::removeColumn);
        assertThat(world.getResidentColumnCount()).isZero();
        assertThat(world.getDirtyChunkCount()).isZero();
        for (int x = -256; x < 256; x += 64) {
            var position = new ChunkColumnPos(x, 0);
            install(world, generator, position);
            for (int id = 200; id < 210; id++) {
                world.setBlockId(position.originX(), HEIGHT - 1, 0, (byte) id);
            }
            world.removeColumn(position);
            install(world, generator, position);
            assertThat(world.sample(position.originX(), HEIGHT - 1, 0)).isEqualTo(209);
            world.removeColumn(position);
        }
        assertThat(maximumColumns).isEqualTo(8);
        assertThat(maximumSlots).isEqualTo(32);
        assertThat(world.getRetainedEditCount()).isEqualTo(8);
        assertThat(world.getChunkCapacity()).isZero();
        assertThat(world.getAllocatedChunkCount()).isZero();
        assertThat(world.getAllocatedVoxelArrayCount()).isZero();
        assertThat(world.getDirtyChunkCount()).isZero();
        System.out.printf(Locale.ROOT,
                "512 columns: generation %.2f ms, installation and removal %.2f ms. "
                        + "Peak columns=%d slots=%d chunks=%d arrays=%d dirty=%d raw voxel bytes=%d. "
                        + "Final resident columns=%d, retained edits=%d.%n",
                generationNs / 1e6, storageNs / 1e6, maximumColumns, maximumSlots, maximumChunks,
                maximumArrays, maximumDirty, maximumArrays * ChunkCoordinates.VOLUME,
                world.getResidentColumnCount(), world.getRetainedEditCount());
    }

    private static int faceCount(InfiniteVoxelWorld world, ChunkPos pos) {
        return ChunkMesher.build(world, pos.x(), pos.y(), pos.z()).indices().length / 6;
    }

    private static TerrainGenerator generator(long seed) {
        return new TerrainGenerator(new TerrainSettings(seed, 24, 12, .025, 4, .5, 2));
    }

    private static void install(InfiniteVoxelWorld world, TerrainGenerator gen, ChunkColumnPos position) {
        world.installColumn(position, gen.generateColumn(position.x(), position.z(), HEIGHT));
    }

    private static byte[] snapshot(InfiniteVoxelWorld world, ChunkColumnPos pos) {
        byte[] blocks = new byte[SIZE * SIZE * HEIGHT];
        int i = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    blocks[i++] = (byte) world.sample(pos.originX() + x, y, pos.originZ() + z);
                }
            }
        }
        return blocks;
    }
}
