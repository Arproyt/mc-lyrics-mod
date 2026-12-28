package dev.voxle.fabric.mixin;

import dev.voxle.fabric.Client;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips vanilla HUD layers on demand and draws Voxle's overlay cards and visualizer. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void voxle$hideHud(DeltaTracker deltaTracker, boolean tick, boolean demo, CallbackInfo ci) {
        Client c = Client.get();
        if (c != null && c.hidesHud()) {
            c.renderHud();
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void voxle$renderHud(DeltaTracker deltaTracker, boolean tick, boolean demo, CallbackInfo ci) {
        Client c = Client.get();
        if (c != null && !c.hidesHud()) {
            c.renderHud();
        }
    }

}
