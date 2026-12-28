
package dev.zealous.ominousvaultfinder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTranslucentRenderContext;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import org.lwjgl.glfw.GLFW;

public final class OminousVaultFinder implements ClientModInitializer {

    private static final int SCAN_RADIUS = 48;
    private static final int SCAN_VERTICAL = 32;

    private static final Set<BlockPos> VAULTS = new HashSet<>();

    private static volatile List<BlockPos> renderPositions = List.of();

    private static KeyMapping toggleKey;
    private static boolean enabled = true;
    private static long lastScanTick = 0;

    // Custom pipeline: ignores block depth and supports transparency.
    private static final RenderPipeline GREEN_THROUGH_WALLS =
            RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "ominous_vault_finder",
                                    "pipeline/green_vault"
                            )
                    )
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withFragmentShader("core/position_color")
                    .withCull(false)
                    .withVertexShader("core/position_color")
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withColorTargetState(
                            new ColorTargetState(BlendFunction.TRANSLUCENT)
                    )
                    .withDepthStencilState(Optional.empty())
                    .build();

    private static final StagedVertexBuffer BUFFER =
            new StagedVertexBuffer(
                    () -> "Ominous Vault Finder",
                    RenderType.SMALL_BUFFER_SIZE
            );

    private static final Vector4f COLOR_MODULATOR =
            new Vector4f(1f, 1f, 1f, 1f);

    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();

    private StagedVertexBuffer.Draw currentDraw;

    private record VaultRenderState(List<BlockPos> positions) {}

    private VaultRenderState renderState =
            new VaultRenderState(List.of());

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
                renderPositions = List.of();
                return;
            }

            if (client.level.getGameTime() - lastScanTick >= 20) {
                lastScanTick = client.level.getGameTime();
                scan(client);
            }
        });

        // Extract positions before the drawing phase.
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            renderState = new VaultRenderState(
                    enabled ? List.copyOf(renderPositions) : List.of()
            );
        });

        // Prepare the green cube geometry.
        LevelRenderEvents.BEFORE_RENDER_PASS.register(this::prepare);

        // Draw the cubes through walls.
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(this::draw);

        LevelRenderEvents.AFTER_RENDER_PASS.register(context -> {
            BUFFER.endFrame();
        });
    }

    private void prepare(LevelTerrainRenderContext context) {

        currentDraw = null;

        if (renderState.positions().isEmpty()) {
            return;
        }

        VertexFormat format = GREEN_THROUGH_WALLS.getVertexFormatBinding(0);

        PrimitiveTopology topology =
                GREEN_THROUGH_WALLS.getPrimitiveTopology();

        StagedVertexBuffer.Draw draw = BUFFER.appendDraw(
                format,
                topology,
                null
        );

        Vec3 camera = context.levelState().cameraRenderState.pos;

        Matrix4f matrix = new Matrix4f()
                .translate(
                        (float) -camera.x,
                        (float) -camera.y,
                        (float) -camera.z
                );

        VertexConsumer vertices = BUFFER.getVertexBuilder(draw);

        for (BlockPos pos : renderState.positions()) {

            float x = pos.getX();
            float y = pos.getY();
            float z = pos.getZ();

            // Translucent green fill.
            addBox(
                    matrix, vertices,
                    x, y, z,
                    x + 1, y + 1, z + 1,
                    0.05f, 1.0f, 0.0f, 0.40f
            );

            // Bright green outer edges.
            float thickness = 0.035f;

            // Four vertical edges.
            addBox(matrix, vertices,
                    x, y, z,
                    x + thickness, y + 1, z + thickness,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x + 1 - thickness, y, z,
                    x + 1, y + 1, z + thickness,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x, y, z + 1 - thickness,
                    x + thickness, y + 1, z + 1,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x + 1 - thickness, y, z + 1 - thickness,
                    x + 1, y + 1, z + 1,
                    0.35f, 1f, 0.05f, 1f);

            // Top and bottom edges are included in the vertical
            // edge geometry, with additional horizontal bars.
            addBox(matrix, vertices,
                    x, y, z,
                    x + 1, y + thickness, z + thickness,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x, y + 1 - thickness, z,
                    x + 1, y + 1, z + thickness,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x, y, z + 1 - thickness,
                    x + 1, y + thickness, z + 1,
                    0.35f, 1f, 0.05f, 1f);

            addBox(matrix, vertices,
                    x, y + 1 - thickness, z + 1 - thickness,
                    x + 1, y + 1, z + 1,
                    0.35f, 1f, 0.05f, 1f);
        }

        BUFFER.upload();
        currentDraw = draw;
    }

    private void draw(LevelTranslucentRenderContext context) {

        if (context.oitStage() != null || currentDraw == null) {
            return;
        }

        StagedVertexBuffer.ExecuteInfo info =
                BUFFER.getExecuteInfo(currentDraw);

        if (info == null) {
            return;
        }

        RenderPass renderPass = context.renderPass();

        GpuBufferSlice transforms =
                RenderSystem.getDynamicUniforms().writeTransform(
                        RenderSystem.getModelViewMatrixCopy(),
                        COLOR_MODULATOR,
                        MODEL_OFFSET,
                        TEXTURE_MATRIX
                );

        renderPass.pushDebugGroup(
                () -> "Ominous Vault Finder"
        );

        renderPass.setPipeline(
                RenderSystem.getCompiledPipeline(
                        GREEN_THROUGH_WALLS,
                        renderPass.activeSubpass()
                )
        );

        RenderSystem.bindDefaultUniforms(renderPass);

        renderPass.setUniform("DynamicTransforms", transforms);

        renderPass.setVertexBuffer(
                0,
                info.vertexBuffer().slice()
        );

        renderPass.setIndexBuffer(
                info.indexBuffer(),
                info.indexType()
        );

        renderPass.drawIndexed(
                info.indexCount(),
                1,
                info.firstIndex(),
                info.baseVertex(),
                0
        );

        renderPass.popDebugGroup();
    }

    private static void addBox(
            Matrix4f matrix,
            VertexConsumer vertices,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            float red, float green, float blue, float alpha
    ) {

        // Front face.
        vertex(vertices, matrix, minX, minY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, minY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, maxY, maxZ, red, green, blue, alpha);

        // Back face.
        vertex(vertices, matrix, maxX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, maxY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, minZ, red, green, blue, alpha);

        // Left face.
        vertex(vertices, matrix, minX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, minY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, maxY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, maxY, minZ, red, green, blue, alpha);

        // Right face.
        vertex(vertices, matrix, maxX, minY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, maxZ, red, green, blue, alpha);

        // Top face.
        vertex(vertices, matrix, minX, maxY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, maxY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, maxY, minZ, red, green, blue, alpha);

        // Bottom face.
        vertex(vertices, matrix, minX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, minY, minZ, red, green, blue, alpha);
        vertex(vertices, matrix, maxX, minY, maxZ, red, green, blue, alpha);
        vertex(vertices, matrix, minX, minY, maxZ, red, green, blue, alpha);
    }

    private static void vertex(
            VertexConsumer vertices,
            Matrix4f matrix,
            float x, float y, float z,
            float red, float green, float blue, float alpha
    ) {
        vertices.addVertex(matrix, x, y, z)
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
                                    && state.getValue(
                                            net.minecraft.world.level.block.VaultBlock.OMINOUS
                                    )) {
                                ominousVaults.add(pos.immutable());
                            }
                        }
                    }
                }
            }
        }

        if (!trialSpawners.isEmpty()) {
            VAULTS.addAll(ominousVaults);
        }

        renderPositions = List.copyOf(VAULTS);
    }
}
