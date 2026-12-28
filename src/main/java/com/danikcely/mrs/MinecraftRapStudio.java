package com.danikcely.mrs;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MinecraftRapStudio implements ModInitializer {
    public static final String MOD_ID = "mrs";
    public static final Logger LOGGER = LoggerFactory.getLogger("Minecraft Rap Studio");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        LOGGER.info("Minecraft Rap Studio foundation loaded.");
    }
}
