package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.AIR_ID;
import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.CHUNK_SIZE;

public final class ChunkMesher {
    private static final BlockFace[] FACES = BlockFace.values();

    private ChunkMesher() {
    }

    public static MeshData build(FiniteVoxelWorld world, int chunkX, int chunkY, int chunkZ) {
        if (chunkX < 0 || chunkX >= world.getChunksX() || chunkY < 0 || chunkY >= world.getChunksY()
                || chunkZ < 0 || chunkZ >= world.getChunksZ()) {
            throw new IndexOutOfBoundsException("Chunk outside finite world");
        }
        int originX = chunkX * CHUNK_SIZE;
        int originY = chunkY * CHUNK_SIZE;
        int originZ = chunkZ * CHUNK_SIZE;
        int width = Math.min(CHUNK_SIZE, world.getWidth() - originX);
        int height = Math.min(CHUNK_SIZE, world.getHeight() - originY);
        int depth = Math.min(CHUNK_SIZE, world.getDepth() - originZ);

        // Keep six visibility bits per cell so output buffers can be sized exactly.
        byte[] masks = new byte[width * height * depth];
        int cell = 0;
        int faceCount = 0;
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int mask = visibleFaces(world, originX + x, originY + y, originZ + z);
                    masks[cell++] = (byte) mask;
                    faceCount += Integer.bitCount(mask);
                }
            }
        }
        if (faceCount == 0) {
            return MeshData.EMPTY;
        }

        // Each grid interface contributes at most one face: at most 3*17*16*16
        // faces per chunk, or 52,224 vertices, within the unsigned short range.
        int vertexCount = faceCount * MeshData.VERTICES_PER_FACE;
        if (vertexCount > 65536) {
            throw new IllegalStateException("Chunk exceeds unsigned 16-bit index range");
        }
        float[] vertices = new float[vertexCount * MeshData.FLOATS_PER_VERTEX];
        short[] indices = new short[faceCount * 6];
        String[] faceTextures = new String[faceCount];
        int faceIndex = 0;
        int firstVertex = 0;
        int index = 0;
        for (int i = 0; i < masks.length; i++) {
            if (masks[i] == 0) {
                continue;
            }
            int x = i % width;
            int y = (i / width) % height;
            int z = i / (width * height);
            BlockDefinition block = BlockDefinition.fromId(world.getBlockId(originX + x, originY + y, originZ + z));
            for (BlockFace face : FACES) {
                if ((masks[i] & (1 << face.ordinal())) == 0) {
                    continue;
                }
                face.writeVertices(vertices, firstVertex * MeshData.FLOATS_PER_VERTEX, x, y, z);
                faceTextures[faceIndex++] = block.texture(face);
                indices[index++] = (short) firstVertex;
                indices[index++] = (short) (firstVertex + 1);
                indices[index++] = (short) (firstVertex + 2);
                indices[index++] = (short) firstVertex;
                indices[index++] = (short) (firstVertex + 2);
                indices[index++] = (short) (firstVertex + 3);
                firstVertex += MeshData.VERTICES_PER_FACE;
            }
        }
        return new MeshData(vertices, indices, faceTextures);
    }

    private static int visibleFaces(FiniteVoxelWorld world, int x, int y, int z) {
        if (world.getBlockId(x, y, z) == AIR_ID) {
            return 0;
        }
        int mask = 0;
        for (BlockFace face : FACES) {
            if (world.getBlockId(x + face.dx, y + face.dy, z + face.dz) == AIR_ID) {
                mask |= 1 << face.ordinal();
            }
        }
        return mask;
    }
}
