package dev.voxle.fabric.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import dev.voxle.fabric.Client;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Renders Voxle's procedural custom sky dome and 3D Sky Lyrics inside the world pass. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void voxle$renderWorld(
        GraphicsResourceAllocator allocator,
        DeltaTracker deltaTracker,
        boolean renderBlockOutline,
        Camera camera,
        Matrix4f modelViewMatrix,
        Matrix4f projectionMatrix,
        GpuBufferSlice fogBuffer,
        Vector4f fogColor,
        boolean renderSky,
        CallbackInfo ci
    ) {
        Client c = Client.get();
        if (c == null) return;
        // Sky dome must run before terrain (in the sky pass), not at renderLevel RETURN.
        // Call c.renderSky(modelViewMatrix) from the verified 26.2 sky pass hook and c.tintFog(...) from fog setup.
        c.renderWorld(camera, modelViewMatrix, projectionMatrix, deltaTracker.getGameTimeDeltaPartialTick(false));
    }
}
