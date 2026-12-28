
package dev.zealous.ominousvaultfinder;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.VaultBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.Shapes;

import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

public final class OminousVaultFinder implements ClientModInitializer {

    private static final int SCAN_RADIUS = 48;
    private static final int SCAN_VERTICAL = 32;

    private static final Set<BlockPos> VAULTS = new HashSet<>();

    private static KeyMapping toggleKey;
    private static boolean enabled = true;
    private static long lastScanTick = 0;

    @Override
    public void onInitializeClient() {

        toggleKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping(
                        "key.ominous_vault_finder.toggle",
                        InputConstants.Type.KEYSYM,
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
                                    "Ominous Vault Finder: " + (enabled ? "ON" : "OFF")
                            )
                    );
                }
            }

            if (!enabled || client.level == null || client.player == null) {
                VAULTS.clear();
                return;
            }

            if (client.level.getGameTime() - lastScanTick >= 10) {
                lastScanTick = client.level.getGameTime();
                scan(client);
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {

            Minecraft client = Minecraft.getInstance();

            if (!enabled || client.level == null || client.player == null) {
                return;
            }

            PoseStack poseStack = context.poseStack();

            for (BlockPos pos : VAULTS) {
                poseStack.pushPose();

                poseStack.translate(
                        pos.getX(),
                        pos.getY(),
                        pos.getZ()
                );

                context.submitNodeCollector().submitShapeOutline(
                        poseStack,
                        Shapes.block(),
                        RenderType.lines(),
                        0xFFFF2020,
                        2.0F,
                        true
                );

                poseStack.popPose();
            }
        });
    }

    private static void scan(Minecraft client) {

        VAULTS.clear();

        var level = client.level;
        var player = client.player;

        BlockPos origin = player.blockPosition();

        int minChunkX = (origin.getX() - SCAN_RADIUS) >> 4;
        int maxChunkX = (origin.getX() + SCAN_RADIUS) >> 4;
        int minChunkZ = (origin.getZ() - SCAN_RADIUS) >> 4;
        int maxChunkZ = (origin.getZ() + SCAN_RADIUS) >> 4;

        Set<BlockPos> trialSpawners = new HashSet<>();
        Set<BlockPos> ominousVaults = new HashSet<>();

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {

                // Only inspect chunks already loaded by the client.
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);

                if (chunk == null) {
                    continue;
                }

                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {

                    BlockPos pos = blockEntity.getBlockPos();

                    if (Math.abs(pos.getX() - origin.getX()) > SCAN_RADIUS
                            || Math.abs(pos.getZ() - origin.getZ()) > SCAN_RADIUS
                            || Math.abs(pos.getY() - origin.getY()) > SCAN_VERTICAL) {
                        continue;
                    }

                    if (blockEntity instanceof TrialSpawnerBlockEntity) {
                        trialSpawners.add(pos.immutable());
                    }

                    if (blockEntity instanceof VaultBlockEntity) {
                        if (level.getBlockState(pos).is(Blocks.VAULT)
                                && level.getBlockState(pos).getValue(VaultBlock.OMINOUS)) {
                            ominousVaults.add(pos.immutable());
                        }
                    }
                }
            }
        }

        // Only highlight vaults if a Trial Spawner is nearby.
        boolean insideTrialChamber = !trialSpawners.isEmpty();

        if (insideTrialChamber) {
            VAULTS.addAll(ominousVaults);
        }
    }
}
