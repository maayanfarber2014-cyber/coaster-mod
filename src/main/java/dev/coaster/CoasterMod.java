package dev.coaster;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final RegistryObject<Item> KEY = ITEMS.register("key",
            () -> new KeyItem(new Item.Properties().setId(ITEMS.key("key")).stacksTo(1)));
    public static final RegistryObject<Item> ICON = ITEMS.register("icon",
            () -> new Item(new Item.Properties().setId(ITEMS.key("icon"))));
    public static final RegistryObject<Item> STATION = ITEMS.register("station",
            () -> new BuilderItem(new Item.Properties().setId(ITEMS.key("station")).stacksTo(1), true));
    public static final RegistryObject<Item> TRACK = ITEMS.register("track",
            () -> new BuilderItem(new Item.Properties().setId(ITEMS.key("track")).stacksTo(1), false));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.coaster"))
            .icon(() -> new ItemStack(ICON.get()))
            .displayItems((parameters, output) -> {
                output.accept(STATION.get());
                output.accept(TRACK.get());
                output.accept(KEY.get());
            })
            .build());

    public CoasterMod(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        TABS.register(context.getModBusGroup());
        RegisterCommandsEvent.BUS.addListener(event -> CoasterCommands.register(event.getDispatcher()));
        ServerStartedEvent.BUS.addListener(event -> Ride.load(event.getServer()));
        ServerStoppingEvent.BUS.addListener(event -> Ride.unload());
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> {
            Ride.tick(event.server());
            Keys.tick(event.server());
        });
    }
}
