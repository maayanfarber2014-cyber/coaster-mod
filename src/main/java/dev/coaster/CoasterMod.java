package dev.coaster;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(CoasterMod.ID)
public final class CoasterMod {
    public static final String ID = "coaster";

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> KEY = ITEMS.register("key",
            () -> new Item(new Item.Properties().setId(ITEMS.key("key")).stacksTo(1)));

    public CoasterMod(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());

        BuildCreativeModeTabContentsEvent.BUS.addListener(event -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(KEY);
        });
        RegisterCommandsEvent.BUS.addListener(event -> CoasterCommands.register(event.getDispatcher()));
        ServerStartedEvent.BUS.addListener(event -> Ride.load(event.getServer()));
        ServerStoppingEvent.BUS.addListener(event -> Ride.unload());
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> Ride.tick(event.server()));
    }
}
