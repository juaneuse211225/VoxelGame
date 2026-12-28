package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import com.juaneuse.voxel.engine.world.VoxelBounds;

import static com.juaneuse.voxel.engine.world.VoxelAccess.AIR_ID;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;

public final class ChunkMesher {
    private static final BlockFace[] FACES = BlockFace.values();

    private ChunkMesher() {
    }

    /** Unavailable cells are skipped, and faces against unavailable neighbors are suppressed. */
    public static MeshData build(VoxelAccess world, int chunkX, int chunkY, int chunkZ) {
        int originX = ChunkCoordinates.global(chunkX, 0);
        int originY = ChunkCoordinates.global(chunkY, 0);
        int originZ = ChunkCoordinates.global(chunkZ, 0);
        var bounds = world.bounds();
        long lowX = Math.max(originX, bounds.minX()), highX = Math.min((long) originX + SIZE, bounds.maxX());
        long lowY = Math.max(originY, bounds.minY()), highY = Math.min((long) originY + SIZE, bounds.maxY());
        long lowZ = Math.max(originZ, bounds.minZ()), highZ = Math.min((long) originZ + SIZE, bounds.maxZ());
        if (lowX >= highX || lowY >= highY || lowZ >= highZ) {
            throw new IndexOutOfBoundsException("Chunk outside voxel bounds");
        }
        int startX = (int) (lowX - originX), width = (int) (highX - lowX);
        int startY = (int) (lowY - originY), height = (int) (highY - lowY);
        int startZ = (int) (lowZ - originZ), depth = (int) (highZ - lowZ);

        // Keep six visibility bits per cell so output buffers can be sized exactly.
        byte[] masks = new byte[width * height * depth];
        int cell = 0;
        int faceCount = 0;
        for (int z = 0; z < depth; z++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int mask = visibleFaces(world, originX + startX + x, originY + startY + y, originZ + startZ + z);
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
            int x = startX + i % width;
            int y = startY + (i / width) % height;
            int z = startZ + i / (width * height);
            BlockDefinition block = BlockDefinition.fromId((byte) world.sample(originX + x, originY + y, originZ + z));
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

    private static int visibleFaces(VoxelAccess world, int x, int y, int z) {
        if (world.sample(x, y, z) <= AIR_ID) {
            return 0;
        }
        int mask = 0;
        for (BlockFace face : FACES) {
            if (isAir(world, (long) x + face.dx, (long) y + face.dy, (long) z + face.dz)) {
                mask |= 1 << face.ordinal();
            }
        }
        return mask;
    }
    private static boolean isAir(VoxelAccess world, long x, long y, long z) {
        return !VoxelBounds.INT_GRID.contains(x, y, z)
                || world.sample((int) x, (int) y, (int) z) == AIR_ID;
    }
}
