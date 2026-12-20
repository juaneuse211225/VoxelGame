package com.juaneuse.voxel.world;

import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.ChunkStreamingController;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.engine.world.InfiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.StreamingSettings;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelWorld;

public class World {
	public static final double INFINITE_SPAWN_CENTER = 0.5;

	private final FiniteVoxelWorld finite;
	private final VoxelWorld blocks;
	private final ChunkStreamingController streaming;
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
		finite = settings.infinite() ? null : new FiniteVoxelWorld(settings.width(), settings.height(), settings.depth());
		if (settings.infinite()) {
			var streamed = new InfiniteVoxelWorld(settings.height());
			blocks = streamed;
			streaming = new ChunkStreamingController(streamed, settings.terrain(), StreamingSettings.DEFAULT);
		} else {
			blocks = finite;
			streaming = null;
		}
		spawnColumnX = settings.collisionTest() ? 14 : settings.width() / 2;
		spawnColumnZ = settings.collisionTest() ? 19 : settings.depth() / 2;
		if (generateImmediately && finite != null) {
			var generator = new TerrainGenerator(settings.terrain());
			for (int column = 0; column < generationUnits(); column++) {
				generate(column, generator);
			}
		}
	}

	int generationUnits() {
		return settings.collisionTest() ? 1 : finite.getChunksX() * finite.getChunksZ();
	}

	void generate(int column, TerrainGenerator generator) {
		if (settings.collisionTest()) {
			generateCollisionTestTerrain();
		} else {
			generator.generateColumn(column % finite.getChunksX(), column / finite.getChunksX(), finite.getHeight())
					.forEach(finite::installChunk);
		}
	}

	/** Re-evaluate the edited terrain each time the player needs a spawn. */
	public Vector3 findSpawn() {
		if (streaming != null) return findInfiniteSpawn();
		Vector3 preferred = spawnAt(spawnColumnX, spawnColumnZ);
		if (preferred != null && preferred.y + GameConfig.PLAYER_HEIGHT <= finite.getHeight()) {
			return preferred;
		}
		Vector3 closest = null;
		int closestDistance = Integer.MAX_VALUE;
		Vector3 fallback = preferred;
		for (int z = 0; z < finite.getDepth(); z++) {
			for (int x = 0; x < finite.getWidth(); x++) {
				int distance = Math.abs(x - spawnColumnX) + Math.abs(z - spawnColumnZ);
				if (distance >= closestDistance) {
					continue;
				}
				Vector3 candidate = spawnAt(x, z);
				if (candidate == null) {
					continue;
				}
				if (candidate.y + GameConfig.PLAYER_HEIGHT <= finite.getHeight()) {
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
		for (int y = finite.getHeight() - 1; y >= 0; y--) {
			if (blocks.sample(x, y, z) != FiniteVoxelWorld.AIR_ID) {
				return y;
			}
		}
		return -1;
	}

	private boolean hasClearance(double x, double y, double z) {
		double radius = GameConfig.PLAYER_WIDTH / 2;
		var body = new Aabb(x - radius, y, z - radius, x + radius, y + GameConfig.PLAYER_HEIGHT, z + radius);
		if (body.minX() < 0 || body.minZ() < 0 || body.maxX() > finite.getWidth() || body.maxZ() > finite.getDepth()) {
			return false;
		}
		for (int blockZ = (int) Math.floor(body.minZ()); blockZ < Math.ceil(body.maxZ()); blockZ++) {
			for (int blockY = (int) Math.floor(body.minY()); blockY < Math.ceil(body.maxY()); blockY++) {
				for (int blockX = (int) Math.floor(body.minX()); blockX < Math.ceil(body.maxX()); blockX++) {
					if (blocks.sample(blockX, blockY, blockZ) != FiniteVoxelWorld.AIR_ID) {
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
		return streaming == null ? finite : streaming.voxelAccess();
	}

	public ChunkStreamingController streaming() {
		return streaming;
	}

	public boolean spawnRegionReady() {
		return safetyReadyAt(INFINITE_SPAWN_CENTER, INFINITE_SPAWN_CENTER);
	}

	public boolean safetyReadyAt(double x, double z) {
		if (streaming == null) return true;
		var focus = streaming.focus();
		return focusMatches(x, z, focus) && streaming.safetyReady();
	}

	public int missingSafetyAt(double x, double z) {
		var focus = streaming.focus();
		if (focusMatches(x, z, focus)) return streaming.missingSafetyColumns();
		int diameter = 2 * streaming.settings().safetyRadius() + 1;
		return diameter * diameter;
	}

	private static boolean focusMatches(double x, double z, ChunkColumnPos focus) {
		return focus != null && focus.x() == ChunkCoordinates.chunk((int) Math.floor(x))
				&& focus.z() == ChunkCoordinates.chunk((int) Math.floor(z));
	}

	/** Tests all columns touched by the half-open body, even while it is above/below the terrain. */
	public boolean bodyAvailable(Aabb body) {
		var bounds = blocks.bounds();
		if (body.minX() < bounds.minX() || body.maxX() > bounds.maxX()
				|| body.minZ() < bounds.minZ() || body.maxZ() > bounds.maxZ()) return false;
		for (long z = (long) Math.floor(body.minZ()); z < Math.ceil(body.maxZ()); z++) {
			for (long x = (long) Math.floor(body.minX()); x < Math.ceil(body.maxX()); x++) {
				if (blocks.sample((int) x, 0, (int) z) == VoxelAccess.UNAVAILABLE) return false;
			}
		}
		return true;
	}

	private Vector3 findInfiniteSpawn() {
		if (!spawnRegionReady()) {
			throw new IllegalStateException("La zona de aparición aún no está disponible.");
		}
		var spawn = infiniteSpawnInColumn(0, 0);
		if (spawn != null) return spawn;
		throw new IllegalStateException("No hay una posición segura en la columna de aparición.");
	}

	/** Search the resident origin safety square, without widening the generation area. */
	public Vector3 findRespawnCandidate() {
		var origin = findRespawnCandidateInColumn(0, 0);
		if (origin != null) return origin;

		int radius = streaming.settings().safetyRadius();
		for (int ring = 1; ring <= radius; ring++) {
			for (int z = -ring; z <= ring; z++) {
				for (int x = -ring; x <= ring; x++) {
					if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
					var spawn = findRespawnCandidateInColumn(x, z);
					if (spawn != null) return spawn;
				}
			}
		}
		throw new IllegalStateException("No hay una posición segura en la zona de reaparición.");
	}

	private Vector3 findRespawnCandidateInColumn(int cx, int cz) {
		int x = ChunkCoordinates.global(cx, 0);
		int z = ChunkCoordinates.global(cz, 0);
		return blocks.sample(x, 0, z) == VoxelAccess.UNAVAILABLE ? null : infiniteSpawnInColumn(x, z);
	}

	private Vector3 infiniteSpawnInColumn(int startX, int startZ) {
		for (int radius = 0; radius < ChunkCoordinates.SIZE; radius++) {
			for (int z = 0; z <= radius; z++) {
				for (int x = 0; x <= radius; x++) {
					if (Math.max(x, z) != radius) continue;
					int bx = startX + x;
					int bz = startZ + z;
					for (int y = settings.height() - (int) Math.ceil(GameConfig.PLAYER_HEIGHT); y >= 1; y--) {
						if (safeInfiniteSpawn(bx + .5, y, bz + .5)) {
							return new Vector3(bx + .5f, y, bz + .5f);
						}
					}
				}
			}
		}
		return null;
	}

	public boolean safeInfiniteSpawn(double x, int y, double z) {
		return y >= 1 && y + GameConfig.PLAYER_HEIGHT <= settings.height()
				&& blocks.sample((int) Math.floor(x), y - 1, (int) Math.floor(z)) > VoxelAccess.AIR_ID
				&& clearInfiniteSpawn(x, y, z);
	}

	private boolean clearInfiniteSpawn(double x, int y, double z) {
		double radius = GameConfig.PLAYER_WIDTH / 2;
		var body = new Aabb(x - radius, y, z - radius, x + radius, y + GameConfig.PLAYER_HEIGHT, z + radius);
		if (!bodyAvailable(body)) return false;
		for (int bz = (int) Math.floor(body.minZ()); bz < Math.ceil(body.maxZ()); bz++) {
			for (int by = y; by < Math.ceil(body.maxY()); by++) {
				for (int bx = (int) Math.floor(body.minX()); bx < Math.ceil(body.maxX()); bx++) {
					if (blocks.sample(bx, by, bz) != VoxelAccess.AIR_ID) return false;
				}
			}
		}
		return true;
	}

	boolean rendersInitially(ChunkPos position) {
		return streaming == null || Math.abs(position.x()) <= GameConfig.INFINITE_RENDER_RADIUS
				&& Math.abs(position.z()) <= GameConfig.INFINITE_RENDER_RADIUS;
	}

	private void generateCollisionTestTerrain() {
		fill(BlockDefinition.GRASS, 0, 0, 0, finite.getWidth(), 1, finite.getDepth());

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
		int id = blocks.sample(x, y, z);
		if (id == VoxelAccess.UNAVAILABLE) throw new IllegalStateException("Voxel data is unavailable");
		return BlockDefinition.fromId((byte) id);
	}

	/** A null block type clears the cell to air. */
	public void setBlock(int x, int y, int z, BlockDefinition type) {
		blocks.setBlockId(x, y, z, type == null ? FiniteVoxelWorld.AIR_ID : type.id());
	}

	public boolean isInside(int x, int y, int z) {
		return blocks.bounds().contains(x, y, z);
	}

	public int getWidth() {
		return settings.width();
	}

	public int getHeight() {
		return settings.height();
	}

	public int getDepth() {
		return settings.depth();
	}
}
