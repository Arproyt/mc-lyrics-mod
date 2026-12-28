package dev.voxle.fabric.mixin;

import dev.voxle.fabric.Client;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps vanilla Minecraft music silent while Voxle is actively playing. */
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void voxle$silenceVanillaMusic(CallbackInfo ci) {
        Client c = Client.get();
        if (c != null && c.silencesGameMusic()) {
            ci.cancel();
        }
    }
}
