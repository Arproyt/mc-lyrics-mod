package dev.voxle.fabric;

import dev.voxle.core.util.Log;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entry point for Voxle on Fabric (Minecraft 26.2). */
public final class VoxleFabric implements ClientModInitializer {
    public static final String ID = "voxle";
    public static final Logger LOGGER = LoggerFactory.getLogger(ID);

    @Override
    public void onInitializeClient() {
        Log.setSink((error, message, cause) -> {
            if (error) LOGGER.warn(message, cause);
            else LOGGER.info(message);
        });
        Keys.register();
        Client.init();
    }
}
