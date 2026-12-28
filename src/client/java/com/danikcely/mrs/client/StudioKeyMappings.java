package com.danikcely.mrs.client;

import com.danikcely.mrs.MinecraftRapStudio;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

public final class StudioKeyMappings {
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(MinecraftRapStudio.id("studio"));

    private static final KeyMapping OPEN_STUDIO = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.mrs.open_studio", InputConstants.Type.KEYBOARD,
                    InputConstants.KEY_O, CATEGORY)
    );

    private StudioKeyMappings() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_STUDIO.consumeClick()) {
                client.gui.setScreen(new StudioScreen());
            }
        });
    }
}
