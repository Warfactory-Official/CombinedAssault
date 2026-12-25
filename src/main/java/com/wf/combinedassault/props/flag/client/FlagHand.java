package com.wf.combinedassault.props.flag.client;

import com.wf.combinedassault.props.PropsContent;
import com.wf.combinedassault.props.flag.FlagChoice;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.combinedassault.props.flag.FlagPlacement;
import com.wf.combinedassault.props.flag.message.ClientFlagAsk;
import com.wf.combinedassault.props.flag.message.ClientFlagChoose;
import com.wf.combinedassault.props.flag.message.ClientFlagPlace;
import com.wf.combinedassault.props.flag.message.ServerFlagPicker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** The local player's flag item: place, or pick a picture first. */
public final class FlagHand {
    /** Picker was opened by a click on a vehicle: confirming places there. */
    private static boolean placeAfter;
    /** WarForge flag id of the own faction, as last told; sizes the footprint. */
    private static String ownFlag = "";

    /** Use key still down since the last placing. */
    private static boolean held;

    private FlagHand() {
    }

    /** Before wflib's probe nodes: a door handle under the crosshair would take the click. One flag per key press. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || player.isPassenger()
                || !(player.getMainHandItem().getItem() instanceof FlagItem) || FlagPlacement.aim(player) == null) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(!held);
        if (!held) {
            held = true;
            use(player, InteractionHand.MAIN_HAND, player.getMainHandItem());
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        held &= Minecraft.getInstance().options.keyUse.isDown();
    }

    public static void use(Player player, InteractionHand hand, ItemStack stack) {
        FlagPlacement.Aim aim = FlagPlacement.aim(player);
        FlagChoice choice = stack.get(PropsContent.FLAG_CHOICE.get());
        if (aim != null && choice != null) {
            place(aim, hand, choice);
            return;
        }
        placeAfter = aim != null;
        PacketDistributor.sendToServer(new ClientFlagAsk(hand == InteractionHand.OFF_HAND));
    }

    public static void open(InteractionHand hand, @Nullable ServerFlagPicker.Own own) {
        Minecraft minecraft = Minecraft.getInstance();
        ownFlag = own == null ? "" : own.flag();
        minecraft.setScreen(new FlagScreen(hand, own, minecraft.player.getItemInHand(hand).get(PropsContent.FLAG_CHOICE.get())));
    }

    static void confirm(InteractionHand hand, FlagChoice choice) {
        PacketDistributor.sendToServer(new ClientFlagChoose(hand == InteractionHand.OFF_HAND, choice));
        FlagPlacement.Aim aim = placeAfter ? FlagPlacement.aim(Minecraft.getInstance().player) : null;
        if (aim != null) {
            place(aim, hand, choice);
        }
    }

    private static void place(FlagPlacement.Aim aim, InteractionHand hand, FlagChoice choice) {
        PacketDistributor.sendToServer(new ClientFlagPlace(hand == InteractionHand.OFF_HAND, aim.vehicle().getId(),
                aim.from(), aim.to(), FlagImages.aspect(choice.image(), ownFlag)));
    }
}
