package nl.tiemen.pillarsoffortune;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class MapStore {
    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("pillars-of-fortune-maps.properties");
    }

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file())) {
            properties.load(in);
        } catch (IOException ignored) {
        }
        return properties;
    }

    private static void save(Properties properties) {
        try {
            Files.createDirectories(file().getParent());
            try (OutputStream out = Files.newOutputStream(file())) {
                properties.store(out, "Pillars of Fortune maps");
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not save maps", e);
        }
    }

    static void add(MinecraftServer server, String name, BlockPos origin, int size) {
        Properties properties = load();
        properties.setProperty(name + ".center", encode(origin));
        properties.setProperty(name + ".size", Integer.toString(size));
        properties.setProperty("lastMap", name);
        save(properties);
    }

    static void add(MinecraftServer server, String name, BlockPos pos) {
        add(server, name, pos, 10);
    }

    static List<String> names(MinecraftServer server) {
        Properties properties = load();
        Set<String> result = new TreeSet<>();
        for (String key : properties.stringPropertyNames()) {
            if (key.endsWith(".center")) {
                result.add(key.substring(0, key.length() - 7));
            }
        }
        return new ArrayList<>(result);
    }

    static BlockPos center(MinecraftServer server, String name) {
        String value = load().getProperty(name + ".center");
        return decode(value);
    }

    static String latestName(MinecraftServer server) {
        return load().getProperty("lastMap");
    }

    static int size(MinecraftServer server, String name) {
        try {
            return Integer.parseInt(load().getProperty(name + ".size", "10"));
        } catch (NumberFormatException ignored) {
            return 10;
        }
    }

    static boolean remove(MinecraftServer server, String name) {
        Properties properties = load();
        boolean found = properties.remove(name + ".center") != null;
        properties.remove(name + ".size");
        save(properties);
        return found;
    }

    private static BlockPos decode(String value) {
        if (value == null) return null;
        try {
            String[] parts = value.split(",");
            return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String encode(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}