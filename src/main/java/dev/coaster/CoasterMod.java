package dev.coaster;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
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

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    public static final RegistryObject<Block> TRACK = block("track");
    public static final RegistryObject<Block> STATION = block("station");
    private static final RegistryObject<Item> TRACK_ITEM = blockItem("track", TRACK);
    private static final RegistryObject<Item> STATION_ITEM = blockItem("station", STATION);

    private static RegistryObject<Block> block(String name) {
        return BLOCKS.register(name, () -> new Block(BlockBehaviour.Properties.of().setId(BLOCKS.key(name)).strength(0.5f)));
    }

    private static RegistryObject<Item> blockItem(String name, RegistryObject<Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(),
                new Item.Properties().setId(ITEMS.key(name)).useBlockDescriptionPrefix()));
    }

    public CoasterMod(FMLJavaModLoadingContext context) {
        BLOCKS.register(context.getModBusGroup());
        ITEMS.register(context.getModBusGroup());

        BuildCreativeModeTabContentsEvent.BUS.addListener(event -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(KEY);
                event.accept(TRACK_ITEM);
                event.accept(STATION_ITEM);
            }
        });
        RegisterCommandsEvent.BUS.addListener(event -> CoasterCommands.register(event.getDispatcher()));
        ServerStartedEvent.BUS.addListener(event -> Ride.load(event.getServer()));
        ServerStoppingEvent.BUS.addListener(event -> Ride.unload());
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> Ride.tick(event.server()));
    }
}
