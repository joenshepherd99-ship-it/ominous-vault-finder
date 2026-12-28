# Ominous Vault Finder

Client-side Fabric mod for Minecraft Java 26.2.

## Intended behaviour
- Finds `minecraft:vault` blocks whose `ominous` block-state property is true.
- Scans only already-loaded client chunks in a 48-block horizontal / 32-block vertical area.
- Runs a Trial Chambers structure-piece check at the player's position before scanning.
- Draws red wireframe outlines through blocks.
- Press **H** to toggle highlighting.

## Build requirements
- Minecraft Java 26.2
- Java / JDK 25
- Fabric Loader 0.19.3+
- Fabric API 0.161.2+26.2
- Gradle 9.5.1+

Run `gradle build`; the jar should be in `build/libs/`.

## Important compatibility note
This is a source project, not a tested release jar. Minecraft 26.2 has a substantially changed rendering/toolchain API. The structure lookup and render-event signatures should be checked against the exact 26.2 client/Fabric API artifacts if Gradle reports a symbol mismatch. In particular, this project intentionally uses the 26.x unobfuscated Mojang-name Loom setup (no Yarn mappings and no remapJar task).

The mod does not request chunk loads. It only checks chunks that are already available to the client. The Trial Chambers check is performed at the player's position, so the player must be inside a recognised structure piece for the scan to run.
