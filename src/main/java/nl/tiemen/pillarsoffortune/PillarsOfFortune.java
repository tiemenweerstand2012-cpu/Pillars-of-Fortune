package nl.tiemen.pillarsoffortune;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.*;

public final class PillarsOfFortune implements ModInitializer {
    private static final String MOD = "pillars_of_fortune";
    private static final String OBJECTIVE = "pof_points";
    private static final Random RANDOM = new Random();
    private static final Map<UUID, Integer> spawnCountdown = new HashMap<>();
    private static final Set<UUID> alive = new HashSet<>();
    private static int intervalSeconds = 30;
    private static int ticksUntilDrop = 600;
    private static boolean running = false;
    private static boolean randomMaps = true;

    @Override public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("play")
                .requires(s -> s.hasPermissionLevel(2))
                .executes(ctx -> start(ctx.getSource())));
            dispatcher.register(CommandManager.literal("points").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrThrow();
                var objective = objective(ctx.getSource().getServer());
                int score = ctx.getSource().getServer().getScoreboard().getOrCreateScore(p, objective).getScore();
                ctx.getSource().sendFeedback(() -> Text.literal("Jouw Pillars of Fortune-punten: " + score), false);
                return 1;
            }));
            dispatcher.register(CommandManager.literal("settings")
                .requires(s -> s.hasPermissionLevel(2))
                .then(CommandManager.literal("interval").then(CommandManager.argument("seconden", IntegerArgumentType.integer(5, 600))
                    .executes(ctx -> {
                        intervalSeconds = IntegerArgumentType.getInteger(ctx, "seconden");
                        ticksUntilDrop = intervalSeconds * 20;
                        ctx.getSource().sendFeedback(() -> Text.literal("Item-interval ingesteld op " + intervalSeconds + " seconden."), true);
                        return 1;
                    })))
                .then(CommandManager.literal("randommaps").then(CommandManager.argument("aan", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                    .executes(ctx -> {
                        randomMaps = com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx, "aan");
                        ctx.getSource().sendFeedback(() -> Text.literal("Map-randomizer: " + (randomMaps ? "aan" : "uit")), true);
                        return 1;
                    }))));
            dispatcher.register(CommandManager.literal("create")
                .requires(s -> s.hasPermissionLevel(2))
                .then(CommandManager.literal("add").then(CommandManager.argument("naam", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(ctx -> {
                        String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "naam");
                        MapStore.add(ctx.getSource().getServer(), name, ctx.getSource().getPlayerOrThrow().getBlockPos());
                        ctx.getSource().sendFeedback(() -> Text.literal("Map '" + name + "' aangemaakt op je huidige positie."), false);
                        return 1;
                    })))
                .then(CommandManager.literal("spawn").then(CommandManager.argument("naam", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(ctx -> {
                        String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "naam");
                        MapStore.setSpawn(ctx.getSource().getServer(), name, ctx.getSource().getPlayerOrThrow().getBlockPos());
                        ctx.getSource().sendFeedback(() -> Text.literal("Spawnpositie opgeslagen voor map '" + name + "'."), false);
                        return 1;
                    })))
                .then(CommandManager.literal("list").executes(ctx -> {
                    ctx.getSource().sendFeedback(() -> Text.literal("Opgeslagen maps: " + String.join(", ", MapStore.names(ctx.getSource().getServer()))), false);
                    return 1;
                }))
                .then(CommandManager.literal("delete").then(CommandManager.argument("naam", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(ctx -> {
                        String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "naam");
                        boolean removed = MapStore.remove(ctx.getSource().getServer(), name);
                        ctx.getSource().sendFeedback(() -> Text.literal(removed ? "Map verwijderd." : "Map niet gevonden."), false);
                        return 1;
                    }))));
            dispatcher.register(CommandManager.literal("stopgame").requires(s -> s.hasPermissionLevel(2)).executes(ctx -> {
                running = false; alive.clear();
                ctx.getSource().getServer().getPlayerManager().broadcast(Text.literal("Pillars of Fortune is gestopt."), false);
                return 1;
            }));
        });
        ServerTickEvents.END_SERVER_TICK.register(PillarsOfFortune::tick);
    }

    private static ScoreboardObjective objective(MinecraftServer server) {
        Scoreboard board = server.getScoreboard();
        ScoreboardObjective obj = board.getNullableObjective(OBJECTIVE);
        if (obj == null) obj = board.addObjective(OBJECTIVE, ScoreboardCriterion.DUMMY, Text.literal("PoF punten"), ScoreboardCriterion.RenderType.INTEGER, false, null);
        return obj;
    }

    private static int start(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var server = source.getServer();
        var players = server.getPlayerManager().getPlayerList();
        if (players.size() < 2) {
            source.sendError(Text.literal("Er zijn minstens 2 spelers nodig."));
            return 0;
        }
        var maps = MapStore.names(server);
        if (maps.isEmpty()) {
            source.sendError(Text.literal("Maak eerst een map: /create add <naam>, daarna /create spawn <naam>."));
            return 0;
        }
        String chosen = maps.get(RANDOM.nextInt(maps.size()));
        BlockPos center = MapStore.spawn(server, chosen);
        if (center == null) {
            source.sendError(Text.literal("Deze map heeft nog geen spawnpositie."));
            return 0;
        }
        alive.clear();
        int n = players.size();
        for (int i = 0; i < n; i++) {
            var p = players.get(i);
            double angle = 2 * Math.PI * i / n;
            double x = center.getX() + Math.cos(angle) * 5;
            double z = center.getZ() + Math.sin(angle) * 5;
            p.teleport(server.getOverworld(), x + .5, center.getY() + 1, z + .5, Set.of(), p.getYaw(), p.getPitch(), false);
            p.changeGameMode(GameMode.SURVIVAL);
            p.getInventory().clear();
            alive.add(p.getUuid());
        }
        running = true;
        ticksUntilDrop = intervalSeconds * 20;
        server.getPlayerManager().broadcast(Text.literal("Pillars of Fortune gestart op map: " + chosen + "!"), false);
        return 1;
    }

    private static void tick(MinecraftServer server) {
        if (!running) return;
        var world = server.getOverworld();
        for (var p : server.getPlayerManager().getPlayerList()) {
            if (alive.contains(p.getUuid()) && (p.isSpectator() || p.getY() < world.getBottomY() - 5)) alive.remove(p.getUuid());
        }
        if (alive.size() <= 1) {
            running = false;
            if (alive.size() == 1) {
                UUID winner = alive.iterator().next();
                var p = server.getPlayerManager().getPlayer(winner);
                if (p != null) {
                    var board = server.getScoreboard();
                    var obj = objective(server);
                    board.getOrCreateScore(p, obj).incrementScore();
                    server.getPlayerManager().broadcast(Text.literal(p.getName().getString() + " wint Pillars of Fortune en krijgt 1 punt!"), false);
                }
            } else server.getPlayerManager().broadcast(Text.literal("Iedereen is uitgeschakeld. Geen winnaar."), false);
            return;
        }
        if (--ticksUntilDrop <= 0) {
            ticksUntilDrop = intervalSeconds * 20;
            var pool = List.of("minecraft:bread", "minecraft:oak_planks", "minecraft:water_bucket", "minecraft:ender_pearl", "minecraft:bow", "minecraft:arrow", "minecraft:golden_apple", "minecraft:shield", "minecraft:ladder", "minecraft: cobweb");
            String id = pool.get(RANDOM.nextInt(pool.size())).replace("minecraft: ", "minecraft:");
            var item = net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id));
            for (var p : server.getPlayerManager().getPlayerList()) if (alive.contains(p.getUuid())) p.giveItemStack(new net.minecraft.item.ItemStack(item));
            server.getPlayerManager().broadcast(Text.literal("Iedere speler heeft een willekeurig item gekregen!"), false);
        }
    }
}