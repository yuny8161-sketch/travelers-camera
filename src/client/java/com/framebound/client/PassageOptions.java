package com.framebound.client;

import com.framebound.world.Passage.Effect;
import static com.framebound.world.Passage.PLAYABLE;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class PassageOptions {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("framebound-travel.properties");
    private static final LinkedHashSet<UUID> visited = new LinkedHashSet<>();
    private static final List<String> modes = new ArrayList<>(List.of("AUTO","RANDOM","OFF"));
    public static String mode = "AUTO";
    private static boolean album = true;
    public static boolean quick = true;
    public static boolean reverse = true;

    static {
        for (Effect effect : PLAYABLE) modes.add(effect.name());
        if (Files.isRegularFile(FILE)) {
            Properties p = new Properties();
            try (var input = Files.newInputStream(FILE)) {
                p.load(input);
                if (modes.contains(p.getProperty("mode","AUTO"))) mode = p.getProperty("mode","AUTO");
                album = Boolean.parseBoolean(p.getProperty("album","true"));
                quick = Boolean.parseBoolean(p.getProperty("quick","true"));
                reverse = Boolean.parseBoolean(p.getProperty("reverse","true"));
                for (String id : p.getProperty("visited","").split(",")) {
                    if (!id.isBlank() && visited.size() < 256) visited.add(UUID.fromString(id));
                }
            } catch (IOException | IllegalArgumentException e) {
                LoggerFactory.getLogger("framebound").warn("Cannot read travel settings",e);
            }
        }
    }

    public static boolean albumEnabled() { return album && !"OFF".equals(mode); }

    public static void toggleAlbum() {
        album = !albumEnabled();
        if (album && mode.equals("OFF")) mode = "AUTO";
        save();
    }

    public static void cycle(int step) {
        mode = modes.get(Math.floorMod(modes.indexOf(mode)+step,modes.size()));
        if (!mode.equals("OFF")) album = true;
    }

    static Effect choose(Effect auto) {
        return switch (mode) {
            case "AUTO", "OFF", "FLIGHT" -> auto;
            case "RANDOM" -> PLAYABLE.get(ThreadLocalRandom.current().nextInt(PLAYABLE.size()));
            default -> Effect.valueOf(mode);
        };
    }

    static boolean revisit(UUID photo) { return quick && visited.contains(photo); }

    static void mark(UUID photo) {
        if (photo == null || !visited.add(photo)) return;
        if (visited.size() > 256) visited.remove(visited.iterator().next());
        save();
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty("mode", mode);
        p.setProperty("album", Boolean.toString(album));
        p.setProperty("quick", Boolean.toString(quick));
        p.setProperty("reverse", Boolean.toString(reverse));
        p.setProperty("visited", String.join(",",visited.stream().map(UUID::toString).toList()));
        try (var out = Files.newOutputStream(FILE)) {
            p.store(out,"Framebound");
        } catch (IOException e) {
            LoggerFactory.getLogger("framebound").warn("Cannot save travel settings",e);
        }
    }
}
