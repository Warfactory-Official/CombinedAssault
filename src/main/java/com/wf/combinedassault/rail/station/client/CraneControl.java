package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.CraneMessage;
import com.wf.combinedassault.rail.station.Lifting;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** The player at a crane's controls: the walking keys move the hook as seen by them, jump and sneak raise and lower it. */
public final class CraneControl {

    private static final Subject<Lifting> CRANE = Subject.register("crane", Lifting.class, CraneControl::steered);
    private static final int REPEAT = 10;

    @Nullable
    private static BlockEntity crane;
    private static UiInstance panel;
    private static int ticks;
    private static byte bridge, trolley, hoist;
    /** Key held since its last click; click not acted on yet. */
    private static boolean attack, use, grabs, leaves;
    /** The click that ended it is still held. */
    private static boolean letGo;

    private CraneControl() {
    }

    static void register() {
        Lifting.steer = CraneControl::start;
        Signals.num(CRANE, "tonnes", lifting -> lifting.mass() / 1000);
        Signals.num(CRANE, "most", lifting -> Lifting.CAPACITY / 1000);
        Signals.bool(CRANE, "loaded", Lifting::loaded);
        Signals.bool(CRANE, "powered", Lifting::powered);
        Options options = Minecraft.getInstance().options;
        Signals.text(CRANE, "move_keys", 24, lifting -> names("", options.keyUp, options.keyLeft, options.keyDown, options.keyRight));
        Signals.text(CRANE, "hoist_keys", 24, lifting -> names(" / ", options.keyJump, options.keyShift));
        Signals.text(CRANE, "grab_key", 24, lifting -> names("", options.keyAttack));
        Signals.text(CRANE, "mode_key", 24, lifting -> names("", options.keySprint));
        Signals.text(CRANE, "mode", 48, lifting -> Component.translatable("ui.combinedassault.crane.mode." + lifting.mode().name().toLowerCase(Locale.ROOT)).getString());
        Signals.text(CRANE, "leave_key", 24, lifting -> names("", options.keyUse));
        UiHud.addSource(UiHud.Layer.MAIN, CombinedAssault.modLocation("crane"), 1, out -> {
            if (crane == null) {
                return;
            }
            if (panel == null || !panel.current()) {
                panel = UiLayouts.get(CombinedAssault.modLocation("crane")).instantiate();
            }
            out.add(panel);
        });
    }

    private static String names(String between, KeyMapping... keys) {
        return Arrays.stream(keys).map(key -> key.getTranslatedKeyMessage().getString()).collect(Collectors.joining(between));
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener(MovementInputUpdateEvent.class, event -> steer((LocalPlayer) event.getEntity(), event.getInput()));
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, event -> {
            if (crane != null || letGo) {
                // held keys repeat; a quick click is up again before the next tick
                if (event.isAttack() && !attack) {
                    attack = grabs = true;
                } else if (event.isUseItem() && !use) {
                    use = leaves = true;
                }
                event.setSwingHand(false);
                event.setCanceled(true);
            }
        });
    }

    @Nullable
    private static Lifting steered() {
        return crane == null ? null : ((Lifting.Machine) crane).lifting();
    }

    private static void start(BlockEntity machine) {
        crane = machine;
        ticks = 0;
        bridge = trolley = hoist = 0;
        attack = use = true;
        while (Minecraft.getInstance().options.keySprint.consumeClick()) {
        }
        grabs = leaves = false;
        send(CraneMessage.STEER);
    }

    private static void send(byte act) {
        PacketDistributor.sendToServer(new CraneMessage(crane.getBlockPos(), bridge, trolley, hoist, act));
    }

    private static void steer(LocalPlayer player, Input input) {
        Options options = Minecraft.getInstance().options;
        letGo &= options.keyUse.isDown();
        if (crane == null) {
            return;
        }
        attack &= options.keyAttack.isDown();
        use &= options.keyUse.isDown();
        if (leaves || crane.isRemoved() || crane.getLevel() != player.level() || !player.isAlive()
                || crane.getBlockPos().distToCenterSqr(player.position()) > CraneMessage.REACH * CraneMessage.REACH
                || ticks > 2 * REPEAT && !steered().steeredBy(player.getUUID())) {
            if (crane.getLevel() == player.level()) {
                send(CraneMessage.LEAVE);
            }
            letGo = use;
            crane = null;
            return;
        }
        Direction ahead = player.getDirection(), right = ahead.getClockWise(), lift = ((Lifting.Machine) crane).lift(), along = lift.getClockWise();
        int forth = way(input.up, input.down), side = way(input.right, input.left);
        int x = forth * ahead.getStepX() + side * right.getStepX(), z = forth * ahead.getStepZ() + side * right.getStepZ();
        byte t = (byte) (x * lift.getStepX() + z * lift.getStepZ()), b = (byte) (x * along.getStepX() + z * along.getStepZ());
        byte h = (byte) way(input.shiftKeyDown, input.jumping);
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
        input.forwardImpulse = input.leftImpulse = 0;
        if (grabs || t != trolley || b != bridge || h != hoist || ticks % REPEAT == 0) {
            trolley = t;
            bridge = b;
            hoist = h;
            send(grabs ? CraneMessage.GRAB : CraneMessage.STEER);
            grabs = false;
        }
        while (options.keySprint.consumeClick()) {
            send(CraneMessage.MODE);
        }
        ticks++;
    }

    private static int way(boolean more, boolean less) {
        return (more ? 1 : 0) - (less ? 1 : 0);
    }
}
