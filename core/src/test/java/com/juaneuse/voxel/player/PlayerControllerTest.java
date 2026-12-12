package com.juaneuse.voxel.player;

import java.lang.reflect.Proxy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PlayerControllerTest {
    private static final double STEP = 1.0 / 60;
    private final World world = new World(true);

    @Test
    void jumpPersistsAfterReleaseReachesApexAndRejectsMidairJump() {
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(STEP, 0, 0, 0, false);
        assertThat(player.isGrounded()).isTrue();
        control.update(STEP / 2, 0, 0, 0, true);
        control.update(STEP / 2, 0, 0, 0, false);
        double previous = player.y();
        assertThat(previous).isGreaterThan(1);
        control.update(STEP, 0, 0, 0, false);
        assertThat(player.y()).isGreaterThan(previous);
        double peak = player.y();
        boolean descends = false;
        for (int i = 0; i < 23; i++) {
            previous = player.y();
            control.update(STEP, 0, 0, 0, true);
            peak = Math.max(peak, player.y());
            descends |= player.y() < previous;
        }
        assertThat(peak).isBetween(2.0, 2.3);
        assertThat(descends).isTrue();
        for (int i = 0; i < 30; i++) control.update(STEP, 0, 0, 0, false);
        assertThat(player.isGrounded()).isTrue();
        assertThat(player.y()).isEqualTo(1);
    }

    @Test
    void holdingDesktopJumpUsesThePressEdgeWithoutAutoJumping() {
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(STEP, 0, 0, 0, false);
        var earlier = Gdx.input;
        boolean[] pressed = {true};
        try {
            Gdx.input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "isKeyPressed" -> (int) args[0] == Input.Keys.SPACE;
                        case "isKeyJustPressed" -> (int) args[0] == Input.Keys.SPACE && pressed[0];
                        default -> throw new AssertionError("Unexpected input call " + method);
                    });
            control.update(STEP, 0);
            assertThat(player.y()).isGreaterThan(1);
            pressed[0] = false;
            for (int i = 0; i < 100; i++) control.update(STEP, 0);
            assertThat(player.y()).isEqualTo(1);
            assertThat(player.isGrounded()).isTrue();
        } finally {
            Gdx.input = earlier;
        }
    }

    @Test
    void ceilingStopsAscentAndWallStillAllowsSliding() {
        world.setBlock(2, 3, 2, BlockDefinition.STONE);
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(STEP, 0, 0, 0, false);
        control.update(STEP, 0, 0, 0, true);
        control.update(STEP, 0, 0, 0, false);
        assertThat(player.bounds().maxY()).isCloseTo(3, within(1e-12));
        control.update(STEP, 0, 0, 0, false);
        assertThat(player.bounds().maxY()).isLessThan(3);
        for (int z = 1; z <= 6; z++) world.setBlock(4, 1, z, BlockDefinition.STONE);
        for (int i = 0; i < 30; i++) control.update(STEP, 0, 1, 1, false);
        assertThat(player.bounds().maxX()).isCloseTo(4, within(1e-12));
        assertThat(player.z()).isGreaterThan(4);
    }

    @Test
    void fallsAfterWalkingOffALedgeOrLosingTheSupportBlock() {
        var player = new Player(31.5, 1, 2.5);
        var control = new PlayerController(player, world);
        for (int i = 0; i < 18; i++) control.update(STEP, 0, 1, 0, false);
        assertThat(player.isGrounded()).isFalse();
        assertThat(player.y()).isLessThan(1);

        var supported = new Player(2.5, 1, 2.5);
        var other = new PlayerController(supported, world);
        other.update(STEP, 0, 0, 0, false);
        world.setBlock(2, 0, 2, BlockDefinition.AIR);
        other.update(STEP, 0, 0, 0, true);
        assertThat(supported.y()).isLessThan(1);
        assertThat(supported.isGrounded()).isFalse();
    }

    @Test
    void normalizesDiagonalMovementAndMatchesEquivalentFixedStepIntervals() {
        var first = new Player(2.5, 1, 2.5);
        var second = new Player(2.5, 1, 2.5);
        var split = new PlayerController(first, world);
        var grouped = new PlayerController(second, world);
        for (int i = 0; i < 60; i++) split.update(STEP, 0, 1, 1, false);
        for (int i = 0; i < 30; i++) grouped.update(2 * STEP, 0, 1, 1, false);
        assertThat(Math.hypot(first.x() - 2.5, first.z() - 2.5)).isCloseTo(5, within(1e-10));
        assertThat(second.x()).isEqualTo(first.x());
        assertThat(second.z()).isEqualTo(first.z());
        assertThat(second.y()).isEqualTo(first.y());
    }

    @Test
    void limitsCatchUpAndRespawnsAtRestAfterAPhysicsFall() {
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(1, 0, 1, 0, false);
        assertThat(player.x() - 2.5).isCloseTo(8 * STEP * 5, within(1e-12));

        player.reset(-2, -7.99, -2);
        for (int i = 0; i < 30 && player.x() < 0; i++) {
            control.update(STEP, 0, 1, 0, false);
        }
        assertThat(player.x()).isEqualTo(14.5);
        assertThat(player.y()).isEqualTo(1);
        assertThat(player.z()).isEqualTo(19.5);
        control.update(STEP, 0, 0, 0, false);
        assertThat(player.isGrounded()).isTrue();
        assertThat(player.x()).isEqualTo(14.5);
    }

    @Test
    void resettingInputAtPauseDropsQueuedJumpAndPartialStep() {
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(STEP, 0, 0, 0, false);
        control.update(STEP / 2, 0, 0, 0, true);
        control.resetInput();
        control.update(STEP / 2, 0, 1, 0, false);
        assertThat(player.x()).isEqualTo(2.5);
        control.update(STEP / 2, 0, 1, 0, false);
        assertThat(player.x()).isGreaterThan(2.5);
        assertThat(player.y()).isEqualTo(1);
        assertThat(player.isGrounded()).isTrue();
    }

    @Test
    void pauseClearsAnEdgeBufferedBeforeAnySimulationStep() {
        var player = new Player(2.5, 1, 2.5);
        var control = new PlayerController(player, world);
        control.update(STEP, 0, 0, 0, false);
        control.update(STEP / 2, 0, 0, 0, true);
        control.clearPendingJump();
        control.update(STEP / 2, 0, 0, 0, false);
        assertThat(player.isGrounded()).isTrue();
        assertThat(player.y()).isEqualTo(1);
    }
}
