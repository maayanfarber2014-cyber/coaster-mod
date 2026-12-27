package dev.coaster;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

final class ScreenOpener {
    static void open(Screen screen) {
        Minecraft.getInstance().gui.setScreen(screen);
    }
}
