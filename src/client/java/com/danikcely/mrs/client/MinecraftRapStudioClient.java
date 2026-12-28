package com.danikcely.mrs.client;

import com.danikcely.mrs.MinecraftRapStudio;
import net.fabricmc.api.ClientModInitializer;

public final class MinecraftRapStudioClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        StudioKeyMappings.register();
        MinecraftRapStudio.LOGGER.info("MRS client systems initialized.");
    }
}
