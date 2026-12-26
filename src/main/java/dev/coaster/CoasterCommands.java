package dev.coaster;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

final class CoasterCommands {
    private interface Action {
        String run(CommandContext<CommandSourceStack> ctx, ServerPlayer player, Ride ride) throws CommandSyntaxException;
    }

    /** SETUP: game operator and ride owner. KEY: ride operator holding the current key. */
    private enum Role { SETUP, OPERATOR, KEY }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("coaster");

        root.then(action("station", Role.SETUP, (c, p, r) -> {
            if (moving(r)) return "הרכבת בנסיעה";
            r.remove(c.getSource().getServer());
            r.points.clear();
            r.points.add(p.position());
            r.save();
            return null;
        }));
        root.then(action("point", Role.SETUP, (c, p, r) -> {
            if (r.points.isEmpty()) return "קודם station";
            if (r.built) return "קודם clear";
            r.points.add(p.position());
            r.save();
            return null;
        }));
        root.then(action("undo", Role.SETUP, (c, p, r) -> {
            if (r.built || r.points.size() < 2) return "אין מה לבטל (אחרי build צריך clear)";
            r.points.remove(r.points.size() - 1);
            r.save();
            return null;
        }));
        root.then(action("build", Role.SETUP, (c, p, r) -> moving(r) ? "הרכבת בנסיעה" : r.build(c.getSource().getServer())));
        root.then(action("clear", Role.SETUP, (c, p, r) -> {
            if (moving(r)) return "הרכבת בנסיעה";
            r.remove(c.getSource().getServer());
            return null;
        }));
        root.then(action("scan", Role.SETUP, (c, p, r) -> moving(r) ? "הרכבת בנסיעה" : r.scan(c.getSource().getServer(),
                p.position(), new Vec3(p.getDirection().getStepX(), 0, p.getDirection().getStepZ()))));
        root.then(action("demo", Role.SETUP, (c, p, r) -> {
            if (moving(r)) return "הרכבת בנסיעה";
            Vec3 forward = new Vec3(p.getDirection().getStepX(), 0, p.getDirection().getStepZ());
            r.demo(p.position().add(0, 1, 0), forward);
            return r.build(c.getSource().getServer());
        }));
        root.then(number("cars", 1, 16, Role.SETUP, (c, p, r) -> {
            if (r.built) return "קודם clear";
            r.cars = IntegerArgumentType.getInteger(c, "n");
            r.save();
            return null;
        }));
        root.then(number("max", 1, 16, Role.SETUP, (c, p, r) -> {
            r.maxRiders = IntegerArgumentType.getInteger(c, "n");
            r.save();
            return null;
        }));
        root.then(number("laps", 1, 100, Role.KEY, (c, p, r) -> {
            if (r.state != Ride.State.READY) return "אפשר לשנות רק במצב READY";
            r.targetLaps = IntegerArgumentType.getInteger(c, "n");
            r.doneLaps = 0;
            r.save();
            return null;
        }));
        root.then(action("start", Role.KEY, (c, p, r) -> r.start(c.getSource().getServer())));
        root.then(action("stop", Role.KEY, (c, p, r) -> {
            if (r.state == Ride.State.EMERGENCY) return "מצב חירום פעיל";
            r.stop();
            return null;
        }));
        root.then(action("estop", Role.OPERATOR, (c, p, r) -> {
            r.emergency("הופעלה עצירת חירום");
            return null;
        }));
        root.then(action("reset", Role.KEY, (c, p, r) -> r.reset(c.getSource().getServer())));
        root.then(action("test", Role.OPERATOR, (c, p, r) -> r.check(c.getSource().getServer())));
        root.then(action("maintenance", Role.KEY, (c, p, r) -> {
            if (r.state == Ride.State.MAINTENANCE) r.state = Ride.State.READY;
            else if (r.state == Ride.State.READY) r.state = Ride.State.MAINTENANCE;
            else return "קודם reset";
            r.save();
            return null;
        }));
        root.then(action("key", Role.OPERATOR, (c, p, r) -> {
            ItemStack key = new ItemStack(CoasterMod.KEY.get());
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            tag.putInt("code", r.keyCode);
            key.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            p.getInventory().add(key);
            return null;
        }));
        root.then(action("newkey", Role.SETUP, (c, p, r) -> {
            r.keyCode++; // every older key stops working
            r.save();
            return null;
        }));
        root.then(Commands.literal("operator")
            .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player())
                .executes(c -> run(c, Role.SETUP, (ctx, p, r) -> {
                    r.operators.add(EntityArgument.getPlayer(ctx, "player").getUUID());
                    r.save();
                    return null;
                }))))
            .then(Commands.literal("remove").then(Commands.argument("player", EntityArgument.player())
                .executes(c -> run(c, Role.SETUP, (ctx, p, r) -> {
                    r.operators.remove(EntityArgument.getPlayer(ctx, "player").getUUID());
                    r.save();
                    return null;
                })))));
        root.then(Commands.literal("panel").executes(c -> panel(c.getSource())));
        root.then(Commands.literal("status").executes(c -> panel(c.getSource())));
        dispatcher.register(root);
    }

    private static boolean moving(Ride r) {
        return r.state == Ride.State.RUNNING || r.state == Ride.State.FINISHING;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String name, Role role, Action action) {
        return Commands.literal(name).executes(c -> run(c, role, action));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> number(String name, int min, int max, Role role, Action action) {
        return Commands.literal(name).then(Commands.argument("n", IntegerArgumentType.integer(min, max))
                .executes(c -> run(c, role, action)));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Role role, Action action) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Ride ride = Ride.current;
        boolean gameMaster = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source);
        if (ride.owner == null && gameMaster) ride.owner = player.getUUID();
        boolean isOwner = player.getUUID().equals(ride.owner);
        String problem = null;
        if (role == Role.SETUP && !(isOwner && gameMaster)) problem = "רק בעל המתקן";
        else if (!isOwner && !ride.operators.contains(player.getUUID())) problem = "אין לך הרשאה";
        else if (role == Role.KEY && !hasKey(player.getMainHandItem(), ride)) problem = "צריך להחזיק מפתח תקף (/coaster key)";
        if (problem == null) problem = action.run(ctx, player, ride);
        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("בוצע. מצב: " + ride.state), false);
        return 1;
    }

    private static boolean hasKey(ItemStack stack, Ride ride) {
        if (!stack.is(CoasterMod.KEY.get())) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getIntOr("code", 0) == ride.keyCode;
    }

    private static int panel(CommandSourceStack source) {
        Ride r = Ride.current;
        StringBuilder text = new StringBuilder("=== לוח בקרה: רכבת ההרים ===\nמצב: " + r.state
                + "\nהקפות: " + r.doneLaps + "/" + r.targetLaps);
        if (!r.built) {
            text.append("\nהמסלול לא נבנה. נקודות: ").append(r.points.size());
        } else {
            int riders = r.riders(source.getServer().overworld());
            int capacity = Math.min(r.cars, r.maxRiders);
            text.append("\nמיקום: ").append(r.track.zone(r.distance))
                .append("\nמהירות: ").append((int) (r.speed * 72)).append(" קמ\"ש")
                .append("\nבתחנה: ").append(r.distance < 0.5 ? "כן" : "לא")
                .append("\nמוכן: ").append(r.check(source.getServer()) == null ? "כן" : "לא")
                .append("\nנוסעים: ").append(riders).append("/").append(capacity)
                .append("\nפנויים: ").append(Math.max(0, capacity - riders));
        }
        if (!r.fault.isEmpty()) text.append("\nתקלה: ").append(r.fault);
        MutableComponent message = Component.literal(text + "\n");
        message.append(button("START", "start", ChatFormatting.GREEN)).append(button("STOP", "stop", ChatFormatting.YELLOW))
               .append(button("RESET", "reset", ChatFormatting.AQUA)).append(button("EMERGENCY", "estop", ChatFormatting.RED))
               .append(button("TEST", "test", ChatFormatting.WHITE)).append("\nהקפות: ");
        for (int i = 1; i <= 5; i++) message.append(button(Integer.toString(i), "laps " + i, ChatFormatting.GOLD));
        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static Component button(String label, String command, ChatFormatting color) {
        return Component.literal("[" + label + "] ").withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent.RunCommand("/coaster " + command)));
    }
}
