package com.juaneuse.voxel.rendering;

import java.util.HashMap;
import java.util.Map;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.mesh.BlockFace;
import com.juaneuse.voxel.engine.mesh.MeshData;

/** Owns the single terrain texture page. Use on the rendering thread. */
final class BlockTextureAtlas implements Disposable {
    private final Map<String, TextureRegion> regions = new HashMap<>();
    private TextureAtlas atlas;

    BlockTextureAtlas() {
        FileHandle descriptor = Gdx.files.internal("terrain/blocks.atlas");
        var data = new TextureAtlas.TextureAtlasData(descriptor, descriptor.parent(), false);
        atlas = new TextureAtlas();
        try {
            if (data.getPages().size != 1) {
                throw new IllegalStateException("Expected a single terrain atlas page");
            }
            atlas.load(data);
            texture().setFilter(TextureFilter.Nearest, TextureFilter.Nearest);
            for (TextureAtlas.AtlasRegion region : atlas.getRegions()) {
                if (region.rotate || region.packedWidth != region.originalWidth
                        || region.packedHeight != region.originalHeight
                        || regions.putIfAbsent(region.name, region) != null) {
                    throw new IllegalStateException("Expected unique, unrotated and untrimmed region: " + region.name);
                }
            }
            for (BlockDefinition block : BlockDefinition.values()) {
                if (block != BlockDefinition.AIR) {
                    for (BlockFace face : BlockFace.values()) {
                        if (!regions.containsKey(block.texture(face))) {
                            throw new IllegalStateException("Missing terrain texture: " + block.texture(face));
                        }
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    Texture texture() {
        return atlas.getTextures().first();
    }

    float[] mapVertices(MeshData data) {
        float[] vertices = data.vertices().clone();
        int offset = MeshData.UV_OFFSET;
        for (String name : data.faceTextures()) {
            TextureRegion region = regions.get(name);
            float u = region.getU(), v = region.getV();
            float width = region.getU2() - u, height = region.getV2() - v;
            // Map to the full tile. Duplicated border texels protect samples at its edges.
            for (int corner = 0; corner < MeshData.VERTICES_PER_FACE; corner++) {
                vertices[offset] = u + vertices[offset] * width;
                vertices[offset + 1] = v + vertices[offset + 1] * height;
                offset += MeshData.FLOATS_PER_VERTEX;
            }
        }
        return vertices;
    }

    @Override
    public void dispose() {
        if (atlas != null) {
            TextureAtlas owned = atlas;
            atlas = null;
            regions.clear();
            owned.dispose();
        }
    }
}
