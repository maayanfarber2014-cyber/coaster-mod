package dev.coaster;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Game money only: a wallet and a Rav-Kav card per player. */
final class Money {
    static final int RIDE_PRICE = 30, FARE = 8, GIFT = 300, LOAD = 50;
    static final Properties DATA = new Properties();
    private static Path file;

    static void load(MinecraftServer server) {
        DATA.clear();
        file = server.getWorldPath(LevelResource.ROOT).resolve("megamotion-money.properties");
        if (!Files.exists(file)) return;
        try (Reader in = Files.newBufferedReader(file)) {
            DATA.load(in);
        } catch (IOException e) {
            file = null; // never overwrite a file that could not be read
        }
    }

    static void save() {
        if (file == null) return;
        try (Writer out = Files.newBufferedWriter(file)) {
            DATA.store(out, "megamotion");
        } catch (IOException e) {
            System.err.println("MEGAMOTION: money not saved");
        }
    }

    private static int get(UUID id, String what) {
        return Integer.parseInt(DATA.getProperty(id + "." + what, "0"));
    }

    private static void add(UUID id, String what, int amount) {
        DATA.setProperty(id + "." + what, Integer.toString(get(id, what) + amount));
        save();
    }

    static void gift(ServerPlayer player) {
        String key = player.getUUID() + ".day", today = LocalDate.now().toString();
        if (today.equals(DATA.getProperty(key))) return;
        DATA.setProperty(key, today);
        add(player.getUUID(), "cash", GIFT);
        say(player, "מתנה יומית: " + GIFT + " ₪");
    }

    static void show(ServerPlayer player) {
        say(player, "ארנק: " + get(player.getUUID(), "cash") + " ₪ | רב-קו: " + get(player.getUUID(), "card") + " ₪");
    }

    static void loadCard(ServerPlayer player) {
        if (get(player.getUUID(), "cash") < LOAD) {
            say(player, "אין מספיק כסף בארנק");
            return;
        }
        add(player.getUUID(), "cash", -LOAD);
        add(player.getUUID(), "card", LOAD);
        show(player);
    }

    static boolean spend(UUID id, int price) {
        if (get(id, "cash") < price) return false;
        add(id, "cash", -price);
        return true;
    }

    /** Takes the price and gives it to whoever built the ride. */
    static boolean pay(ServerPlayer player, UUID owner, boolean transit) {
        if (player.getUUID().equals(owner)) return true;
        String what = transit ? "card" : "cash";
        int price = transit ? FARE : RIDE_PRICE;
        if (get(player.getUUID(), what) < price) {
            say(player, transit ? "אין מספיק ברב-קו" : "אין מספיק כסף. מחיר: " + price + " ₪");
            return false;
        }
        add(player.getUUID(), what, -price);
        if (owner != null) add(owner, "cash", price);
        say(player, "שילמת " + price + " ₪");
        return true;
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }
}
