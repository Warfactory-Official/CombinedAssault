package com.wf.combinedassault.rail;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Trackside block. */
final class RailBlockItem extends BlockItem {

    private final String hint;

    RailBlockItem(String name, Block block) {
        super(block, new Properties());
        hint = "block.combinedassault." + name + ".hint";
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(hint(hint));
    }

    static Component hint(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.GRAY);
    }
}
