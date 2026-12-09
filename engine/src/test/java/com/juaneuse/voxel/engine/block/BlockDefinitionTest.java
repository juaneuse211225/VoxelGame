package com.juaneuse.voxel.engine.block;

import java.util.Arrays;

import com.juaneuse.voxel.engine.mesh.BlockFace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BlockDefinitionTest {
    @Test
    void builtInIdsAreUnique() {
        assertThat(Arrays.stream(BlockDefinition.values()).map(BlockDefinition::id).toList())
                .doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @CsvSource({"AIR,0", "GRASS,1", "DIRT,2", "STONE,3"})
    void builtInsRetainTheirStoredIds(BlockDefinition block, byte id) {
        assertThat(block.id()).isEqualTo(id);
        assertThat(BlockDefinition.fromId(id)).isSameAs(block);
    }

    @Test
    void unknownBytesResolveToSolidStone() {
        for (int id = 4; id < 256; id++) {
            assertThat(BlockDefinition.fromId((byte) id)).isSameAs(BlockDefinition.STONE);
        }
    }

    @ParameterizedTest
    @CsvSource({"UP,grass_top", "DOWN,dirt", "WEST,grass_side", "EAST,grass_side",
            "NORTH,grass_side", "SOUTH,grass_side"})
    void resolvesTexturesForAllBlockFaces(BlockFace face, String grassTexture) {
        assertThat(BlockDefinition.GRASS.texture(face)).isEqualTo(grassTexture);
        assertThat(BlockDefinition.DIRT.texture(face)).isEqualTo("dirt");
        assertThat(BlockDefinition.STONE.texture(face)).isEqualTo("stone");
        assertThat(BlockDefinition.AIR.texture(face)).isNull();
    }
}
