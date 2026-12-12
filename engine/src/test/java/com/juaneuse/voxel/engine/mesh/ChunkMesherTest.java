package com.juaneuse.voxel.engine.mesh;

import java.util.List;
import java.util.Set;

import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.juaneuse.voxel.engine.mesh.MeshData.FLOATS_PER_VERTEX;
import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.AIR_ID;
import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.CHUNK_SIZE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ChunkMesherTest {
    @ParameterizedTest
    @CsvSource({"1, 1, 1536", "2, 1, 2560", "3, 1, 3584", "2, 2, 4096"})
    void meshesOnlyTheExteriorOfSolidChunkArrangements(int chunksX, int chunksZ, int faces) {
        FiniteVoxelWorld world = solidWorld(chunksX * CHUNK_SIZE, CHUNK_SIZE, chunksZ * CHUNK_SIZE);
        int faceCount = 0;
        for (int z = 0; z < chunksZ; z++) {
            for (int x = 0; x < chunksX; x++) {
                faceCount += visibleFaces(world, x, 0, z);
            }
        }

        assertThat(faceCount).isEqualTo(faces);
    }

    @Test
    void omitsGeometryForAFullyEnclosedSolidChunk() {
        FiniteVoxelWorld world = solidWorld(3 * CHUNK_SIZE, 3 * CHUNK_SIZE, 3 * CHUNK_SIZE);

        assertGeometry(ChunkMesher.build(world, 1, 1, 1), 0);
    }

    @Test
    void remeshingAfterRemovalAndPlacementUpdatesBothSidesOfAChunkBoundary() {
        FiniteVoxelWorld world = solidWorld(2 * CHUNK_SIZE, CHUNK_SIZE, CHUNK_SIZE);
        int originalLeft = visibleFaces(world, 0, 0, 0);
        int originalRight = visibleFaces(world, 1, 0, 0);

        world.setBlockId(15, 8, 8, AIR_ID);
        assertThat(visibleFaces(world, 0, 0, 0)).isEqualTo(originalLeft + 5);
        assertThat(visibleFaces(world, 1, 0, 0)).isEqualTo(originalRight + 1);

        world.setBlockId(15, 8, 8, (byte) 1);
        assertThat(visibleFaces(world, 0, 0, 0)).isEqualTo(originalLeft);
        assertThat(visibleFaces(world, 1, 0, 0)).isEqualTo(originalRight);
    }

    @Test
    void returnsEmptyGeometryForAnUntouchedPartialChunk() {
        MeshData mesh = ChunkMesher.build(new FiniteVoxelWorld(17, 17, 17), 1, 1, 1);

        assertThat(mesh.vertices()).isEmpty();
        assertThat(mesh.indices()).isEmpty();
        assertThat(mesh.faceTextures()).isEmpty();
    }

    @Test
    void emitsSixOutwardFacesInChunkLocalCoordinatesForAnIsolatedEdgeBlock() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);
        world.setBlockId(16, 16, 16, (byte) 1);

        MeshData mesh = ChunkMesher.build(world, 1, 1, 1);

        assertGeometry(mesh, 6);
        float[] vertices = mesh.vertices();
        for (int vertex = 0; vertex < vertices.length; vertex += FLOATS_PER_VERTEX) {
            for (int axis = 0; axis < 3; axis++) {
                float position = vertices[vertex + axis];
                assertThat(position).isIn(0f, 1f);
                assertThat(vertices[vertex + 3 + axis]).isIn(0f, 2 * position - 1);
            }
        }
    }

    @Test
    void omitsBothSidesOfTheSharedFaceBetweenAdjacentBlocks() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(16, 16, 16);
        world.setBlockId(1, 2, 3, (byte) 1);
        world.setBlockId(2, 2, 3, (byte) 2);

        MeshData mesh = ChunkMesher.build(world, 0, 0, 0);

        assertGeometry(mesh, 10);
        assertThat(List.of(mesh.faceTextures())).containsExactlyInAnyOrder(
                "grass_top", "grass_side", "grass_side", "grass_side", "dirt",
                "dirt", "dirt", "dirt", "dirt", "dirt");
        float[] vertices = mesh.vertices();
        for (int i = 0; i < vertices.length; i += FLOATS_PER_VERTEX) {
            if (vertices[i] == 2f) {
                assertThat(vertices[i + 3]).isZero();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"WEST,0,0,1,0,-1,0", "EAST,0,0,-1,0,-1,0", "NORTH,-1,0,0,0,-1,0",
            "SOUTH,1,0,0,0,-1,0", "UP,1,0,0,0,0,1", "DOWN,1,0,0,0,0,-1"})
    void orientsLocalUvWhenLookingAtEachFaceFromOutside(BlockFace face,
            int ux, int uy, int uz, int vx, int vy, int vz) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(1, 1, 1);
        world.setBlockId(0, 0, 0, BlockDefinition.GRASS.id());
        MeshData mesh = ChunkMesher.build(world, 0, 0, 0);
        assertThat(mesh.faceTextures()[face.ordinal()]).isEqualTo(BlockDefinition.GRASS.texture(face));
        float[] vertices = mesh.vertices();
        int start = face.ordinal() * 4 * FLOATS_PER_VERTEX;
        int offset = MeshData.UV_OFFSET;
        assertThat(vertices[start + offset]).isZero();
        assertThat(vertices[start + offset + 1]).isEqualTo(1f);
        assertThat(vertices[start + FLOATS_PER_VERTEX + offset]).isEqualTo(1f);
        assertThat(vertices[start + FLOATS_PER_VERTEX + offset + 1]).isEqualTo(1f);
        assertThat(vertices[start + 2 * FLOATS_PER_VERTEX + offset]).isEqualTo(1f);
        assertThat(vertices[start + 2 * FLOATS_PER_VERTEX + offset + 1]).isZero();
        assertThat(vertices[start + 3 * FLOATS_PER_VERTEX + offset]).isZero();
        assertThat(vertices[start + 3 * FLOATS_PER_VERTEX + offset + 1]).isZero();
        int[] uDirection = {ux, uy, uz};
        int[] vDirection = {vx, vy, vz};
        for (int axis = 0; axis < 3; axis++) {
            assertThat(vertices[start + FLOATS_PER_VERTEX + axis] - vertices[start + axis])
                    .isEqualTo((float) uDirection[axis]);
            assertThat(vertices[start + axis] - vertices[start + 3 * FLOATS_PER_VERTEX + axis])
                    .isEqualTo((float) vDirection[axis]);
        }
    }

    @Test
    void changingAnOpaqueBlockAtASeamDirtiesChunksAndRemapsTextures() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 4, 4);
        world.setBlockId(15, 1, 1, BlockDefinition.GRASS.id());
        world.setBlockId(16, 1, 1, BlockDefinition.DIRT.id());
        var left = new ChunkPos(0, 0, 0);
        var right = new ChunkPos(1, 0, 0);
        MeshData before = ChunkMesher.build(world, 0, 0, 0);
        world.acknowledgeChunk(left, world.dirtyRevision(left));
        world.acknowledgeChunk(right, world.dirtyRevision(right));
        world.setBlockId(15, 1, 1, BlockDefinition.STONE.id());

        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(left, right);
        MeshData after = ChunkMesher.build(world, 0, 0, 0);
        assertThat(before.faceTextures()).contains("grass_top", "grass_side", "dirt");
        assertThat(after.faceTextures()).hasSize(5).containsOnly("stone");
        assertThat(after.indices()).containsExactly(before.indices());
        assertThat(after.vertices()).containsExactly(before.vertices());
        assertThat(ChunkMesher.build(world, 1, 0, 0).faceTextures()).hasSize(5).containsOnly("dirt");
    }

    @Test
    void unknownSolidIdsHaveValidFallbackTexturesAndOccludeTheirNeighbors() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(2, 1, 1);
        world.setBlockId(0, 0, 0, (byte) 255);
        world.setBlockId(1, 0, 0, BlockDefinition.STONE.id());

        MeshData mesh = ChunkMesher.build(world, 0, 0, 0);
        assertGeometry(mesh, 10);
        assertThat(mesh.faceTextures()).containsOnly("stone");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void hidesFacesAcrossAChunkSeamAndRevealsThemAfterClearingTheNeighbor(int axis) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);
        int[] position = {0, 0, 0};
        int[] neighborChunk = {0, 0, 0};
        neighborChunk[axis] = 1;
        position[axis] = 15;
        world.setBlockId(position[0], position[1], position[2], (byte) 1);
        position[axis] = 16;
        world.setBlockId(position[0], position[1], position[2], (byte) 2);

        MeshData first = ChunkMesher.build(world, 0, 0, 0);
        MeshData second = ChunkMesher.build(world, neighborChunk[0], neighborChunk[1], neighborChunk[2]);

        assertGeometry(first, 5);
        assertGeometry(second, 5);
        assertMissingNormal(first, axis, 1f);
        assertMissingNormal(second, axis, -1f);

        world.setBlockId(position[0], position[1], position[2], AIR_ID);
        assertGeometry(ChunkMesher.build(world, 0, 0, 0), 6);
        assertGeometry(ChunkMesher.build(world, neighborChunk[0], neighborChunk[1], neighborChunk[2]), 0);
    }

    @Test
    void meshesOnlyTheTopBottomAndPerimeterOfASolidFloor() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(16, 1, 16);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                world.setBlockId(x, 0, z, (byte) 1);
            }
        }

        assertGeometry(ChunkMesher.build(world, 0, 0, 0), 2 * 256 + 4 * 16);
    }

    @Test
    void meshesCheckerboardGeometryWithUnsignedIndicesBeyondTheSignedShortLimit() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(16, 16, 16);
        for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    if ((x + y + z) % 2 == 0) {
                        world.setBlockId(x, y, z, (byte) 1);
                    }
                }
            }
        }

        MeshData mesh = ChunkMesher.build(world, 0, 0, 0);

        assertGeometry(mesh, 2048 * 6);
        assertThat(Short.toUnsignedInt(mesh.indices()[mesh.indices().length - 1])).isEqualTo(49_151);
    }

    @ParameterizedTest
    @CsvSource({"-1, 0, 0", "2, 0, 0", "0, -1, 0", "0, 2, 0", "0, 0, -1", "0, 0, 2"})
    void rejectsChunkCoordinatesOutsideTheWorld(int x, int y, int z) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);

        assertThatExceptionOfType(IndexOutOfBoundsException.class)
                .isThrownBy(() -> ChunkMesher.build(world, x, y, z));
    }

    private static FiniteVoxelWorld solidWorld(int width, int height, int depth) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(width, height, depth);
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    world.setBlockId(x, y, z, (byte) 1);
                }
            }
        }
        return world;
    }

    private static int visibleFaces(FiniteVoxelWorld world, int chunkX, int chunkY, int chunkZ) {
        return ChunkMesher.build(world, chunkX, chunkY, chunkZ).indices().length / 6;
    }

    private static void assertMissingNormal(MeshData mesh, int axis, float direction) {
        for (int i = 3 + axis; i < mesh.vertices().length; i += FLOATS_PER_VERTEX) {
            assertThat(mesh.vertices()[i]).isNotEqualTo(direction);
        }
    }

    private static void assertGeometry(MeshData mesh, int faces) {
        float[] vertices = mesh.vertices();
        short[] indices = mesh.indices();
        assertThat(vertices).hasSize(faces * 4 * FLOATS_PER_VERTEX);
        assertThat(indices).hasSize(faces * 6);
        assertThat(mesh.vertexCount()).isEqualTo(faces * 4);
        Set<String> textureIds = Set.of("grass_top", "grass_side", "dirt", "stone");
        assertThat(mesh.faceTextures()).hasSize(faces).allMatch(textureIds::contains);
        for (short index : indices) {
            assertThat(Short.toUnsignedInt(index)).isLessThan(mesh.vertexCount());
        }
        for (int i = 0; i < indices.length; i += 3) {
            int a = Short.toUnsignedInt(indices[i]) * FLOATS_PER_VERTEX;
            int b = Short.toUnsignedInt(indices[i + 1]) * FLOATS_PER_VERTEX;
            int c = Short.toUnsignedInt(indices[i + 2]) * FLOATS_PER_VERTEX;
            float ux = vertices[b] - vertices[a], uy = vertices[b + 1] - vertices[a + 1];
            float uz = vertices[b + 2] - vertices[a + 2];
            float vx = vertices[c] - vertices[a], vy = vertices[c + 1] - vertices[a + 1];
            float vz = vertices[c + 2] - vertices[a + 2];
            float nx = vertices[a + 3], ny = vertices[a + 4], nz = vertices[a + 5];

            assertThat(nx * nx + ny * ny + nz * nz).isEqualTo(1f);
            assertThat(Math.abs(uy * vz - uz * vy - nx)).isZero();
            assertThat(Math.abs(uz * vx - ux * vz - ny)).isZero();
            assertThat(Math.abs(ux * vy - uy * vx - nz)).isZero();
            assertThat(vertices[b + 3]).isEqualTo(nx);
            assertThat(vertices[b + 4]).isEqualTo(ny);
            assertThat(vertices[b + 5]).isEqualTo(nz);
            assertThat(vertices[c + 3]).isEqualTo(nx);
            assertThat(vertices[c + 4]).isEqualTo(ny);
            assertThat(vertices[c + 5]).isEqualTo(nz);
        }
    }

    @Test
    void meshesNegativeAndZeroChunksWithoutExposingTheirSharedFace() {
        VoxelAccess world = (x, y, z) -> y == 2 && z == 3 && (x == -1 || x == 0) ? 1 : 0;
        var left = ChunkMesher.build(world, -1, 0, 0);
        var right = ChunkMesher.build(world, 0, 0, 0);
        assertGeometry(left, 5);
        assertGeometry(right, 5);
        assertMissingNormal(left, 0, 1);
        assertMissingNormal(right, 0, -1);
        for (int i = 0; i < left.vertices().length; i += FLOATS_PER_VERTEX) {
            assertThat(left.vertices()[i]).isBetween(15f, 16f);
        }
        assertThat(left.faceTextures()).contains("grass_top", "grass_side", "dirt");
    }

    @Test
    void suppressesFacesAgainstUnavailableNeighborsAndDoesNotWrapIntegerEdges() {
        VoxelAccess missing = (x, y, z) -> x < 0 ? VoxelAccess.UNAVAILABLE
                : x == 0 && y == 2 && z == 3 ? 1 : 0;
        assertGeometry(ChunkMesher.build(missing, 0, 0, 0), 5);
        VoxelAccess edge = (x, y, z) -> {
            if (x == Integer.MIN_VALUE) throw new AssertionError("Wrapped neighbor coordinate");
            return x == Integer.MAX_VALUE && y == 2 && z == 3 ? 1 : 0;
        };
        assertGeometry(ChunkMesher.build(edge, 134217727, 0, 0), 6);
    }
}
