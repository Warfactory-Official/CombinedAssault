package com.wf.combinedassault.hud;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.hud.widget.*;
import com.wf.combinedassault.naval.client.ShipWidgets;
import com.wf.combinedassault.radar.client.RadarWidgets;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.screen.MfdWidgets;
import com.wf.combinedassault.walker.client.WalkerWidgets;
import com.wf.wflib.ui.api.json.UiWidgetTypes;
import com.wf.wflib.ui.api.json.WidgetReader;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * CA's HUD presets: JSON layouts {@code assets/combinedassault/wf_ui/layouts/<id>.json} (components under
 * {@code wf_ui/components/hud/}), drawn with wflib primitives plus the Java widgets registered here.
 * A hull shows {@code vehicle} plus its class preset; {@link CaHudSource} picks.
 */
public final class CaHudPresets {
    public static final ResourceLocation VEHICLE = CombinedAssault.modLocation("vehicle");
    public static final ResourceLocation ROTARY_WING = CombinedAssault.modLocation("rotary_wing");
    public static final ResourceLocation FIXED_WING = CombinedAssault.modLocation("fixed_wing");
    public static final ResourceLocation SHIP = CombinedAssault.modLocation("ship");
    public static final ResourceLocation SCOPE = CombinedAssault.modLocation("scope");
    public static final ResourceLocation HIT = CombinedAssault.modLocation("hit");
    public static final ResourceLocation INDIRECT = CombinedAssault.modLocation("indirect");

    private static final Map<Class<? extends AbstractVehicle>, ResourceLocation> OWN = new HashMap<>();

    private CaHudPresets() {
    }

    /** Vehicles of exactly this class show {@code layout} in place of {@code vehicle}. */
    public static void own(Class<? extends AbstractVehicle> type, ResourceLocation layout) {
        OWN.put(type, layout);
    }

    static ResourceLocation base(AbstractVehicle vehicle) {
        return OWN.getOrDefault(vehicle.getClass(), VEHICLE);
    }

    static void registerWidgets() {
        add("ammo_list", p -> new AmmoList());
        add("weapon_list", p -> new WeaponList());
        add("binding_hint", p -> new BindingHint(p.expr("if", "true"), p.has("icon") ? p.id("icon") : null, p.template("label"), p.template("modifier"),
                java.util.stream.Stream.of("key", "key2").filter(p::has).map(p::template).toList()));
        add("hit_marker", p -> new HitWidgets.HitMarker());
        add("hit_panel", p -> new HitWidgets.HitPanel());
        add("aim_reticle", p -> new AimWidgets.AimReticle(p.expr("color")));
        add("impact_markers", p -> new AimWidgets.ImpactMarkers(p.expr("color")));
        add("lock_markers", p -> new AimWidgets.LockMarkers());
        add("radar_scopes", p -> new RadarWidgets.RadarScopes());
        add("radar_full", p -> new RadarWidgets.FullScope());
        add("rwr", p -> new RadarWidgets.Rwr());
        add("sounder", p -> new ShipWidgets.Sounder());
        add("depth_gauge", p -> new ShipWidgets.DepthGauge());
        add("optical_scope", p -> new ScopeWidgets.OpticalScope());
        add("scope_sight", p -> new ScopeWidgets.ScopeSight(p.expr("color")));
        add("engagement_envelope", p -> new ScopeWidgets.EngagementEnvelope(p.expr("color")));
        add("vehicle_schematic", p -> new ScopeWidgets.VehicleSchematic(p.number("length", 0), p.expr("fit", "0"), p.flag("hull_up", false), p.flag("systems", false)));
        add("debug_dump", p -> new DebugDump());
        add("mfd_situation", p -> new MfdWidgets.Situation(p.number("w"), p.number("h")));
        add("mfd_adi", p -> new MfdWidgets.Adi(p.number("w"), p.number("h")));
        add("mfd_hud", p -> new MfdWidgets.Hud(p.number("w"), p.number("h"), p.number("deg")));
        add("mfd_hud_tapes", p -> new MfdWidgets.HudTapes(p.number("w"), p.number("h"), p.number("deg")));
        add("walker_stance", p -> new WalkerWidgets.Stance(p.number("w"), p.number("h")));
        add("range_scale", p -> new RangeScale(p.number("w"), p.expr("near"), p.expr("far"), p.expr("max"),
                p.expr("mark", "0/0"), p.expr("track", "0"), p.expr("scale", "0"), p.expr("band"), p.expr("mark_color"),
                p.expr("label")));
    }

    private static void add(String name, WidgetReader reader) {
        UiWidgetTypes.register(CombinedAssault.modLocation(name), reader);
    }
}
