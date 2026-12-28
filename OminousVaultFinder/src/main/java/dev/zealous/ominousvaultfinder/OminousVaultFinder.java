
package dev.zealous.ominousvaultfinder;

import java.util.HashSet;
import java.util.Set;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import org.lwjgl.glfw.GLFW;

public final class OminousVaultFinder implements ClientModInitializer {

    private static final int SCAN_RADIUS = 48;
    private static final int SCAN_VERTICAL = 32;

    private static final Set<BlockPos> VAULTS = new HashSet<>();

    private static KeyMapping toggleKey;
    private static boolean enabled = true;
    private static long lastScanTick = 0;

    // Vanilla's see-through text background render type.
    private static final RenderType GREEN_RENDER_TYPE =
            RenderTypes.textBackgroundSeeThrough();

    @Override
    public void onInitializeClient() {

        toggleKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping(
                        "key.ominous_vault_finder.toggle",
                        GLFW.GLFW_KEY_H,
                        KeyMapping.Category.MISC
                )
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {

            while (toggleKey.consumeClick()) {
                enabled = !enabled;

                if (client.player != null) {
                    client.player.sendSystemMessage(
                            net.minecraft.network.chat.Component.literal(
                                    "Ominous Vault Finder: "
                                            + (enabled ? "ON" : "OFF")
                            )
                    );
                }
            }

            if (!enabled || client.level == null || client.player == null) {
                VAULTS.clear();
                return;
            }

            if (client.level.getGameTime() - lastScanTick >= 20) {
                lastScanTick = client.level.getGameTime();
                scan(client);
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {

            if (!enabled || VAULTS.isEmpty()) {
                return;
            }

            Minecraft client = Minecraft.getInstance();

            if (client.level == null || client.player == null) {
                return;
            }

            PoseStack poseStack = context.poseStack();
            SubmitNodeCollector collector = context.submitNodeCollector();

            Vec3 camera = context.levelState().cameraRenderState.pos;

            for (BlockPos pos : VAULTS) {

                poseStack.pushPose();

                poseStack.translate(
                        pos.getX() - camera.x,
                        pos.getY() - camera.y,
                        pos.getZ() - camera.z
                );

                collector.submitCustomGeometry(
                        poseStack,
                        GREEN_RENDER_TYPE,
                        (pose, vertices) -> drawVault(vertices, pose)
                );

                poseStack.popPose();
            }
        });
    }

    private static void drawVault(
            VertexConsumer vertices,
            PoseStack.Pose pose
    ) {

        // Translucent neon-green fill.
        drawBox(
                vertices, pose,
                0, 0, 0,
                1, 1, 1,
                35, 255, 0, 105
        );

        // Bright green edges.
        float t = 0.035f;

        // Four vertical edges.
        drawBox(vertices, pose, 0, 0, 0, t, 1, t,
                70, 255, 0, 255);
        drawBox(vertices, pose, 1-t, 0, 0, 1, 1, t,
                70, 255, 0, 255);
        drawBox(vertices, pose, 0, 0, 1-t, t, 1, 1,
                70, 255, 0, 255);
        drawBox(vertices, pose, 1-t, 0, 1-t, 1, 1, 1,
                70, 255, 0, 255);

        // Four top and four bottom edges.
        drawBox(vertices, pose, 0, 0, 0, 1, t, t,
                70, 255, 0, 255);
        drawBox(vertices, pose, 0, 1-t, 0, 1, 1, t,
                70, 255, 0, 255);
        drawBox(vertices, pose, 0, 0, 1-t, 1, t, 1,
                70, 255, 0, 255);
        drawBox(vertices, pose, 0, 1-t, 1-t, 1, 1, 1,
                70, 255, 0, 255);
    }

    private static void drawBox(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            int red, int green, int blue, int alpha
    ) {

        // Front.
        quad(vertices, pose,
                minX, minY, maxZ,
                maxX, minY, maxZ,
                maxX, maxY, maxZ,
                minX, maxY, maxZ,
                red, green, blue, alpha);

        // Back.
        quad(vertices, pose,
                maxX, minY, minZ,
                minX, minY, minZ,
                minX, maxY, minZ,
                maxX, maxY, minZ,
                red, green, blue, alpha);

        // Left.
        quad(vertices, pose,
                minX, minY, minZ,
                minX, minY, maxZ,
                minX, maxY, maxZ,
                minX, maxY, minZ,
                red, green, blue, alpha);

        // Right.
        quad(vertices, pose,
                maxX, minY, maxZ,
                maxX, minY, minZ,
                maxX, maxY, minZ,
                maxX, maxY, maxZ,
                red, green, blue, alpha);

        // Top.
        quad(vertices, pose,
                minX, maxY, maxZ,
                maxX, maxY, maxZ,
                maxX, maxY, minZ,
                minX, maxY, minZ,
                red, green, blue, alpha);

        // Bottom.
        quad(vertices, pose,
                minX, minY, minZ,
                maxX, minY, minZ,
                maxX, minY, maxZ,
                minX, minY, maxZ,
                red, green, blue, alpha);
    }

    private static void quad(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4,
            int red, int green, int blue, int alpha
    ) {

        vertex(vertices, pose, x1, y1, z1, red, green, blue, alpha);
        vertex(vertices, pose, x2, y2, z2, red, green, blue, alpha);
        vertex(vertices, pose, x3, y3, z3, red, green, blue, alpha);
        vertex(vertices, pose, x4, y4, z4, red, green, blue, alpha);
    }

    private static void vertex(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            float x, float y, float z,
            int red, int green, int blue, int alpha
    ) {
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, alpha);
    }

