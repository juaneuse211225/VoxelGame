package com.juaneuse.voxel.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldSettingsTest {
    @Test
    void defaultsMatchTheReferenceWorldAndRetainTheCollisionLayout() {
        var settings = WorldSettings.defaults(742019, false);
        assertThat(settings.name()).isEqualTo("Mi mundo");
        assertThat(List.of(settings.width(), settings.height(), settings.depth())).containsExactly(128, 64, 128);
        assertThat(settings.terrain()).isEqualTo(GameConfig.TERRAIN);
        var collision = WorldSettings.defaults(-12, true);
        assertThat(List.of(collision.width(), collision.height(), collision.depth())).containsExactly(32, 16, 32);
        assertThat(collision.seed()).isEqualTo(-12);
    }

    @ParameterizedTest
    @ValueSource(strings = {"742019", "-18", "0", "+30", "-9223372036854775808", "9223372036854775807"})
    void trimsTheNameAndPassesSignedSeedsToTerrainSettings(String seed) {
        var settings = WorldSettings.fromForm("  Estratos de Ñire  ", " " + seed + " ", false,
                () -> { throw new AssertionError("An explicit seed does not need randomness"); });
        assertThat(settings.name()).isEqualTo("Estratos de Ñire");
        assertThat(settings.terrain().seed()).isEqualTo(Long.parseLong(seed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"palabra", "-", "1.5", "9223372036854775808", "-9223372036854775809"})
    void rejectsInvalidAndOverflowingSeeds(String seed) {
        assertThatThrownBy(() -> WorldSettings.fromForm("Mi mundo", seed, false, () -> 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("64 bits");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t ", "nombre\npartido", "12345678901234567890123456789012345678901"})
    void rejectsInvalidNames(String name) {
        assertThatThrownBy(() -> WorldSettings.fromForm(name, "1", false, () -> 2))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
    }

    @Test
    void resolvesABlankSeedOnceAndKeepsItWhenGeneratingTheWorld() {
        var calls = new AtomicInteger();
        var settings = WorldSettings.fromForm("Bosque", " ", false, () -> {
            calls.incrementAndGet();
            return Long.MIN_VALUE;
        });
        assertThat(settings.infinite()).isTrue();
        assertThat(List.of(settings.width(), settings.height(), settings.depth())).containsExactly(0, 64, 0);
        var world = new World(settings);
        assertThat(world.streaming().statistics().residentColumns()).isZero();
        world.streaming().update(.5, .5);
        assertThat(world.getBlock(0, 0, 0)).isEqualTo(BlockDefinition.STONE);
        assertThat(settings.terrain().seed()).isEqualTo(Long.MIN_VALUE);
        assertThat(calls.get()).isOne();
    }

    @Test
    void sessionWorldsAreIndependentAndUseTheSelectedSeed() {
        var reference = WorldSettings.defaults(742019, false);
        var first = new World(reference);
        var repeated = new World(reference);
        var different = new World(WorldSettings.defaults(44, false));
        assertThat(sample(first)).isEqualTo(sample(repeated)).isNotEqualTo(sample(different));
        first.setBlock(1, 0, 1, BlockDefinition.AIR);
        assertThat(repeated.getBlock(1, 0, 1)).isEqualTo(BlockDefinition.STONE);
        assertThat(first.getVoxelWorld()).isNotSameAs(repeated.getVoxelWorld());
    }

    private static List<BlockDefinition> sample(World world) {
        var blocks = new ArrayList<BlockDefinition>();
        for (int z = 0; z < world.getDepth(); z += 7) {
            for (int x = 0; x < world.getWidth(); x += 7) {
                for (int y = 12; y < 38; y++) blocks.add(world.getBlock(x, y, z));
            }
        }
        return blocks;
    }
}
