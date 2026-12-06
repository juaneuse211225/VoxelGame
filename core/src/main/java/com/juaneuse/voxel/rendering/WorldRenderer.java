
package com.juaneuse.voxel.rendering;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.Color;

import com.juaneuse.voxel.blocks.BlockType;
import com.juaneuse.voxel.world.World;

public class WorldRenderer {

    private final ModelBatch modelBatch;

    private final List<ModelInstance> instances =
        new ArrayList<>();

    private final List<Model> models =
        new ArrayList<>();

    public WorldRenderer(World world) {

        modelBatch = new ModelBatch();

        createWorldGeometry(world);
    }

    private void createWorldGeometry(World world) {

        ModelBuilder builder = new ModelBuilder();

        Model grassModel = builder.createBox(
            1f, 1f, 1f,
            new Material(
                ColorAttribute.createDiffuse(
                    new Color(0.25f, 0.65f, 0.20f, 1f)
                )
            ),
            VertexAttributes.Usage.Position |
            VertexAttributes.Usage.Normal
        );

        models.add(grassModel);

        for (int x = 0; x < world.getWidth(); x++) {

            for (int y = 0; y < world.getHeight(); y++) {

                for (int z = 0; z < world.getDepth(); z++) {

                    BlockType block = world.getBlock(x, y, z);

                    if (block == BlockType.AIR) {
                        continue;
                    }

                    ModelInstance instance =
                        new ModelInstance(grassModel);

                    instance.transform.setToTranslation(
                        x + 0.5f,
                        y + 0.5f,
                        z + 0.5f
                    );

                    instances.add(instance);
                }
            }
        }
    }

    public void render(PerspectiveCamera camera) {

        Gdx.gl.glClearColor(
            0.53f, 0.75f, 0.92f, 1f
        );

        Gdx.gl.glClear(
            GL20.GL_COLOR_BUFFER_BIT |
            GL20.GL_DEPTH_BUFFER_BIT
        );

        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);

        modelBatch.begin(camera);

        for (ModelInstance instance : instances) {
            modelBatch.render(instance);
        }

        modelBatch.end();
    }

    public void dispose() {

        modelBatch.dispose();

        for (Model model : models) {
            model.dispose();
        }

        instances.clear();
        models.clear();
    }
}
