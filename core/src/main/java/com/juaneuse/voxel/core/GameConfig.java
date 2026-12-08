package com.juaneuse.voxel.core;

public final class GameConfig {
	private GameConfig() {
		
	}
	
	public static final String TITLE = "VoxelGame";
	
	public static final int WIN_WIDTH = 1280;
	public static final int WIN_HEIGTH = 720;
	
	public static final float FIELD_OF_VIEW  = 67f;
	
	public static final float NEAR_PLANE = 0.1f;
	public static final float FAR_PLANE = 300f;
	
	public static final int WORLD_WIDTH = 32;
	public static final int WORLD_HEIGTH = 16;
	public static final int WORLD_DEPTH = 32;
	
	public static final double SPAWN_X = 14.5;
	public static final double SPAWN_Z = 19.5;
	public static final double GRAVITY = 20;
	public static final double JUMP_VELOCITY = 7;
	public static final double PLAYER_WIDTH = 0.6;
	public static final double PLAYER_HEIGHT = 1.8;
	public static final double PLAYER_EYE_HEIGHT = 1.62;
	public static final float PLAYER_SPEED = 5f;
	public static final float MOUSE_SENSITIVITY = 0.15f;
	public static final float BLOCK_INTERACTION_DISTANCE = 6f;
	
}
