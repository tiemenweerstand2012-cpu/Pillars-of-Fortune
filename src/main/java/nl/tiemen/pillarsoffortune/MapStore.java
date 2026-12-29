package nl.tiemen.pillarsoffortune;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class MapStore {
    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("pillars-of-fortune-maps.properties"); }
    private static Properties load() {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file())) { p.load(in); } catch (IOException ignored) {}
        return p;
    }
    private static void save(Properties p) {
        try { Files.createDirectories(file().getParent()); try (OutputStream out = Files.newOutputStream(file())) { p.store(out, "Pillars of Fortune maps"); } }
        catch (IOException e) { throw new RuntimeException("Could not save maps", e); }
    }
    static void add(MinecraftServer server, String name, BlockPos pos) {
        Properties p = load(); p.setProperty(name + ".center", encode(pos)); save(p);
    }
    static void setSpawn(MinecraftServer server, String name, BlockPos pos) {
        Properties p = load();
        if (!p.containsKey(name + ".center")) p.setProperty(name + ".center", encode(pos));
        p.setProperty(name + ".spawn", encode(pos)); save(p);
    }
    static List<String> names(MinecraftServer server) {
        Properties p = load(); Set<String> result = new TreeSet<>();
        for (String k : p.stringPropertyNames()) if (k.endsWith(".center")) result.add(k.substring(0, k.length() - 7));
        return new ArrayList<>(result);
    }
    static BlockPos spawn(MinecraftServer server, String name) {
        String s = load().getProperty(name + ".spawn");
        if (s == null) return null;
        try { String[] a = s.split(","); return new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])); }
        catch (RuntimeException e) { return null; }
    }
    static boolean remove(MinecraftServer server, String name) {
        Properties p = load(); boolean found = p.remove(name + ".center") != null; p.remove(name + ".spawn"); save(p); return found;
    }
    private static String encode(BlockPos p) { return p.getX() + "," + p.getY() + "," + p.getZ(); }
}