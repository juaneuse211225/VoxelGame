package com.juaneuse.voxel.engine.mesh;

/** Unit-cube corners are counterclockwise when viewed from outside the block. */
public enum BlockFace {
    WEST (-1, 0, 0,  0,0,0, 0,0,1, 0,1,1, 0,1,0),
    EAST ( 1, 0, 0,  1,0,1, 1,0,0, 1,1,0, 1,1,1),
    DOWN ( 0,-1, 0,  0,0,0, 1,0,0, 1,0,1, 0,0,1),
    UP   ( 0, 1, 0,  0,1,1, 1,1,1, 1,1,0, 0,1,0),
    NORTH( 0, 0,-1,  1,0,0, 0,0,0, 0,1,0, 1,1,0),
    SOUTH( 0, 0, 1,  0,0,1, 1,0,1, 1,1,1, 0,1,1);

    final int dx, dy, dz;
    private final int[] corners;

    BlockFace(int dx, int dy, int dz, int... corners) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.corners = corners;
    }

    // Corners run from lower left counterclockwise in the outward-facing view.
    // V increases downward in the image. On top, V points south; on bottom, north.
    void writeVertices(float[] vertices, int offset, int x, int y, int z) {
        for (int i = 0; i < corners.length; i += 3) {
            vertices[offset++] = x + corners[i];
            vertices[offset++] = y + corners[i + 1];
            vertices[offset++] = z + corners[i + 2];
            vertices[offset++] = dx;
            vertices[offset++] = dy;
            vertices[offset++] = dz;
            vertices[offset++] = (i == 3 || i == 6) ? 1 : 0;
            vertices[offset++] = i < 6 ? 1 : 0;
        }
    }
}
