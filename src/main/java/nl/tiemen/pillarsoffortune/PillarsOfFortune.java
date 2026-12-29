package nl.tiemen.pillarsoffortune;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.server.world.ServerWorld;

import java.util.*;

public final class PillarsOfFortune implements ModInitializer {
    private static final String OBJECTIVE = "pof_points";
    private static final Random RANDOM = new Random();
    private static final Set<UUID> alive = new HashSet<>();
    private static final Map<UUID, BuildArea> buildAreas = new HashMap<>();
    private static int intervalSeconds = 30;
    private static int ticksUntilDrop = 600;
    private static boolean running = false;

    private record BuildArea(BlockPos origin, int size) {}

    @Override
    public void onInitialize() {
        ModBlocks.initialize();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("play").executes(ctx -> start(ctx.getSource())));
            dispatcher.register(CommandManager.literal("test").executes(ctx -> testMap(ctx.getSource())));
            dispatcher.register(CommandManager.literal("spawnblock").executes(ctx -> {
                var player = ctx.getSource().getPlayerOrThrow();
                player.giveItemStack(new net.minecraft.item.ItemStack(ModBlocks.SPAWN_BLOCK.asItem(), 1));
                ctx.getSource().sendFeedback(() -> Text.literal("Je hebt een Spawn Block gekregen."), false);
                return 1;
            }));

            dispatcher.register(CommandManager.literal("points").executes(ctx -> {
                var player = ctx.getSource().getPlayerOrThrow();
                var objective = objective(ctx.getSource().getServer());
                int score = ctx.getSource().getServer().getScoreboard().getOrCreateScore(player, objective).getScore();
                ctx.getSource().sendFeedback(() -> Text.literal("Jouw Pillars of Fortune-punten: " + score), false);
                return 1;
            }));

            dispatcher.register(CommandManager.literal("settings")
                .then(CommandManager.literal("interval")
                    .then(CommandManager.argument("seconden", IntegerArgumentType.integer(5, 600))
                        .executes(ctx -> {
                            intervalSeconds = IntegerArgumentType.getInteger(ctx, "seconden");
                            ticksUntilDrop = intervalSeconds * 20;
                            ctx.getSource().sendFeedback(() -> Text.literal("Item-interval ingesteld op " + intervalSeconds + " seconden."), true);
                            return 1;
                        }))));

