package dev.coaster;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Station and track tools: click point after point and the rail stretches between them. */
final class BuilderItem extends Item {
    private final boolean station;

    BuilderItem(Item.Properties properties, boolean station) {
        super(properties);
        this.station = station;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var pos = context.getClickedPos().relative(context.getClickedFace());
            place(player, new Vec3(pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5));
        }
        return InteractionResult.SUCCESS;
    }

    /** Click in the air (while flying) to put a point where you are, for hills and loops. */
    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player) place(player, player.position());
        return InteractionResult.SUCCESS;
    }

    private void place(ServerPlayer player, Vec3 point) {
        if (!player.getAbilities().instabuild) {
            say(player, "אפשר לבנות רק במצב Creative");
            return;
        }
        var server = player.level().getServer();
        if (player.level() != server.overworld()) {
            say(player, "אפשר לבנות רק בעולם הרגיל");
            return;
        }
        UUID me = player.getUUID();
        Ride draft = Ride.draft(me, point);
        Ride close = Ride.nearest(point);
        boolean atStation = close != null && point.distanceTo(close.points.get(0)) < 4;
        if (station) {
            if (close != null && close != draft && point.distanceTo(close.points.get(0)) < 8) {
                say(player, "קרוב מדי לתחנה של רכבת אחרת");
                return;
            }
            // only a barely started track is replaced; everything else stays
            Ride ride = draft != null && draft.points.size() < 4 ? draft : Ride.create(me);
            say(player, ride.placeStation(server, point));
        } else if (player.isShiftKeyDown() && atStation && close.built && me.equals(close.owner)) {
            boolean moving = close.state == Ride.State.RUNNING || close.state == Ride.State.FINISHING;
            String problem = moving ? "הרכבת בנסיעה" : close.edit(server);
            say(player, problem == null ? "מצב עריכה" : problem);
        } else if (draft == null) {
            say(player, "קודם הצב תחנה (לעריכת רכבת: Shift + לחיצה ליד התחנה שלה)");
        } else {
            say(player, draft.addPoint(server, point, player.isShiftKeyDown()));
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }
}
