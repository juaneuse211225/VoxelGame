package com.juaneuse.voxel.world;

import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

public class World {

	private final FiniteVoxelWorld blocks;

	public World() {
		blocks = new FiniteVoxelWorld(
				GameConfig.WORLD_WIDTH, GameConfig.WORLD_HEIGTH, GameConfig.WORLD_DEPTH);
		generateInitialTerrain();
	}

	public FiniteVoxelWorld getVoxelWorld() {
		return blocks;
	}

	private void generateInitialTerrain() {
		fill(BlockDefinition.GRASS, 0, 0, 0, blocks.getWidth(), 1, blocks.getDepth());

		// An L-shaped wall crosses the X and Z chunk boundaries.
		fill(BlockDefinition.STONE, 10, 1, 14, 21, 4, 15);
		fill(BlockDefinition.STONE, 20, 1, 15, 21, 4, 20);
		fill(BlockDefinition.DIRT, 8, 1, 20, 9, 2, 21);
		fill(BlockDefinition.STONE, 24, 1, 24, 25, 3, 25);

		// Two jumpable steps lead to a platform with two blocks of headroom beneath it.
		fill(BlockDefinition.DIRT, 18, 1, 7, 19, 2, 9);
		fill(BlockDefinition.DIRT, 19, 1, 7, 20, 3, 9);
		fill(BlockDefinition.GRASS, 20, 3, 6, 26, 4, 10);
	}

	/** Fills a region with an exclusive upper corner. */
	private void fill(BlockDefinition block, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		for (int z = minZ; z < maxZ; z++) {
			for (int y = minY; y < maxY; y++) {
				for (int x = minX; x < maxX; x++) {
					blocks.setBlockId(x, y, z, block.id());
				}
			}
		}
	}

	public BlockDefinition getBlock(int x, int y, int z) {
		return BlockDefinition.fromId(blocks.getBlockId(x, y, z));
	}

	/** A null block type clears the cell to air. */
	public void setBlock(int x, int y, int z, BlockDefinition type) {
		blocks.setBlockId(x, y, z, type == null ? FiniteVoxelWorld.AIR_ID : type.id());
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
