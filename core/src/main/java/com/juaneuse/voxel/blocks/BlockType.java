package com.juaneuse.voxel.blocks;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

public enum BlockType {
	AIR(FiniteVoxelWorld.AIR_ID),
	GRASS((byte) 1),
	DIRT((byte) 2),
	STONE((byte) 3);

	private static final BlockType[] TYPES = values();

	private final byte id;
	
	BlockType(byte id){
		this.id = id;
	}
	
	public byte getId() {
		return id;
	}

	public static BlockType fromId(byte id) {
		for (BlockType type : TYPES) {
			if (type.id == id) {
				return type;
			}
		}
		throw new IllegalArgumentException("Unknown block ID: " + id);
	}
}
