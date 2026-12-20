package com.juaneuse.voxel.core;

import com.juaneuse.voxel.engine.terrain.TerrainSettings;

public final class GameConfig {
	private GameConfig() {
		
	}
	
	public static final String TITLE = "Stratawild";
	
	public static final int WIN_WIDTH = 1280;
	public static final int WIN_HEIGTH = 720;
	
	public static final float FIELD_OF_VIEW  = 67f;
	
	public static final float NEAR_PLANE = 0.1f;
	public static final float FAR_PLANE = 300f;
	
	public static final int WORLD_WIDTH = 128;
	public static final int WORLD_HEIGHT = 64;
	public static final int WORLD_DEPTH = 128;
	public static final long WORLD_SEED = 742019L;
	public static final TerrainSettings TERRAIN = new TerrainSettings(WORLD_SEED, 24, 12, 0.025, 4, 0.5, 2.0);
	public static final int LOAD_COLUMNS_PER_FRAME = 2;
	public static final int LOAD_MESHES_PER_FRAME = 2;
	public static final long LOAD_BUDGET_NS = 4_000_000L;

	public static final double GRAVITY = 20;
	public static final double JUMP_VELOCITY = 7;
	public static final double PLAYER_WIDTH = 0.6;
	public static final double PLAYER_HEIGHT = 1.8;
	public static final double PLAYER_EYE_HEIGHT = 1.62;
	public static final float PLAYER_SPEED = 5f;
	public static final float MOUSE_SENSITIVITY = 0.15f;
	public static final boolean CHUNK_FRUSTUM_CULLING = true;
	public static final int INFINITE_RENDER_RADIUS = 3;
	public static final long GAMEPLAY_WORLD_BUDGET_NS = 4_000_000L;
	public static final boolean ANDROID_DEBUG_OVERLAY = false;
	public static final int MAX_MESH_REBUILDS_PER_FRAME = 2;
	public static final long MESH_REBUILD_BUDGET_NS = 4_000_000L;
	public static final float BLOCK_INTERACTION_DISTANCE = 6f;
	
}
