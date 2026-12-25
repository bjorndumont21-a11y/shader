package com.pixelphysics.registry;

import com.pixelphysics.PixelPhysicsMod;
import com.pixelphysics.piston.PistonFillerBlock;
import com.pixelphysics.piston.StretchPistonBlock;
import com.pixelphysics.piston.StretchPistonBlockEntity;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
    public static final Block STRETCH_PISTON = new StretchPistonBlock(false, pistonProps());
    public static final Block STICKY_STRETCH_PISTON = new StretchPistonBlock(true, pistonProps());
    public static final Block PISTON_FILLER = new PistonFillerBlock(BlockBehaviour.Properties.of()
            .strength(-1.0f, 3600000.0f)
            .noOcclusion()
            .noLootTable()
            .pushReaction(PushReaction.BLOCK)
            .isRedstoneConductor((state, level, pos) -> false));

    public static final Item INFINITE_BUCKET = new Item(new Item.Properties().stacksTo(1)
            .component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

    public static BlockEntityType<StretchPistonBlockEntity> PISTON_ENTITY;

    private ModBlocks() {}

    private static BlockBehaviour.Properties pistonProps() {
        return BlockBehaviour.Properties.of()
                .strength(1.5f)
                .sound(SoundType.STONE)
                .noOcclusion()
                .pushReaction(PushReaction.BLOCK)
                .isRedstoneConductor((state, level, pos) -> false);
    }

    public static void register() {
        block("stretch_piston", STRETCH_PISTON);
        block("sticky_stretch_piston", STICKY_STRETCH_PISTON);
        Registry.register(BuiltInRegistries.BLOCK, PixelPhysicsMod.id("piston_filler"), PISTON_FILLER);

        Registry.register(BuiltInRegistries.ITEM, PixelPhysicsMod.id("infinite_water_bucket"), INFINITE_BUCKET);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(entries -> entries.accept(INFINITE_BUCKET));

        PISTON_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PixelPhysicsMod.id("stretch_piston"),
                BlockEntityType.Builder.of(StretchPistonBlockEntity::new, STRETCH_PISTON, STICKY_STRETCH_PISTON).build(null));

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(entries -> {
            entries.accept(STRETCH_PISTON);
            entries.accept(STICKY_STRETCH_PISTON);
        });
    }

    private static void block(String name, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, PixelPhysicsMod.id(name), block);
        Registry.register(BuiltInRegistries.ITEM, PixelPhysicsMod.id(name), new BlockItem(block, new Item.Properties()));
    }
}
