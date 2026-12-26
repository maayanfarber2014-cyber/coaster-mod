package dev.coaster;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A key always belongs to whoever carries it. Permissions follow the player, never the key. */
final class Keys {
    private static int ticks;

    static void tick(MinecraftServer server) {
        if (++ticks % 10 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Component name = Component.literal("המפתח של " + player.getName().getString());
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.is(CoasterMod.KEY.get()) && !name.equals(stack.get(DataComponents.CUSTOM_NAME))) {
                    stack.set(DataComponents.CUSTOM_NAME, name);
                }
            }
        }
    }
}
