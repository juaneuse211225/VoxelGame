# VoxelGame

A [libGDX](https://libgdx.com/) project generated with [gdx-liftoff](https://github.com/libgdx/gdx-liftoff).

This project was generated with a template including simple application launchers and an empty `ApplicationListener` implementation.

## Modules

- `engine` contains finite voxel storage, mesh generation, grid raycasting and AABB collision in pure Java.
- `core`: Main module with the application logic shared by all platforms.
- `lwjgl3`: Primary desktop platform using LWJGL3; was called 'desktop' in older docs.
- `android`: Android mobile platform. Needs Android SDK.

## Desktop controls

- **WASD** moves the camera, and the mouse aims the centered crosshair.
- **Left click** breaks the first block under the crosshair within 6 world units.
- **Right click** places a grass block against the targeted face if the adjacent cell is empty, inside the world and clear of the camera.
- **Escape** releases or recaptures the cursor. Block edits and the crosshair are active while the cursor is captured.

The 32 × 16 × 32 test world has four chunks, a flat floor and an L-shaped wall in front of spawn. Follow the wall across X = 16 or Z = 16 to test collisions and block edits at a chunk boundary. Two isolated obstacles provide jump targets. Near X = 20, Z = 7, jump up the steps to the platform and walk off its edge, or jump underneath it to test the low ceiling.

## Gradle

This project uses [Gradle](https://gradle.org/) to manage dependencies.
The Gradle wrapper was included, so you can run Gradle tasks using `gradlew.bat` or `./gradlew` commands.
Useful Gradle tasks and flags:

- `--continue`: when using this flag, errors will not stop the tasks from running.
- `--daemon`: thanks to this flag, Gradle daemon will be used to run chosen tasks.
- `--offline`: when using this flag, cached dependency archives will be used.
- `--refresh-dependencies`: this flag forces validation of all dependencies. Useful for snapshot versions.
- `android:lint`: performs Android project validation.
- `build`: builds sources and archives of every project.
- `cleanEclipse`: removes Eclipse project data.
- `cleanIdea`: removes IntelliJ project data.
- `clean`: removes `build` folders, which store compiled classes and built archives.
- `eclipse`: generates Eclipse project data.
- `idea`: generates IntelliJ project data.
- `lwjgl3:jar`: builds application's runnable jar, which can be found at `lwjgl3/build/libs`.
- `lwjgl3:run`: starts the application.
- `test`: runs unit tests (if any).

Note that most tasks that are not specific to a single project can be run with `name:` prefix, where the `name` should be replaced with the ID of a specific project.
For example, `core:clean` removes `build` folder only from the `core` project.

## Tests

Use JDK 21. The engine tests run on JUnit Platform and require no graphics context.

```sh
./gradlew :engine:test --max-workers=1
./gradlew :engine:check :core:compileJava :lwjgl3:compileJava --max-workers=1
```

Open `engine/build/reports/tests/test/index.html` for the HTML report. XML results are in `engine/build/test-results/test/`.
