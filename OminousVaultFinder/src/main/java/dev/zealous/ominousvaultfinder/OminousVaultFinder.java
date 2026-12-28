package dev.zealous.ominousvaultfinder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.ominous_vault_finder.toggle",
                GLFW.GLFW_KEY_H,
                KeyMapping.Category.MISC
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal(
                                    "Ominous Vault Finder: " + (enabled ? "ON" : "OFF")
                            ), true
                    );
                }
            }

            if (!enabled || client.level == null || client.player == null) {
                VAULTS.clear();
                return;
            }

            // Throttle scanning; only inspect chunks already present in the client world.
            if (client.level.getGameTime() - lastScanTick >= 10) {
                lastScanTick = client.level.getGameTime();
                scan(client);
            }
        });

        WorldRenderEvents.LAST.register(context -> render(context.matrixStack(), context.consumers(),
                context.camera().position()));
    }

    private static void scan(Minecraft client) {
        VAULTS.clear();
        var level = client.level;
        var player = client.player;
        BlockPos origin = player.blockPosition();

        // The player must be inside a Trial Chambers structure piece.
        // This deliberately prevents scanning/showing vaults from nearby caves or structures.
        boolean insideTrialChamber = level.structureManager()
                .getStructureWithPieceAt(origin, BuiltinStructures.TRIAL_CHAMBERS).isValid();

        if (!insideTrialChamber) return;

        int minX = origin.getX() - SCAN_RADIUS;
        int maxX = origin.getX() + SCAN_RADIUS;
        int minY = Math.max(level.getMinY(), origin.getY() - SCAN_VERTICAL);
        int maxY = Math.min(level.getMaxY(), origin.getY() + SCAN_VERTICAL);
        int minZ = origin.getZ() - SCAN_RADIUS;
        int maxZ = origin.getZ() + SCAN_RADIUS;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // Do not request or generate chunks. Skip anything not already loaded.
                if (!level.hasChunkAt(new BlockPos(x, origin.getY(), z))) continue;

                for (int y = minY; y <= maxY; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(net.minecraft.world.level.block.Blocks.VAULT)
                            && state.getValue(VaultBlock.OMINOUS)) {
                        VAULTS.add(pos.immutable());
                    }
                }
            }
        }
    }

    private static void render(PoseStack poseStack, net.minecraft.client.renderer.MultiBufferSource buffers,
                               Vec3 cameraPosition) {
        Minecraft client = Minecraft.getInstance();
        if (!enabled || client.level == null || client.player == null || VAULTS.isEmpty()) return;

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        poseStack.pushPose();
        poseStack.translate(-cameraPosition.x, -cameraPosition.y, -cameraPosition.z);

        for (BlockPos pos : VAULTS) {
            AABB box = new AABB(pos).inflate(0.025);
            LevelRenderer.renderLineBox(poseStack, lines, box, 1.0F, 0.12F, 0.08F, 1.0F);
        }

        poseStack.popPose();
    }
}
