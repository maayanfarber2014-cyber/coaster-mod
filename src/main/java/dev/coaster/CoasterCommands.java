package dev.coaster;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.Vec3;

final class CoasterCommands {
    private interface Action {
        String run(CommandContext<CommandSourceStack> ctx, ServerPlayer player, Ride ride) throws CommandSyntaxException;
    }

    private enum Role { ANYONE, OPERATOR, OPERATOR_WITH_KEY, OWNER }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("coaster")
            .then(Commands.literal("station")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(c -> run(c, Role.ANYONE, (ctx, player, ride) -> {
                    if (ride.owner != null && !ride.owner.equals(player.getUUID())) return "רק בעל המתקן";
                    if (ride.state == Ride.State.RUNNING || ride.state == Ride.State.FINISHING) return "הרכבת בנסיעה";
                    ride.owner = player.getUUID();
                    ride.setStation(ctx.getSource().getLevel(), player.position(),
                            new Vec3(player.getDirection().getStepX(), 0, player.getDirection().getStepZ()));
                    return null;
                })))
            .then(Commands.literal("operator")
                .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player())
                    .executes(c -> run(c, Role.OWNER, (ctx, player, ride) -> {
                        ride.operators.add(EntityArgument.getPlayer(ctx, "player").getUUID());
                        ride.save();
                        return null;
                    }))))
                .then(Commands.literal("remove").then(Commands.argument("player", EntityArgument.player())
                    .executes(c -> run(c, Role.OWNER, (ctx, player, ride) -> {
                        ride.operators.remove(EntityArgument.getPlayer(ctx, "player").getUUID());
                        ride.save();
                        return null;
                    })))))
            .then(Commands.literal("max").then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                .executes(c -> run(c, Role.OWNER, (ctx, player, ride) -> {
                    ride.maxRiders = IntegerArgumentType.getInteger(ctx, "count");
                    ride.save();
                    return null;
                }))))
            .then(Commands.literal("laps").then(Commands.argument("count", IntegerArgumentType.integer(1, 100))
                .executes(c -> run(c, Role.OPERATOR_WITH_KEY, (ctx, player, ride) -> {
                    if (ride.state != Ride.State.READY) return "אפשר לשנות רק במצב READY";
                    ride.targetLaps = IntegerArgumentType.getInteger(ctx, "count");
                    ride.save();
                    return null;
                }))))
            .then(Commands.literal("start").executes(c -> run(c, Role.OPERATOR_WITH_KEY,
                (ctx, player, ride) -> ride.start(ctx.getSource().getServer()))))
            .then(Commands.literal("stop").executes(c -> run(c, Role.OPERATOR_WITH_KEY, (ctx, player, ride) -> {
                if (ride.state == Ride.State.EMERGENCY) return "מצב חירום פעיל";
                ride.stop();
                return null;
            })))
            .then(Commands.literal("estop").executes(c -> run(c, Role.OPERATOR, (ctx, player, ride) -> {
                ride.emergency("הופעלה עצירת חירום");
                return null;
            })))
            .then(Commands.literal("reset").executes(c -> run(c, Role.OPERATOR_WITH_KEY,
                (ctx, player, ride) -> ride.reset(ctx.getSource().getServer()))))
            .then(Commands.literal("test").executes(c -> run(c, Role.OPERATOR,
                (ctx, player, ride) -> ride.check(ctx.getSource().getServer()))))
            .then(Commands.literal("maintenance").executes(c -> run(c, Role.OPERATOR_WITH_KEY, (ctx, player, ride) -> {
                if (ride.state == Ride.State.MAINTENANCE) ride.state = Ride.State.READY;
                else if (ride.state == Ride.State.READY) ride.state = Ride.State.MAINTENANCE;
                else return "קודם בצע reset";
                ride.save();
                return null;
            })))
            .then(Commands.literal("status").executes(c -> status(c.getSource()))));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Role role, Action action) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Ride ride = Ride.current;

        boolean isOwner = player.getUUID().equals(ride.owner);
        boolean isOperator = isOwner || ride.operators.contains(player.getUUID());
        String problem = null;
        if (role == Role.OWNER && !isOwner) problem = "רק בעל המתקן";
        else if (role != Role.ANYONE && !isOperator) problem = "אין לך הרשאת הפעלה";
        else if (role == Role.OPERATOR_WITH_KEY && !player.getMainHandItem().is(CoasterMod.KEY.get())) problem = "צריך להחזיק את מפתח המתקן";
        if (problem == null) problem = action.run(ctx, player, ride);

        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("בוצע. מצב: " + ride.state), false);
        return 1;
    }

    private static int status(CommandSourceStack source) {
        Ride ride = Ride.current;
        StringBuilder text = new StringBuilder("=== לוח בקרה ===\nמצב: " + ride.state
                + "\nהקפות: " + ride.doneLaps + "/" + ride.targetLaps);
        ServerLevel level = ride.station == null ? null : ride.level(source.getServer());
        if (level == null) {
            text.append("\nלא הוגדרה תחנה");
        } else {
            boolean atStation = ride.state == Ride.State.READY || ride.state == Ride.State.MAINTENANCE;
            List<AbstractMinecart> carts = atStation ? ride.nearby(level) : ride.carts(level);
            int riders = Ride.riders(carts);
            int capacity = Math.min(carts.size(), ride.maxRiders);
            text.append("\nקרונות: ").append(carts.size())
                .append("\nנוסעים: ").append(riders).append("/").append(capacity)
                .append("\nפנויים: ").append(Math.max(0, capacity - riders));
            if (!carts.isEmpty()) {
                Vec3 p = carts.get(0).position();
                text.append("\nמיקום: ").append((int) p.x).append(" ").append((int) p.y).append(" ").append((int) p.z)
                    .append(p.distanceTo(ride.station) <= 10 ? " (בתחנה)" : " (במסלול)");
            }
        }
        if (!ride.fault.isEmpty()) text.append("\nתקלה: ").append(ride.fault);
        source.sendSuccess(() -> Component.literal(text.toString()), false);
        return 1;
    }
}
