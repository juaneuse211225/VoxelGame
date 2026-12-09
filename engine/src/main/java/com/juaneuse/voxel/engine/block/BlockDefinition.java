package com.juaneuse.voxel.engine.block;

import com.juaneuse.voxel.engine.mesh.BlockFace;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

/** Fixed registry for built-in blocks. IDs are independent of enumeration order. */
public enum BlockDefinition {
    AIR(FiniteVoxelWorld.AIR_ID, null, null, null),
    GRASS((byte) 1, "grass_top", "dirt", "grass_side"),
    DIRT((byte) 2, "dirt", "dirt", "dirt"),
    STONE((byte) 3, "stone", "stone", "stone");

    private static final BlockDefinition[] BY_ID = new BlockDefinition[256];

    static {
        for (BlockDefinition block : values()) {
            int index = Byte.toUnsignedInt(block.id);
            if (BY_ID[index] != null) {
                throw new IllegalStateException("Duplicate block ID: " + index);
            }
            BY_ID[index] = block;
        }
    }

    private final byte id;
    private final String top;
    private final String bottom;
    private final String side;

    BlockDefinition(byte id, String top, String bottom, String side) {
        this.id = id;
        this.top = top;
        this.bottom = bottom;
        this.side = side;
    }

    public byte id() {
        return id;
    }

    /** AIR has no texture. */
    public String texture(BlockFace face) {
        return switch (face) {
            case UP -> top;
            case DOWN -> bottom;
            default -> side;
        };
    }

    /** Unknown bytes stay solid and use stone textures. The stored byte is preserved. */
    public static BlockDefinition fromId(byte id) {
        BlockDefinition block = BY_ID[Byte.toUnsignedInt(id)];
        return block == null ? STONE : block;
    }
}
