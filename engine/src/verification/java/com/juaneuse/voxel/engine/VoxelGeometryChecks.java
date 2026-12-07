package com.juaneuse.voxel.engine;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

public final class VoxelGeometryChecks {
    public static void main(String[] args) {
        checkStorage();
        checkSeams();
        checkPartialChunk();
        checkFloor();
        checkCheckerboard();
    }

    private static void checkStorage() {
        int width = 33, height = 18, depth = 17;
        FiniteVoxelWorld world = new FiniteVoxelWorld(width, height, depth);
        require(world.getChunksX() == 3 && world.getChunksY() == 2 && world.getChunksZ() == 2,
                "Chunk counts round up only the partial edges");
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    require(world.getBlockId(x, y, z) == 0, "Fresh cells are air and independent");
                    world.setBlockId(x, y, z, (byte) (1 + (x + 7 * y + 31 * z) % 255));
                }
            }
        }
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    require(world.getBlockId(x, y, z) == (byte) (1 + (x + 7 * y + 31 * z) % 255),
                            "Every byte ID survives a round trip");
                }
            }
        }
        for (int[] p : new int[][] {{-1, 0, 0}, {width, 0, 0}, {0, -1, 0},
                {0, height, 0}, {0, 0, -1}, {0, 0, depth}}) {
            world.setBlockId(p[0], p[1], p[2], (byte) 42);
            require(!world.isInside(p[0], p[1], p[2]) && world.getBlockId(p[0], p[1], p[2]) == 0,
                    "Padding and exterior coordinates stay outside");
        }
    }

    private static void checkSeams() {
        // Each pair straddles the 15/16 seam along a different axis.
        for (int axis = 0; axis < 3; axis++) {
            FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);
            int[] p = {0, 0, 0};
            p[axis] = 15;
            world.setBlockId(p[0], p[1], p[2], (byte) 1);
            p[axis]++;
            world.setBlockId(p[0], p[1], p[2], (byte) 2);
            int[] neighbor = {0, 0, 0};
            neighbor[axis] = 1;
            MeshData first = ChunkMesher.build(world, 0, 0, 0);
            MeshData second = ChunkMesher.build(world, neighbor[0], neighbor[1], neighbor[2]);
            checkGeometry(first, 5);
            checkGeometry(second, 5);
            checkMissingNormal(first, axis, 1);
            checkMissingNormal(second, axis, -1);
            world.setBlockId(p[0], p[1], p[2], (byte) 0);
            checkGeometry(ChunkMesher.build(world, 0, 0, 0), 6);
            checkGeometry(ChunkMesher.build(world, neighbor[0], neighbor[1], neighbor[2]), 0);
        }
    }

    private static void checkMissingNormal(MeshData mesh, int axis, int direction) {
        for (int i = 3 + axis; i < mesh.vertices().length; i += MeshData.FLOATS_PER_VERTEX) {
            require(mesh.vertices()[i] != direction, "Interior face at chunk seam");
        }
    }

    private static void checkPartialChunk() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 17, 17);
        checkGeometry(ChunkMesher.build(world, 1, 1, 1), 0);
        world.setBlockId(16, 16, 16, (byte) 1);
        MeshData mesh = ChunkMesher.build(world, 1, 1, 1);
        checkGeometry(mesh, 6);
        for (int i = 0; i < mesh.vertices().length; i += MeshData.FLOATS_PER_VERTEX) {
            for (int axis = 0; axis < 3; axis++) {
                float position = mesh.vertices()[i + axis];
                float normal = mesh.vertices()[i + 3 + axis];
                require(position == 0 || position == 1, "Partial chunk uses local unit-cube coordinates");
                require(normal == 0 || normal == 2 * position - 1, "Normal points out of the cube");
            }
        }
    }

    private static void checkFloor() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(16, 1, 16);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                world.setBlockId(x, 0, z, (byte) 1);
            }
        }
        checkGeometry(ChunkMesher.build(world, 0, 0, 0), 2 * 256 + 4 * 16);
    }

    private static void checkCheckerboard() {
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
        checkGeometry(mesh, 2048 * 6);
        require(Short.toUnsignedInt(mesh.indices()[mesh.indices().length - 1]) == 49151,
                "Indices beyond signed short range survive");
    }

    private static void checkGeometry(MeshData mesh, int faces) {
        float[] v = mesh.vertices();
        short[] indices = mesh.indices();
        require(mesh.vertexCount() == faces * 4 && indices.length == faces * 6, "Face count");
        for (int i = 0; i < indices.length; i += 3) {
            int a = Short.toUnsignedInt(indices[i]) * MeshData.FLOATS_PER_VERTEX;
            int b = Short.toUnsignedInt(indices[i + 1]) * MeshData.FLOATS_PER_VERTEX;
            int c = Short.toUnsignedInt(indices[i + 2]) * MeshData.FLOATS_PER_VERTEX;
            float ux = v[b] - v[a], uy = v[b + 1] - v[a + 1], uz = v[b + 2] - v[a + 2];
            float vx = v[c] - v[a], vy = v[c + 1] - v[a + 1], vz = v[c + 2] - v[a + 2];
            require(uy * vz - uz * vy == v[a + 3]
                    && uz * vx - ux * vz == v[a + 4]
                    && ux * vy - uy * vx == v[a + 5],
                    "Triangle winding agrees with face normal");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
