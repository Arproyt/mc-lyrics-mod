package dev.voxle.fabric.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import dev.voxle.fabric.Client;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Renders Voxle's procedural custom sky dome and 3D Sky Lyrics inside the world pass. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "render", at = @At("RETURN"))
    private void voxle$renderWorld(
        GraphicsResourceAllocator allocator,
        DeltaTracker deltaTracker,
        boolean renderBlockOutline,
        CameraRenderState cameraState,
        org.joml.Matrix4fc modelViewMatrix,
        GpuBufferSlice fogBuffer,
        Vector4f fogColor,
        boolean renderSky,
        CallbackInfo ci
    ) {
        Client c = Client.get();
        if (c == null) return;
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        c.renderWorld(camera, new Matrix4f(modelViewMatrix),
            new Matrix4f(cameraState.projectionMatrix),
            deltaTracker.getGameTimeDeltaPartialTick(false));
    }
}