    private static void scan(Minecraft client) {

        VAULTS.clear();

        var level = client.level;
        BlockPos origin = client.player.blockPosition();

        int minChunkX = (origin.getX() - SCAN_RADIUS) >> 4;
        int maxChunkX = (origin.getX() + SCAN_RADIUS) >> 4;
        int minChunkZ = (origin.getZ() - SCAN_RADIUS) >> 4;
        int maxChunkZ = (origin.getZ() + SCAN_RADIUS) >> 4;

        Set<BlockPos> trialSpawners = new HashSet<>();
        Set<BlockPos> ominousVaults = new HashSet<>();

        int minY = Math.max(
                level.getMinY(),
                origin.getY() - SCAN_VERTICAL
        );

        int maxY = Math.min(
                level.getMaxY() - 1,
                origin.getY() + SCAN_VERTICAL
        );

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {

                // Only inspect chunks that are already loaded.
                LevelChunk chunk =
                        level.getChunkSource().getChunkNow(chunkX, chunkZ);

                if (chunk == null) {
                    continue;
                }

                int startX = chunkX << 4;
                int startZ = chunkZ << 4;

                for (int x = startX; x < startX + 16; x++) {
                    for (int z = startZ; z < startZ + 16; z++) {

                        if (Math.abs(x - origin.getX()) > SCAN_RADIUS
                                || Math.abs(z - origin.getZ()) > SCAN_RADIUS) {
                            continue;
                        }

                        for (int y = minY; y <= maxY; y++) {

                            BlockPos pos = new BlockPos(x, y, z);
                            var state = level.getBlockState(pos);

                            if (state.is(Blocks.TRIAL_SPAWNER)) {
                                trialSpawners.add(pos.immutable());
                            }

                            if (state.is(Blocks.VAULT)
                                    && state.getValue(VaultBlock.OMINOUS)) {
                                ominousVaults.add(pos.immutable());
                            }
                        }
                    }
                }
            }
        }

        // Trial Spawners act as the Trial Chamber indicator.
        if (!trialSpawners.isEmpty()) {
            VAULTS.addAll(ominousVaults);
        }
    }
}
