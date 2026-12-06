package com.juaneuse.voxel.world;

import com.juaneuse.voxel.blocks.BlockType;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

public class World {

	private final FiniteVoxelWorld blocks;

	public World() {
		blocks = new FiniteVoxelWorld(
				GameConfig.WORLD_WIDTH, GameConfig.WORLD_HEIGTH, GameConfig.WORLD_DEPTH);
		generateInitialTerrain();
	}

	private void generateInitialTerrain() {
		for (int x = 0; x < blocks.getWidth(); x++) {
			for (int z = 0; z < blocks.getDepth(); z++) {
				blocks.setBlockId(x, 0, z, BlockType.GRASS.getId());
			}
		}
	}

	public BlockType getBlock(int x, int y, int z) {
		return BlockType.fromId(blocks.getBlockId(x, y, z));
	}

	/** A null block type clears the cell to air. */
	public void setBlock(int x, int y, int z, BlockType type) {
		blocks.setBlockId(x, y, z, type == null ? FiniteVoxelWorld.AIR_ID : type.getId());
	}

	public boolean isInside(int x, int y, int z) {
		return blocks.isInside(x, y, z);
	}

	public int getWidth() {
		return blocks.getWidth();
	}

	public int getHeight() {
		return blocks.getHeight();
	}

	public int getDepth() {
		return blocks.getDepth();
	}
}
