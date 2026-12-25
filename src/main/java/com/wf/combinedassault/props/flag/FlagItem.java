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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class FlagItem extends VehicleItem {
    /** Flag image id; also what an unresolvable image shows. */
    public static final ResourceLocation WHITE = CombinedAssault.modLocation("white");

    public static final FlagChoice PLAIN = new FlagChoice(new FlagImage.Resource(WHITE), FlagSize.MEDIUM);
    private static final int FACTION_POLL = 20;

    public final boolean painted;

    public FlagItem(boolean painted) {
        super(new Properties().stacksTo(16));
        this.painted = painted;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!painted && !player.isSecondaryUseActive() && stack.has(PropsContent.FLAG_CHOICE.get())) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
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
    public UseAnim getUseAnimation(ItemStack stack) {
        return painted ? UseAnim.NONE : UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return painted ? 0 : 72000;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (painted || level.isClientSide() || entity.tickCount % FACTION_POLL != 0) {
            return;
        }
        FlagChoice choice = stack.get(PropsContent.FLAG_CHOICE.get());
        String flag = choice != null && choice.image() instanceof FlagImage.Faction faction ? FactionFlags.of(faction.id()) : "";
        if (!flag.equals(stack.getOrDefault(PropsContent.FACTION_FLAG.get(), ""))) {
            stack.set(PropsContent.FACTION_FLAG.get(), flag.isEmpty() ? null : flag);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        FlagChoice choice = stack.get(PropsContent.FLAG_CHOICE.get());
        if (choice != null) {
            lines.add(Component.translatable("flag_item.combinedassault.choice", name(choice.image()),
                    Component.translatable("flag_size.combinedassault." + choice.size().getSerializedName()))
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable(painted ? "flag_item.combinedassault.hint" : "flag_item.combinedassault.hint_cloth").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static Component name(FlagImage image) {
        return switch (image) {
            case FlagImage.Faction ignored -> Component.translatable("flag_item.combinedassault.faction");
            case FlagImage.Resource resource -> Component.translatableWithFallback(
                    resource.id().toLanguageKey("flag").replace('/', '.'), resource.id().getPath());
        };
    }
}
