package nl.tiemen.pillarsoffortune;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

public final class ModBlocks {
    public static final String MOD_ID = "pillars_of_fortune";
    public static final Block SPAWN_BLOCK = registerSpawnBlock();

    private ModBlocks() {}

    private static Block registerSpawnBlock() {
        Identifier id = Identifier.of(MOD_ID, "spawn_block");
        RegistryKey<Block> blockKey = RegistryKey.of(RegistryKeys.BLOCK, id);
        Block block = new Block(Block.Settings.copy(Blocks.EMERALD_BLOCK).registryKey(blockKey).strength(2.0f));
        Registry.register(Registries.BLOCK, blockKey, block);

        RegistryKey<net.minecraft.item.Item> itemKey = RegistryKey.of(RegistryKeys.ITEM, id);
        Item item = new BlockItem(block, new Item.Settings().registryKey(itemKey).useBlockDescriptionPrefix());
        Registry.register(Registries.ITEM, itemKey, item);
        return block;
    }

    public static void initialize() {}
}