package dev.voxle.fabric;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.PixelImage;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the core's premultiplied quads through Minecraft 26.2's Blaze3D {@link RenderPipeline}
 * and {@link GpuDevice} APIs instead of raw OpenGL calls, keeping compatibility with both the
 * OpenGL and experimental Vulkan backends.
 *
 * <p>Render thread only.
 */
final class GlCanvas implements Canvas {
    private static final BlendFunction PREMULTIPLIED = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA);

    private static final RenderPipeline QUAD_NO_DEPTH = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "pipeline/quad_no_depth"))
        .withVertexShader(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "core/quad"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "core/quad"))
        .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(new ColorTargetState(PREMULTIPLIED))
        .withCull(false)
        .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .build();

    private static final RenderPipeline QUAD_DEPTH_TEST = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "pipeline/quad_depth"))
        .withVertexShader(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "core/quad"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "core/quad"))
        .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(new ColorTargetState(PREMULTIPLIED))
        .withCull(false)
        .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .build();

    private static final Vector4f WHITE = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f ZERO = new Vector3f();
    private static final Matrix4f IDENTITY = new Matrix4f();

    private static final class GpuHandle {
        final GpuTexture texture;
        final GpuTextureView view;

        GpuHandle(GpuTexture texture, GpuTextureView view) {
            this.texture = texture;
            this.view = view;
        }

        void close() {
            view.close();
            texture.close();
        }
    }

    private final ByteBufferBuilder vertexScratch = new ByteBufferBuilder(4096);
    private ByteBuffer uploadBuffer = MemoryUtil.memAlloc(1 << 18);
    private Matrix4f transform = new Matrix4f();
    private RenderPipeline activePipeline = QUAD_NO_DEPTH;

    /**
     * Releases disposed textures and prepares pipeline state for a batch of quads.
     * Returns false when the GPU device or main render target is not yet available.
     */
    boolean begin(Matrix4f transform, boolean depthTest) {
        for (PixelImage img; (img = PixelImage.pollDisposed()) != null;) {
            if (img.handle instanceof GpuHandle h) {
                h.close();
                img.handle = null;
            }
        }
        if (Minecraft.getInstance().gameRenderer.mainRenderTarget() == null) return false;
        this.transform = transform;
        this.activePipeline = depthTest ? QUAD_DEPTH_TEST : QUAD_NO_DEPTH;
        return true;
    }

    void end() {
        // RenderPipeline and RenderPass restore state automatically at pass close.
    }

    void close() {
        for (PixelImage img; (img = PixelImage.pollDisposed()) != null;) {
            if (img.handle instanceof GpuHandle h) {
                h.close();
                img.handle = null;
            }
        }
        vertexScratch.close();
        MemoryUtil.memFree(uploadBuffer);
    }

    @Override
    public void quad(PixelImage image, float[] c, float u0, float v0, float u1, float v1, int left, int right) {
        if (image == null || c == null || c.length < 12) return;
        GpuDevice device = RenderSystem.getDevice();
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (target == null || target.getColorTextureView() == null) return;
        GpuHandle handle = upload(device, image);
        if (handle == null) return;

        vertexScratch.clear();
        BufferBuilder b = new BufferBuilder(vertexScratch, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        b.addVertex(transform, c[0], c[1], c[2]).setUv(u0, v0).setColor(left);
        b.addVertex(transform, c[3], c[4], c[5]).setUv(u0, v1).setColor(left);
        b.addVertex(transform, c[6], c[7], c[8]).setUv(u1, v1).setColor(right);
        b.addVertex(transform, c[9], c[10], c[11]).setUv(u1, v0).setColor(right);

        try (MeshData mesh = b.buildOrThrow()) {
            GpuBuffer vertexBuffer = device.createBuffer(
                () -> "voxle:quad_vertex",
                GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                mesh.vertexBuffer()
            );
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(
                mesh.drawState().primitiveTopology()
            );
            GpuBuffer indexBuffer = indices.getBuffer(mesh.drawState().indexCount());
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(
                new Matrix4f(RenderSystem.getModelViewMatrixCopy()),
                WHITE
            );

            CommandEncoder encoder = device.createCommandEncoder();
            try (vertexBuffer; RenderPass pass = encoder.createRenderPass(
                () -> "voxle:quad",
                target.getColorTextureView(),
                Optional.empty(),
                activePipeline == QUAD_DEPTH_TEST ? target.getDepthTextureView() : null,
                OptionalDouble.empty()
            )) {
                pass.setPipeline(activePipeline);
                pass.setUniform("DynamicTransforms", transforms);
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("Sampler0", handle.view,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setVertexBuffer(0, vertexBuffer.slice());
                pass.setIndexBuffer(indexBuffer, indices.type());
                pass.drawIndexed(0, 0, mesh.drawState().indexCount(), 1, 0);
            }
            encoder.submit();
        }
    }

    private GpuHandle upload(GpuDevice device, PixelImage img) {
        if (img.width <= 0 || img.height <= 0 || img.pixels == null || img.pixels.length < img.width * img.height) return null;
        GpuHandle handle = img.handle instanceof GpuHandle h ? h : null;
        if (handle != null && img.uploadedVersion == img.version) return handle;

        boolean recreate = handle == null || img.textureWidth != img.width || img.textureHeight != img.height;
        if (recreate) {
            if (handle != null) handle.close();
            int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
            GpuTexture tex = device.createTexture(
                () -> "voxle:image",
                usage,
                GpuFormat.RGBA8_UNORM,
                img.width,
                img.height,
                1,
                1
            );
            GpuTextureView view = device.createTextureView(tex);
            handle = new GpuHandle(tex, view);
            img.handle = handle;
            img.textureWidth = img.width;
            img.textureHeight = img.height;
        }

        CommandEncoder encoder = device.createCommandEncoder();
        for (int[] rect : img.changes()) {
            int rx = Math.max(0, Math.min(img.width, rect[0]));
            int ry = Math.max(0, Math.min(img.height, rect[1]));
            int rw = Math.max(0, Math.min(img.width - rx, rect[2]));
            int rh = Math.max(0, Math.min(img.height - ry, rect[3]));
            if (rw <= 0 || rh <= 0) continue;
            int bytesNeeded = rw * rh * 4;
            if (uploadBuffer.capacity() < bytesNeeded) {
                uploadBuffer = MemoryUtil.memRealloc(uploadBuffer, bytesNeeded);
            }
            uploadBuffer.clear();
            // PixelImage stores premultiplied ARGB ints; convert to tightly packed RGBA8 bytes.
            for (int row = 0; row < rh; row++) {
                int srcOff = (ry + row) * img.width + rx;
                for (int col = 0; col < rw; col++) {
                    int argb = img.pixels[srcOff + col];
                    uploadBuffer.put((byte) ((argb >> 16) & 0xFF));
                    uploadBuffer.put((byte) ((argb >> 8) & 0xFF));
                    uploadBuffer.put((byte) (argb & 0xFF));
                    uploadBuffer.put((byte) ((argb >> 24) & 0xFF));
                }
            }
            uploadBuffer.flip();
            encoder.writeToTexture(handle.texture, uploadBuffer, 0, 0, rx, ry, rw, rh);
        }
        encoder.submit();
        img.uploadedVersion = img.version;
        return handle;
    }
}
