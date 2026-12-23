package com.wf.combinedassault.vehicle.client;

import com.wf.wflib.core.api.client.ScopedKeyContext;
import com.wf.wflib.core.api.client.KeyContext;
import com.wf.wflib.core.api.client.KeyClaims;
import com.wf.combinedassault.pack.VehicleWeaponTypes;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.VehicleLoadedWeapon;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import net.minecraft.client.player.LocalPlayer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(value = Dist.CLIENT)
public class VehicleKeys {

    public static final KeyMapping FORWARD = key("forward", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_W);
    public static final KeyMapping BACKWARD = key("backward", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_S);
    public static final KeyMapping LEFT = key("left", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_A);
    public static final KeyMapping RIGHT = key("right", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_D);
    public static final KeyMapping UP = key("up", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SPACE);
    public static final KeyMapping DOWN = key("down", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT);
    public static final KeyMapping LEFT_YAW = key("left_yaw", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Q);
    public static final KeyMapping RIGHT_YAW = key("right_yaw", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_E);
    public static final KeyMapping FUNCTIONAL_UP = key("functional_up", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UP);
    public static final KeyMapping FUNCTIONAL_DOWN = key("functional_down", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_DOWN);
    public static final KeyMapping FUNCTIONAL_LEFT = key("functional_left", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT);
    public static final KeyMapping FUNCTIONAL_RIGHT = key("functional_right", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT);
    public static final KeyMapping TOGGLE_ENGINE = key("toggle_engine", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I);
    public static final KeyMapping TOGGLE_LANDING_GEAR = key("toggle_landing_gear", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G);
    public static final KeyMapping TOGGLE_AIRBRAKE = key("toggle_airbrake", Domain.AIR, GLFW.GLFW_KEY_Z);
    public static final KeyMapping TOGGLE_AUTOPILOT = key("toggle_autopilot", Domain.AIR, GLFW.GLFW_KEY_P);
    public static final KeyMapping TOGGLE_CARGO_DOOR = key("toggle_cargo_door", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping FLAPS_DOWN = key("flaps_down", Domain.AIR, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping FLAPS_UP = key("flaps_up", Domain.AIR, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping SHIFT_UP = key("shift_up", Domain.GROUND, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping SHIFT_DOWN = key("shift_down", Domain.GROUND, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping TOGGLE_HOVER_MODE = key("toggle_hover_mode", Domain.ROTARY, GLFW.GLFW_KEY_Z);
    /** Held with the wheel: flaps (aircraft) / gear shift (ground). Direct keys: flaps_*, shift_*. */
    public static final KeyMapping WHEEL_ADJUST = key("wheel_adjust", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL);
    /** Held with the wheel: VTOL nozzle. Direct keys: functional_up / functional_down. */
    public static final KeyMapping WHEEL_VECTOR = key("wheel_vector", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT);
    public static final KeyMapping TOGGLE_RADAR = key("toggle_radar", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_3);
    public static final KeyMapping RADAR_SCOPE = key("radar_scope", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SEMICOLON);
    public static final KeyMapping RADAR_RANGE_UP = key("radar_range_up", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_EQUAL);
    public static final KeyMapping RADAR_RANGE_DOWN = key("radar_range_down", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_MINUS);
    public static final KeyMapping CYCLE_SIGHT_MODE = key("cycle_sight_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_4);

    public static final KeyMapping MAIN_WEAPON_SHOOT = key("main_weapon_shoot", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_LEFT);
    public static final KeyMapping SECONDARY_WEAPON_SHOOT = key("secondary_weapon_shoot", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_1);
    public static final KeyMapping SECONDARY_WEAPON_SWITCH = key("secondary_weapon_switch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_2);
    public static final KeyMapping SWITCH_AMMO = key("switch_ammo", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F);
    public static final KeyMapping MAGNIFICATION_CHANGE = key("magnification_change", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    public static final KeyMapping FIRE_CONTROL_LOCK = key("fire_control_lock", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R);
    public static final KeyMapping PRESET_COORDINATE_INPUT = key("preset_coordinate_input", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping DECOY_FLARE_LAUNCH = key("decoy_flare_launch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H);
    public static final KeyMapping SMOKE_GRENADE_LAUNCH = key("smoke_grenade_launch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping TOGGLE_SEEKER = key("toggle_seeker", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
    public static final KeyMapping TOGGLE_WEAPON_BAY = key("toggle_weapon_bay", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U);
    public static final KeyMapping TOGGLE_AEROBATIC_SMOKE = key("toggle_aerobatic_smoke", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);

    public static final KeyMapping SWITCH_VIEW = key("switch_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V);
    public static final KeyMapping SWITCH_SCOPE = key("switch_scope", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X);
    public static final KeyMapping FREE_CAMERA = key("free_camera", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C);
    public static final KeyMapping OPEN_INVENTORY = key("open_inventory", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B);
    public static final KeyMapping LEAVE_VEHICLE = key("leave_vehicle", KeyContext.RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J);
    public static final KeyMapping INSPECT_VEHICLE = key("inspect_vehicle", KeyContext.NOT_ARMED, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O);
    public static final KeyMapping OPEN_PARACHUTE = key("open_parachute", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SPACE);

    public static final KeyMapping CHANGE_SEAT = key("change_seat", KeyContext.RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_GRAVE_ACCENT);
    public static final KeyMapping TURN_OUT = key("turn_out", KeyContext.RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PERIOD);
    /** Next page of the vehicle screen looked at. */
    public static final KeyMapping CYCLE_DISPLAY = key("cycle_display", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA);

    /** Held: every control of the seat on the HUD. */
    public static final KeyMapping SHOW_CONTROLS = key("show_controls", KeyContext.RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_L);

    /** {@code OPEN -> PLAYER -> FACTION}. */
    public static final KeyMapping CYCLE_LOCK = key("cycle_lock", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);

    private static final KeyMapping[] ALL_KEYS = {
            FORWARD, BACKWARD, LEFT, RIGHT, UP, DOWN, LEFT_YAW, RIGHT_YAW, FUNCTIONAL_UP, FUNCTIONAL_DOWN, FUNCTIONAL_LEFT, FUNCTIONAL_RIGHT,
            TOGGLE_ENGINE, TOGGLE_LANDING_GEAR, TOGGLE_AIRBRAKE, TOGGLE_AUTOPILOT, TOGGLE_CARGO_DOOR, FLAPS_DOWN, FLAPS_UP, SHIFT_UP, SHIFT_DOWN, WHEEL_ADJUST, WHEEL_VECTOR, TOGGLE_HOVER_MODE, TOGGLE_RADAR, RADAR_SCOPE, RADAR_RANGE_UP, RADAR_RANGE_DOWN, CYCLE_SIGHT_MODE,
            MAIN_WEAPON_SHOOT, SECONDARY_WEAPON_SHOOT, SECONDARY_WEAPON_SWITCH, SWITCH_AMMO,
            MAGNIFICATION_CHANGE, FIRE_CONTROL_LOCK, PRESET_COORDINATE_INPUT, DECOY_FLARE_LAUNCH, SMOKE_GRENADE_LAUNCH, TOGGLE_SEEKER, TOGGLE_WEAPON_BAY,
            SWITCH_VIEW, SWITCH_SCOPE, FREE_CAMERA, OPEN_INVENTORY, LEAVE_VEHICLE, INSPECT_VEHICLE, OPEN_PARACHUTE,
            CHANGE_SEAT, TURN_OUT, CYCLE_DISPLAY, SHOW_CONTROLS, CYCLE_LOCK, TOGGLE_AEROBATIC_SMOKE
    };

    /** {@link KeyContext#CREW}; ground and air keys share defaults without a conflict between them. */
    private enum Domain implements ScopedKeyContext {
        GROUND, AIR, ROTARY;

        @Override
        public boolean isActive() {
            return KeyContext.CREW.isActive();
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME
                    || other instanceof KeyContext context && KeyContext.CREW.conflicts(context);
        }
    }

    private static KeyMapping key(String name, Domain domain, int key) {
        return new KeyMapping("key.combinedassault." + name + ".desc", domain, KeyModifier.NONE,
                InputConstants.Type.KEYSYM, key, "key.category.combinedassault");
    }

    private static KeyMapping key(String name, InputConstants.Type type, int key) {
        return key(name, KeyContext.CREW, type, key);
    }

    private static KeyMapping key(String name, IKeyConflictContext context, InputConstants.Type type, int key) {
        return new KeyMapping("key.combinedassault." + name + ".desc",
                context,
                KeyModifier.NONE,
                type,
                key,
                "key.category.combinedassault");
    }

    public static KeyContext.Seat seatOf(LocalPlayer player) {
        if (!(player.getVehicle() instanceof AbstractVehicle vehicle)) {
            return KeyContext.Seat.NONE;
        }
        AbstractVehicle.Seat seat = LocalVehiclePlayer.instance().seat;
        return !vehicle.isRemote() && seat != null && seat.partUnit.getData().passengerCanUseItem()
                ? KeyContext.Seat.PASSENGER : KeyContext.Seat.CREW;
    }

    private static boolean canTurnOut() {
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        return local.onVehicle() && local.seat != null && local.vehicle.turnPartner(local.seat) != null;
    }

    /** The station has flares or smoke to launch. */
    private static boolean hasCountermeasures() {
        WeaponUnit unit = LocalVehiclePlayer.instance().onVehicle() ? LocalVehiclePlayer.instance().getWeaponUnit() : null;
        return unit != null && unit.independentWeapons.stream().anyMatch(weapon -> weapon instanceof VehicleLoadedWeapon loaded
                && (loaded.isType(VehicleWeaponTypes.DECOY_FLARE) || loaded.isType(VehicleWeaponTypes.GRENADE)));
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        for (KeyMapping mapping : ALL_KEYS) {
            event.register(mapping);
        }
        KeyClaims.claim(DECOY_FLARE_LAUNCH, VehicleKeys::hasCountermeasures);
        KeyClaims.claim(TURN_OUT, VehicleKeys::canTurnOut);
    }

}
