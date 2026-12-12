package com.juaneuse.voxel.world;

import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelWorld;

public class World {

	private final FiniteVoxelWorld blocks;
	private final WorldSettings settings;
	private final int spawnColumnX;
	private final int spawnColumnZ;

	public World() {
		this(WorldSettings.defaults(GameConfig.WORLD_SEED, false));
	}

	public World(boolean collisionTestWorld) {
		this(WorldSettings.defaults(GameConfig.WORLD_SEED, collisionTestWorld));
	}

	/** Convenience constructor for callers that need a complete world without a renderer. */
	public World(WorldSettings settings) {
		this(settings, true);
	}

	World(WorldSettings settings, boolean generateImmediately) {
		this.settings = settings;
		blocks = new FiniteVoxelWorld(settings.width(), settings.height(), settings.depth());
		spawnColumnX = settings.collisionTest() ? 14 : blocks.getWidth() / 2;
		spawnColumnZ = settings.collisionTest() ? 19 : blocks.getDepth() / 2;
		if (generateImmediately) {
			var generator = new TerrainGenerator(settings.terrain());
			for (int column = 0; column < generationUnits(); column++) {
				generate(column, generator);
			}
		}
	}

	int generationUnits() {
		return settings.collisionTest() ? 1 : blocks.getChunksX() * blocks.getChunksZ();
	}

	void generate(int column, TerrainGenerator generator) {
		if (settings.collisionTest()) {
			generateCollisionTestTerrain();
		} else {
			generator.generateColumn(column % blocks.getChunksX(), column / blocks.getChunksX(), blocks.getHeight())
					.forEach(blocks::installChunk);
		}
	}

	/** Re-evaluate the edited terrain each time the player needs a spawn. */
	public Vector3 findSpawn() {
		Vector3 preferred = spawnAt(spawnColumnX, spawnColumnZ);
		if (preferred != null && preferred.y + GameConfig.PLAYER_HEIGHT <= blocks.getHeight()) {
			return preferred;
		}
		Vector3 closest = null;
		int closestDistance = Integer.MAX_VALUE;
		Vector3 fallback = preferred;
		for (int z = 0; z < blocks.getDepth(); z++) {
			for (int x = 0; x < blocks.getWidth(); x++) {
				int distance = Math.abs(x - spawnColumnX) + Math.abs(z - spawnColumnZ);
				if (distance >= closestDistance) {
					continue;
				}
				Vector3 candidate = spawnAt(x, z);
				if (candidate == null) {
					continue;
				}
				if (candidate.y + GameConfig.PLAYER_HEIGHT <= blocks.getHeight()) {
					closest = candidate;
					closestDistance = distance;
				} else if (fallback == null) {
					fallback = candidate;
				}
			}
		}
		if (closest != null) {
			return closest;
		}
		if (fallback != null) {
			// A heavily edited world can leave headroom only above its finite grid.
			return fallback;
		}
		// Restore one foothold when the entire world has been emptied.
		blocks.setBlockId(spawnColumnX, 0, spawnColumnZ, BlockDefinition.GRASS.id());
		return new Vector3(spawnColumnX + 0.5f, 1, spawnColumnZ + 0.5f);
	}

	private Vector3 spawnAt(int x, int z) {
		int feet = highestSolid(x, z) + 1;
		if (feet == 0 || !hasClearance(x + 0.5, feet, z + 0.5)) {
			return null;
		}
		return new Vector3(x + 0.5f, feet, z + 0.5f);
	}

	private int highestSolid(int x, int z) {
		for (int y = blocks.getHeight() - 1; y >= 0; y--) {
			if (blocks.getBlockId(x, y, z) != FiniteVoxelWorld.AIR_ID) {
				return y;
			}
		}
		return -1;
	}

	private boolean hasClearance(double x, double y, double z) {
		double radius = GameConfig.PLAYER_WIDTH / 2;
		var body = new Aabb(x - radius, y, z - radius, x + radius, y + GameConfig.PLAYER_HEIGHT, z + radius);
		if (body.minX() < 0 || body.minZ() < 0 || body.maxX() > blocks.getWidth() || body.maxZ() > blocks.getDepth()) {
			return false;
		}
		for (int blockZ = (int) Math.floor(body.minZ()); blockZ < Math.ceil(body.maxZ()); blockZ++) {
			for (int blockY = (int) Math.floor(body.minY()); blockY < Math.ceil(body.maxY()); blockY++) {
				for (int blockX = (int) Math.floor(body.minX()); blockX < Math.ceil(body.maxX()); blockX++) {
					if (blocks.getBlockId(blockX, blockY, blockZ) != FiniteVoxelWorld.AIR_ID) {
						return false;
					}
				}
			}
		}
		return true;
	}

	public VoxelWorld getVoxelWorld() {
		return blocks;
	}

	public ChunkedVoxelAccess renderAccess() {
		return blocks;
	}

	private void generateCollisionTestTerrain() {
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
