package com.wf.combinedassault.props.flag;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.PropsContent;
import com.wf.combinedassault.props.flag.client.FlagHand;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.item.VehicleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class FlagItem extends VehicleItem {
    /** Flag image id; also what an unresolvable image shows. */
    public static final ResourceLocation WHITE = CombinedAssault.modLocation("white");

    public final boolean painted;

    public FlagItem(boolean painted) {
        super(new Properties().stacksTo(16));
        this.painted = painted;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            FlagHand.use(player, hand, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public InteractionResult interactEntity(ItemStack stack, Player player, Entity target, InteractionHand hand) {
        if (!(target instanceof AbstractVehicle)) {
            return InteractionResult.PASS;
        }
        if (player.level().isClientSide()) {
            FlagHand.use(player, hand, stack);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        FlagChoice choice = stack.get(PropsContent.FLAG_CHOICE.get());
        if (choice != null) {
            lines.add(Component.translatable("flag_item.combinedassault.choice", name(choice.image()),
                    Component.translatable("flag_size.combinedassault." + choice.size().getSerializedName()))
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("flag_item.combinedassault.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static Component name(FlagImage image) {
        return switch (image) {
            case FlagImage.Faction ignored -> Component.translatable("flag_item.combinedassault.faction");
            case FlagImage.Resource resource -> Component.translatableWithFallback(
                    resource.id().toLanguageKey("flag").replace('/', '.'), resource.id().getPath());
        };
    }
}