            dispatcher.register(CommandManager.literal("create")
                .executes(ctx -> createBuildArea(ctx.getSource(), 10))
                .then(CommandManager.argument("grootte", IntegerArgumentType.integer(5, 128))
                    .executes(ctx -> createBuildArea(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "grootte"))))
                .then(CommandManager.literal("save")
                    .then(CommandManager.argument("naam", StringArgumentType.word())
                        .executes(ctx -> saveBuild(ctx.getSource(), StringArgumentType.getString(ctx, "naam")))))
                .then(CommandManager.literal("list").executes(ctx -> {
                    ctx.getSource().sendFeedback(() -> Text.literal("Opgeslagen maps: " + String.join(", ", MapStore.names(ctx.getSource().getServer()))), false);
                    return 1;
                }))
                .then(CommandManager.literal("delete")
                    .then(CommandManager.argument("naam", StringArgumentType.word())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "naam");
                            boolean removed = MapStore.remove(ctx.getSource().getServer(), name);
                            ctx.getSource().sendFeedback(() -> Text.literal(removed ? "Map verwijderd." : "Map niet gevonden."), false);
                            return 1;
                        }))));

            dispatcher.register(CommandManager.literal("stopgame").executes(ctx -> {
                running = false;
                alive.clear();
                ctx.getSource().getServer().getPlayerManager().broadcast(Text.literal("Pillars of Fortune is gestopt."), false);
                return 1;
            }));
        });
        ServerTickEvents.END_SERVER_TICK.register(PillarsOfFortune::tick);
    }

    private static int createBuildArea(ServerCommandSource source, int size)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrThrow();
        BlockPos playerPos = player.getBlockPos();
        int platformY = playerPos.getY() - 1;
        int startX = playerPos.getX() - size / 2;
        int startZ = playerPos.getZ() - size / 2;
        BlockPos origin = new BlockPos(startX, platformY, startZ);

        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                source.getWorld().setBlockState(origin.add(x, 0, z), Blocks.STONE.getDefaultState());
            }
        }

        player.changeGameMode(GameMode.CREATIVE);
        buildAreas.put(player.getUuid(), new BuildArea(origin, size));
        source.sendFeedback(() -> Text.literal("Bouwmodus gestart: platform " + size + " x " + size + ". Je staat nu in Creative. Plaats Spawn Blocks en sla op met /create save <naam>."), false);
        return 1;
    }

    private static int saveBuild(ServerCommandSource source, String name)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrThrow();
        BuildArea area = buildAreas.get(player.getUuid());
        if (area == null) {
            source.sendError(Text.literal("Maak eerst een bouwplatform met /create of /create <grootte>."));
            return 0;
        }
        MapStore.add(source.getServer(), name, area.origin(), area.size());
        source.sendFeedback(() -> Text.literal("Map '" + name + "' opgeslagen. Spawn Blocks in je arena bepalen waar spelers verschijnen."), false);
        return 1;
    }

    private static List<BlockPos> findSpawnBlocks(ServerWorld world, MinecraftServer server, String mapName) {
        BlockPos origin = MapStore.center(server, mapName);
        if (origin == null) return List.of();
        int size = MapStore.size(server, mapName);
        List<BlockPos> result = new ArrayList<>();
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                for (int y = 0; y <= 32; y++) {
                    BlockPos pos = origin.add(x, y, z);
                    if (world.getBlockState(pos).isOf(ModBlocks.SPAWN_BLOCK)) result.add(pos.toImmutable());
                }
            }
        }
        return result;
    }

    private static int testMap(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String name = MapStore.latestName(source.getServer());
        if (name == null) {
            source.sendError(Text.literal("Sla eerst een map op met /create save <naam>."));
            return 0;
        }
        List<BlockPos> spawns = findSpawnBlocks(source.getWorld(), source.getServer(), name);
        if (spawns.isEmpty()) {
            source.sendError(Text.literal("Geen Spawn Block gevonden in map '" + name + "'. Plaats er minstens één en sla opnieuw op."));
            return 0;
        }
        var player = source.getPlayerOrThrow();
        BlockPos spawn = spawns.getFirst();
        player.teleport(source.getWorld(), spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5, Set.of(), player.getYaw(), player.getPitch(), false);
        player.changeGameMode(GameMode.SURVIVAL);
        source.sendFeedback(() -> Text.literal("Maptest gestart voor '" + name + "'. Je bent naar het eerste Spawn Block gebracht."), false);
        return 1;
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
            source.sendError(Text.literal("Maak eerst een map met /create <grootte> en sla die op met /create save <naam>."));
            return 0;
        }
        String chosen = maps.get(RANDOM.nextInt(maps.size()));
        List<BlockPos> spawns = findSpawnBlocks(server.getOverworld(), server, chosen);
        if (spawns.size() < players.size()) {
            source.sendError(Text.literal("Map '" + chosen + "' heeft " + spawns.size() + " Spawn Blocks, maar er zijn " + players.size() + " spelers. Plaats voor iedere speler één Spawn Block."));
            return 0;
        }
        Collections.shuffle(spawns, RANDOM);
        alive.clear();
        for (int i = 0; i < players.size(); i++) {
            var player = players.get(i);
            BlockPos spawn = spawns.get(i);
            player.teleport(server.getOverworld(), spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5, Set.of(), player.getYaw(), player.getPitch(), false);
            player.changeGameMode(GameMode.SURVIVAL);
            player.getInventory().clear();
            alive.add(player.getUuid());
        }
        running = true;
        ticksUntilDrop = intervalSeconds * 20;
        server.getPlayerManager().broadcast(Text.literal("Pillars of Fortune gestart op map: " + chosen + "!"), false);
        return 1;
    }

    private static void tick(MinecraftServer server) {
        if (!running) return;
        var world = server.getOverworld();
        for (var player : server.getPlayerManager().getPlayerList()) {
            if (alive.contains(player.getUuid()) && (player.isSpectator() || player.getY() < world.getBottomY() - 5)) alive.remove(player.getUuid());
        }
        if (alive.size() <= 1) {
            running = false;
            if (alive.size() == 1) {
                UUID winner = alive.iterator().next();
                var player = server.getPlayerManager().getPlayer(winner);
                if (player != null) {
                    var board = server.getScoreboard();
                    var obj = objective(server);
                    board.getOrCreateScore(player, obj).incrementScore();
                    server.getPlayerManager().broadcast(Text.literal(player.getName().getString() + " wint Pillars of Fortune en krijgt 1 punt!"), false);
                }
            } else server.getPlayerManager().broadcast(Text.literal("Iedereen is uitgeschakeld. Geen winnaar."), false);
            return;
        }
        if (--ticksUntilDrop <= 0) {
            ticksUntilDrop = intervalSeconds * 20;
            var pool = List.of("minecraft:bread", "minecraft:oak_planks", "minecraft:water_bucket", "minecraft:ender_pearl", "minecraft:bow", "minecraft:arrow", "minecraft:golden_apple", "minecraft:shield", "minecraft:ladder", "minecraft:cobweb");
            String id = pool.get(RANDOM.nextInt(pool.size()));
            var item = net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id));
            for (var player : server.getPlayerManager().getPlayerList()) if (alive.contains(player.getUuid())) player.giveItemStack(new net.minecraft.item.ItemStack(item));
            server.getPlayerManager().broadcast(Text.literal("Iedere speler heeft een willekeurig item gekregen!"), false);
        }
    }
}