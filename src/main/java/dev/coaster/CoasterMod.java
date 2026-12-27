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

    public static final RegistryObject<Item> ATTRACTION = ITEMS.register("attraction",
            () -> new ParkItem(new Item.Properties().setId(ITEMS.key("attraction")).stacksTo(1)));
    public static final RegistryObject<Item> RAVKAV = ITEMS.register("ravkav",
            () -> new CardItem(new Item.Properties().setId(ITEMS.key("ravkav")).stacksTo(1)));

    public static final RegistryObject<Item> SWITCH = ITEMS.register("switch",
            () -> new Tools(new Item.Properties().setId(ITEMS.key("switch")).stacksTo(1), false));
    public static final RegistryObject<Item> CAR = ITEMS.register("car",
            () -> new Tools(new Item.Properties().setId(ITEMS.key("car")).stacksTo(1), true));

    public static final RegistryObject<Item> LOOP = ITEMS.register("loop",
            () -> new LoopItem(new Item.Properties().setId(ITEMS.key("loop")).stacksTo(1)));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.coaster"))
            .icon(() -> new ItemStack(ICON.get()))
            .displayItems((parameters, output) -> {
                output.accept(STATION.get());
                output.accept(TRACK.get());
                output.accept(KEY.get());
                output.accept(ATTRACTION.get());
                output.accept(RAVKAV.get());
                output.accept(SWITCH.get());
                output.accept(LOOP.get());
                output.accept(CAR.get());
            })
            .build());

    public CoasterMod(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        TABS.register(context.getModBusGroup());
        Controls.register();
        RegisterCommandsEvent.BUS.addListener(event -> CoasterCommands.register(event.getDispatcher()));
        ServerStartedEvent.BUS.addListener(event -> {
            Ride.load(event.getServer());
            Park.load(event.getServer());
            Money.load(event.getServer());
        });
        ServerStoppingEvent.BUS.addListener(event -> Ride.unload());
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> {
            Ride.tick(event.server());
            Keys.tick(event.server());
            Park.tick(event.server());
            Cars.tick(event.server());
            if (event.server().getTickCount() % 100 == 0) event.server().getPlayerList().getPlayers().forEach(Money::gift);
        });
    }
}
