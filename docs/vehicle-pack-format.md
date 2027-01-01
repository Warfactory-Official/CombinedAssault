# Vehicle pack format

Every field the mod reads from a pack: unit, default. Defaults from the deserialisers, not from shipped content.

---

## 1. Where a pack lives

### 1.1 Layout

```
<pack>/pack.mcmeta
<pack>/combinedassault/<ns>/vehicles/<path>.json      vehicle def (§3)
<pack>/combinedassault/<ns>/weapons/<path>.json       weapon def (§5)
<pack>/combinedassault/<ns>/munitions/<path>.json     rocket / bomb / missile (§5.5)
<pack>/combinedassault/<ns>/calibres/<path>.json      cartridge calibre (§5.6)
<pack>/combinedassault/<ns>/rounds/<path>.json        load of a calibre (§5.6)
<pack>/combinedassault/<ns>/hardware/<path>.json      hardware kit (§21)
<pack>/combinedassault/<ns>/era_types/<path>.json     ERA brick type (§16.3)
<pack>/combinedassault/<ns>/decorations/<path>.json   {model, icon} (§6.8)
<pack>/assets/<ns>/models/**.glb|.gltf(+.bin)          vehicle glTF: drawn, rigged, collided, hit (§6); shipped .glb
<pack>/assets/<ns>/textures/**.png                    model images, slot icons, paint masks, damage tiles
<pack>/assets/<ns>/animation_controllers/<id>.json
<pack>/assets/<ns>/scripts/<id>.js
<pack>/assets/<ns>/paints/<name>.json
<pack>/assets/<ns>/sounds.json + sounds/**.ogg, lang/<locale>.json
<pack>/data/<ns>/recipe/<id>.json                     vehicle printing (§6.2)
```
- Def id = `<ns>:<path>`, `<path>` = file path under the type dir minus `.json`. Several namespaces per pack; several packs per namespace.
- Pack = also a vanilla resource + data pack (lang, sounds, recipes, tags merge as usual).

### 1.2 Sources

| origin | location |
| --- | --- |
| jar | `combinedassault_packs/<dir>/` in any mod jar; built-in = `combinedassault_packs/combinedassault` (absent from `-slim` jars) |
| directory | `<gamedir>/combinedassault/packs/<dir>/` |
| archive | `<gamedir>/combinedassault/packs/<name>.zip` |

- Read in place, never copied. Pack id clash => load error.
- `/reload`: packs rescanned, defs reparsed, clients sent the new list. Any def/model error => load error naming every problem.
- Client <-> server: sha256 per pack in the configuration phase; mismatch => client rereads its packs once; still mismatched => disconnected.
- Old layout (`vehicle_pack.meta.json`, `display/`, Bedrock structure + hull json) -> this one: `tools/convert_pack.py <old> <new>`.

### 1.3 `pack.mcmeta`

| field | type | req | notes |
| --- | --- | --- | --- |
| `pack.pack_format` | int | y | 34 |
| `pack.description` | string | y | creative tab title: `[CA] <Name>` |
| `combinedassault.id` | string | y | handshake key; unique across installed packs |
| `combinedassault.requires` | string[] | n | pack ids this pack references; missing => load error |
| `combinedassault.license`, `.authors` | | n | informational |

---

## 2. Conventions

**Vec3** = `[x, y, z]`, never an object.

**Frame**: blocks, right-handed, `+Z` forward, `+Y` up, `+X` **port (left)**. glTF bow on `+Z` draws unmirrored. Offsets measured from the vehicle origin (glTF `body` node).

**Ingredients**: item id string or vanilla `{"item": …}` / `{"tag": …}`.

**Names**: vehicle = translation key `entity.<ns>.<path>`; part = its `name`.

**Enums are not spelled consistently**: some lower-case names, some Gson's upper-case constant. Each enum field states its values.

---

## 3. The vehicle file — `combinedassault/<ns>/vehicles/<path>.json`

### 3.1 Type

`type` selects the deserialiser and the physics model. One of:

| `type` | model |
| --- | --- |
| `combinedassault:generic` | no drivetrain; parts and weapons only |
| `combinedassault:wheeled_vehicle` | force-driven ground vehicle; with `track` parts = half-track ([§3.10](#310-attributes-per-type)) |
| `combinedassault:tracked_vehicle` | acceleration-driven ground vehicle, with track geometry |
| `combinedassault:rotary_wing_vehicle` | helicopter / multirotor |
| `combinedassault:fixed_wing_vehicle` | aeroplane, with an aerodynamic model |
| `combinedassault:ship` | surface ship or submarine; held up by the water, steered by a rudder. See [§13](#13-ships) |
| `combinedassault:rail_car` | railway car, `rail` system; origin = rail head, bogie centres 0.35 x `length` from the middle. `attributes`: `track` (`rails` / `monorail`: hangs below a girder, origin = running surface, bogie centres 0.328 x `length`, `com_height` downwards), `length` (over couplers, m), `com_height` (m), `brake_force` (N), `start_traction` (N, 0 => wagon), `engine_power` (kW), `max_speed` (blocks/tick) |, `collector` (`overhead`, `third_rail`; absent = none: electric only, takes power from track with it), `steam` (burns furnace fuel from `storage`, boils water from `cargo_tank`; `energy_capacity` 16 = bar), `wire_elevation` (degrees; weapons rise no further on track with an overhead wire, 5.86 m; absent = no limit)
| `combinedassault:walker` | legged vehicle, `walker` system; one `leg` part per foot. See [§3.10](#310-attributes-per-type) |
| `combinedassault:satellite` | body of a WFLib satellite (`body` = this file's id); loose otherwise, no drivetrain. See [§3.10](#310-attributes-per-type) |
| `combinedassault:vessel_vehicle` | upstream's small boat: buoyancy + forward/backward force in water. `density > 1` forced to `0.3` |

### 3.2 Common fields

| field | type | default | notes |
| --- | --- | --- | --- |
| `max_health` | float | `100` | |
| `model` | id | *required* | glTF asset, `<ns>:models/…/x.glb` ([§6](#6-model-display-recipes)) |
| `display` | object | — | client half: icon, controller, sounds ([§6.1](#61-display)) |
| `replaces` | id | — | former id of a renamed vehicle: saved vehicles, spawn items and printers holding it load as this one. Ignored while a def still has that id |
| `hitbox` | bool | `true` | `false` => no hit mesh: colliders are the hit surface, default pools only |
| `center_offset` | Vec3 | `[0,0,0]` | the point the hull rotates about, and the origin of the deck frame; glTF `pivot` socket |
| `parts` | array | `[]` | see [§4](#4-parts) |
| `remote` | object | absent | role: operated remotely (wflib PDA, UAVs app); operator's body stays behind, standing; no storage over the link. Any vehicle class — [§19](#19-autonomy) |
| `network_node` | object | absent | role: relays its side's wflib network while parked, engine running, antenna dry: `link_range` (512, blocks; x config `relayRangeScale`; link = shorter end), `mast` (8, blocks above origin), `needs_on` (switchable part id, none: antenna; relays only fully up, driving held until fully folded, raising needs power). Absent => joins networks, extends none |
| `pickup` | bool | `false` | probe hull `Pick up` -> spawn item with save data (`VehicleState`; autonomy dropped, engine off); crewed / operated / carried / wrecked => refused |
| `carry` | bool | `false` | spawn item = `combinedassault:emplacement` (`wflib:carry_only`): `Pick up` => wflib carry (both hands, survival; creative => inventory); carried + click ground => placed, + click carrier => `mount_zones` mount. Needs `pickup`. Carried pose = last frame of hull clip `stow`, long axis along Z (none => at rest) |
| `breach_seconds` | int >= 1 | server `breachSeconds` (30) | seconds a `#combinedassault:breach_tools` item held on the locked vehicle removes the lock |
| `fire_suppression` | int | `0` | automatic extinguisher charges; one puts out a fire 2 s old; crouch + `#combinedassault:fire_extinguishers` item refills |
| `loadouts` | array | `[]` | payload configurations (modding tool) — [§20](#20-loadouts) |
| `can_wade` | bool | `false` | |
| `dry_cabin` | float[4] | none | watertight room x0, z0, x1, z1 (vehicle frame, m): no water surface drawn in it for an eye inside |
| `with_warning_receiver` | bool | `false` | carries an RWR |
| `protect_passenger` | bool | `true` | |
| `entry` | string[] | `[]` | switchable part ids = only ways aboard: seat boardable iff an entry leading to it is on + clip run out and rider eye <= 3 m from its frame. Entry = some seat's `hatch` => leads to those seats + their `turn_out` partners + seats naming it `entry_via`; else every seat. Non-empty => seat probe nodes dropped; entry door node: Enter row per free seat it leads to. Unknown / non-switchable id => load error |
| `interactions` | object | `{}` | id -> `{node, name?, actions}`: `node` = glTF node name or list (each exactly one): a probe node each, posed (clips, part motion: parent under the leaf to follow it); server takes the first in sight + reach. Sight as door nodes, nothing excluded => node seen only from its side of its own leaf. `name` lang key, else id spelled out. [Interactions](#interactions) |
| `experimental` | bool | `false` | |
| `view_info` | object | — | [§3.3](#33-view_info) |
| `energy_info` | object | — | fuel or electricity — [§3.4](#34-energy_info), [§10](#10-fuel-and-electricity) |
| `physics_info` | object | — | [§3.5](#35-physics_info) |
| `defense_stats` | object | — | [§3.6](#36-defense_stats) |
| `armor` | object | — | [§3.7](#37-armor) |
| `storage` | object | — | [§3.8](#38-storage) |
| `addon_armor` | array | `[]` | ERA/slat mount points: [§16](#16-era-and-slat) |
| `cargo` | object | — | vehicle hold: [§17](#17-cargo-holds-and-parachutes) |
| `mount_points` | array | `[]` | [§3.9](#39-mount_points-and-mountable) |
| `mount_zones` | array | `[]` | [§3.9](#39-mount_points-and-mountable) |
| `mountable` | object | — | [§3.9](#39-mount_points-and-mountable) |
| `attributes` | object | — | per-type and required for all but `generic`, which has none — [§3.10](#310-attributes-per-type) |

- Link: synced `LINK` = wflib `Datalink` from the operator's parked body to `camera_seat` sight (`remote.link_range`, default 4000). Picture `Degrade`, `DroneCamHud` meter. Lost => inputs neutral (both sides), operator fire refused, `autonomy` body flies its program or holds. Leaving a remote UAV with the PDA in hand => its feed full screen; attack there re-CONNECTs. EMP / portable jammer => link 0 (wflib `Datalink`). wflib `drone_net` pins UAVs <= `remote.net_max_kg` (default 25).
- UAV controls: leave = `leave_vehicle` (sneak = DOWN); payload arm / safe = `arm_payload`, trigger = vehicle shoot. `free_camera` toggles on UAVs (held elsewhere): mouse turns the seat 0 sight only, heading held, Q/E still yaw. Feed lens = seat 0 `sight` socket (Mavic: gimbal camera face).
- UAVs = wflib PDA Drones app via `RemoteBody` (`uav/UavTablet`; `uav_links` component and CA app removed, no migration). Sneak + use PDA on a UAV => wflib `CHANNELS` (cap = wflib camera channel config). Feed: wflib `CameraSources`, kind `MOUNTED`, lens = seat 0 sight, else view. Entry: systems cells, ammo, fuel/charge, link; CONNECT = remote ride (side's allies, a free seat). `autonomy` => DISPATCH to it directly.

### 3.3 `view_info`

| field | type | default |
| --- | --- | --- |
| `third_person_distance` | float | `3` |
| `third_person_distance_zoomed` | float | `0` |
| `passenger_view_rot.rot_by_vehicle_in_third_person` | bool | `false` |
| `passenger_view_rot.rot_by_vehicle_in_operator` | bool | `true` |

- Boarding => first person (operator view = seat part's `view` socket); `V` / F5 cycle third person / scope; vanilla perspective pinned first person while riding. First-person eye must sit outside opaque geometry: no cockpit interior => above the skin.
- Aircraft operator view (fixed wing incl. UAVs, manned rotary): eye fixed in the airframe. Pilot mouse: fixed wing = stick (x roll, y pitch; recentres), rotary = commanded pitch / heading. `free_camera` (held; UAV toggles) turns the head, stick neutral; release recentres. Third person keeps mouse-aim.
- Rotary UAV: `V` / F5 = lens at seat 0 `sight` socket (world-frame look, horizon level, steers as third person) <-> third person; no SCOPE view. Sighted lens = scope: `switch_scope` / `magnification_change` zoom ×2 steps to `zoom_max` then back (mouse / zoom), `cycle_sight_mode`, reticle at screen centre (station may lack turn groups), range; FPV flight mode => §8.2 cameras.

### 3.4 `energy_info`

| field | type | default | notes |
| --- | --- | --- | --- |
| `energy_type` | string | `"fuel"` | `"fuel"` burns a fluid; `"electric"` holds a charge. Also accepts `electricity`, `battery`, `ev`, `fe` |
| `energy_capacity` | float | `80` | energy units. 0 = unpowered: no fuel / engine on the HUD. 1 unit = 1 kg fuel = `mb_per_unit` mB |
| `energy_consumption_per_tick` | float | `0.001` | units per tick at full power, before fuel efficiency |
| `fuels` | array | `[]` | which fluids burn and how well — [§10.2](#102-declaring-fuels). Empty inherits the default fuels (`fuel`, `gas`, `lava`) |
| `tank_capacity` | int | — | `energy_capacity` as an integer; overrides it |
| `mb_per_unit` | int | `1` | mB behind one unit. Scales fuel taken + pump rate; range, gauge, fuel mass unchanged |
| `fe_per_unit` | int | `20` | electric only: Forge Energy worth one unit, so the buffer holds `energy_capacity × fe_per_unit` FE |
| `charge_rate` | int | `4096` | electric only: ceiling on FE/t going in |
| `engine_particle_offsets` | Vec3[] | `[]` | exhaust emitters |

`energy_capacity` and `tank_capacity` are the same number. Declare one.

### 3.5 `physics_info`

SI: mass kg, force N. Per tick `Δv = F / (mass × 400)`.

| field | type | default | notes |
| --- | --- | --- | --- |
| `mass` | float | `1000` | the **curb weight**, kg. Total mass is this plus fuel plus cargo — see [§7](#7-mass-and-cargo-weight) |
| `density` | float | `8` | drives buoyancy against the displaced fluid |
| `friction` | float | ground: `0.015 m g`; else `2000` | N of rolling resistance (constant force) |
| `liquid_damping` | float | `0.1` | |
| `center` | Vec3 | `center_of_mass` socket, else volume centroid of the solid colliders (rest pose); `suspension` wheels present => y lowered halfway to their mean frame height (never raised) | centre of mass, blocks, vehicle frame. Aircraft: ahead of the main-gear box's front face, else a nose-up touch rests on the tail for good (pitch eases level only under `atan(0.5/depth)`). Inertia: uniform density over the solid colliders ([§6.5](#65-colliders)) about this point |
| `can_destroy_block` | bool | `false` | |
| `radar_cross_section` | float | `1` | detection range x; signature = area x rcs^4. Submarine deeper than the sail (waterline mark > 4 blocks) is radar-opaque; sonar unaffected. Ship noise ~ (speed/own max)^2 / (1 + depth/20) x (mass/60 t)^0.25 + machinery (x0.3 submerged) |
| `destroy_explosion_velocity` | float | `0.5` | |

### 3.6 `defense_stats`

Also valid on an individual part, where it overrides the vehicle's.

| field | type | default |
| --- | --- | --- |
| `damage_threshold` | float | `50` | not read by blasts on a vehicle with an `armor` block; flat unresolved damage below it is a bounce |
| `impact_multiplier` | float | `0.1` |
| `impact_speed_threshold` | float | `10`; aircraft `5` |
| `damage_transfer_coefficient` | float | `1` |
| `laser_resistance` | float | `1` | scales mass/armour term of wflib `LaserDamage` |

Impact: `dv` = contact-cancelled velocity (m/s). `dv > impact_speed_threshold` => `0.5 * mass_t * dv^2 * impact_multiplier` at the contact centroid (struck system included).

### 3.7 `armor`

mm RHAe vs kinetic rounds, slope included. **Every hull face zero => not armoured**: stock damage model.
- Hull face = main collider face the shot line entered through; struck point outside that box + 0.25 m => dominant vehicle axis of the reversed shot. LOS `value x wear / cos(shot, face axis)`.
- Part listed in `parts`: its faces, face = dominant axis of the reversed shot in the part's rest frame (turns with the turret).
- Precedence: bound plate > first matching zone > part faces > hull faces. Zone / part / hull values = coarse tier (bulk packs).
- Bound plate: LOS `nominal x wear / cos(shot, declared normal)`; ricochet incidence = same angle. `curved` => mesh normal.
- Ricochet owned by the round (`Threat.ricochetDeg`: AP 70, APDS 75, APFSDS 82; HESH 85): surface incidence > round angle skates unless `caliber >= nominal x overmatchTD`. KINETIC / SMALL_ARMS skate => fly on deflected (WFLib guide §29e; readout RICOCHET); others do no damage.
- F3: plate under the crosshair (face, part, zone, KE/CE, model coords at rest; bound plate: id, normal + layers, declared vs mesh incidence); F3+B: bound faces coloured by plate id, unbound by KE LOS from the camera (blue 5 mm -> red 1000 mm, grey 0). Probe (`/combinedassault ballistics probe`) prints the same plate line.

| field | type | default |
| --- | --- | --- |
| `front` / `side` / `rear` / `top` / `bottom` | float | `0` | hull, KE |
| `ce` | faces | none | vs HEAT / tandem; face 0 => KE value |
| `parts` | map part id -> faces (+ `ce`) | `{}` | part id must exist |
| `zones` | list | `[]` | first match wins |
| `plates` | map plate id -> plate | `{}` | bound by mesh materials `armor:<id>`; see below |
| `wear_floor` | float | `0.6` | fraction of the plate a fully worn region keeps |

Zone: `name`, `min` / `max` (glTF model coords, part at rest), `ke` (> 0), `ce` (0 => `ke`), `part` (listed in `parts`; absent => hull), `face` (absent => any). Measure with F3 `Model x y z`.

**Plates** (`armor.plates`, id `[A-Za-z0-9_]+`): declared normal + layers; the mesh says which faces, the def says thickness and angle.

```json
"plates": {
  "ufp":          {"slope": 82, "facing": "front", "layers": [{"mm": 50, "mat": "rha"}]},
  "turret_cheek": {"slope": 35, "facing": "front", "los": {"ke": 940, "ce": 1400}},
  "mantlet":      {"curved": true, "layers": [{"mm": 300, "mat": "cast"}]}
}
```

| key | meaning |
| --- | --- |
| `facing` | `front` / `side` / `rear` / `top` / `bottom` or azimuth deg (0 = front, 90 = -x); frame = owning part at rest; `side` mirrors by sign of the struck point's rest x |
| `slope` | deg from vertical, default 0 with `facing`; negative = normal tilted down (lower front plate); ignored for top / bottom; without `facing` => load error |
| `curved` | normal = mesh normal; excludes `facing` / `slope` / `los` |
| `hull` | `0..1`, default 1: x hull-pool damage of a shot entering here; struck system, spall ramp, crew and modules unscaled (doors, roof, glass) |
| `layers` | outermost first: solid `{mm, mat}` (real thickness along the normal) or air `{gap}` (m); a gap sits between solids (first / last / doubled / mixed with `mm` => load error). Walked as one budget (wflib `PlateWalk`). First layer may be an integral ERA array `{era, cells}` ([§16.4](#164-integral-arrays)), with `los` or solids behind it |
| `los` | published line-of-sight RHAe `ke` (+ `ce`, 0 => `ke`) at the declared slope => normal thickness `los x cos(slope)`; needs `facing`, excludes solid `layers` (an `era` layer is fine) |

- `los` converts with `cos(slope)` only; azimuth-angled plate => `los` = published x `cos(az)` so a straight-on shot reads the published figure (M1A2 cheek az 35: 940 / 1400 -> 770 / 1150; T-90 az 50: 850 / 1350 -> 545 / 865).
- Lower front plates: negative `slope`. `curved` only for real curvature (barrels): incidence from each triangle's own normal => absorb / ricochet varies across the plate.
- `mat` (`PlateMaterials`): `rha` 1.0, `hha`, `cast`, `aluminium`, `nera`, `spall_liner`, `glass` (ke 0.12, spall 3), `laminated` (ke 0.35, ce 0.4, spall 0.8); KE / CE multiply `mm`.
- Brittle plate (any `glass` / `laminated` layer): wear + chips per plate id (`PlateWear`, NBT `PlateWear`, entity data `PLATE_WEAR`), not hull region; thickness x `lerp(1 - wear, 0.2, 1)`; hit wear `max(1/6, damage / (nominal x 4))`; <= 8 chips, oldest drops; every brittle plate on the line chips (exit pane too); ricochet => no chip; hull region under a glass entry not worn. Chips drawn by `GlassChips` (rest-frame point + declared normal; curved => none). Material token `glass` on the face (`paint_glass_armor:<id>`) => shard FX.
- Gap: blasts do not chip; no repair path; no full-pane crack overlay (stars spread x1.6 at wear >= 0.66).
- Walk: solid costs `mm x ke|ce x wear / cos^slopeExp` (round-owned exponent; shaped charges read `ce`); defeated iff budget > cost. Gap: shaped charge x `1 / (1 + 0.6 gap)`, tandem exempt; small arms x yaw loss once a solid was defeated; other kinds none. Overmatch reads the outer layer. Later mesh crossings count only when plate-bound; two faces of one plate within 0.1 m = one sheet. Profile without `plates` = entry crossing only.
- Result: verdict + hull damage ramp from the entry plate alone, except a stop at a crossing <= 1.5 m behind the entry crossing (clutter / skirt over armour) => whole stack, `pen / needed` < 1 => ABSORBED / PARTIAL (twin faces: winding of a crossing is not trusted); hull pool x plate `hull`; crew and modules only when `interiorPen > 0` (PARTIAL = ramp, nothing behind); `residualPen` after every plate = the exit. Outcomes (entity-less wflib rounds, KINETIC / SMALL_ARMS only; HEAT, HE, missiles, rockets, TACZ rounds => PROCEED): `exits` => THROUGH at `speed x (residual / pen)^(1 / penExponent)`, else STOP. `post_pen` round (`fillerKg > 0`): entry plate defeated => THROUGH, goes off 0.3 m behind it (<= half the gap to the next crossing; speed floor 0.1 x), else STOP = lost.
- Spall (`Spall`): penetrator line (entry plate inner face -> where the round dies / leaves) hits occupants for `damage x residual / pen`; fan per defeated inward crossing (<= 4): energy `damage x ramp x residual / pen x layer spall`, cone 30 deg (jet 8), <= 12 fragments, occupants + modules. Stopped / PARTIAL / ricochet => none.
- No `facing`, not `curved` => normal fitted at load from the area-weighted normal of the bound faces (model frame, parts at rest) into `facing` + `slope`. Faces disagreeing (|sum| / area < 0.5) or pointing down => load error: declare `facing` or `curved`.
- Load cross-check (`PlateBinding`): every `armor:<id>` in the mesh needs an entry, every entry needs bound faces, else the load fails naming the id; `armor.plates` without a hit mesh fails.
- Bake report: `python3 tools/def_sockets.py plates <vehicle>` (mesh vs declared normal > 10 deg => exit 1). Assign faces: `asset-tools.md`.

**Warhead payloads** (wflib `BlastPayload` on the AEF; `AbstractVehicle` is a `BlastTarget`; vanilla explosions: `blast` synthesised from the radius). `VehicleBlastResolver`, one ray pass per blast per vehicle (`BlastRays`: 1024 rays, shared with the ERA / slat panels; <= 64 hull-bound samples):

| component | answer |
| --- | --- |
| `blast` | per sample ray: `hePen(kg, d) = 60 cbrt(kg) / (1 + (d / 0.6 cbrt(kg))^2)` mm RHAe vs the struck plate (`HE`, no ricochet, no slope); damage `((s^2 + s) / 2 x 7 R + 1)`, `s = (1 - d / R) x panel power`, R = 2 x size, weighted by `(1 - d / R)^2`; block cover by clip. Through => modules + occupants like a round; else the struck node's own system. Hull wears at the strongest ray (`BLAST`) |
| `fragments` | the same sample rays as `KINETIC`: pen `2.9 cbrt(g) (v / 1000)^1.43`, `v = v0 exp(-d / 80)`; damage `0.5 m v^2` kJ; each sample stands for `count x hullRays / (1024 x samples)` fragments |
| `jet` / `efp` | one walk from the detonation point along `jetAxis` (the cone gate of the AEF decides if it reaches); panels as the round's strike left them (`AddonStrikes.jet`), else `AddonStrike.resolve` from the charge; no strike pass => standoff `1 / (1 + 0.6 d)`; shaped charges do not skate; hull damage = max(round contact hit (`AddonStrikes.contact`), `2 x pen`); readout = `HitVehicleEvent` verdict |
| `hesh` | contact: `HESH` threat of `1.3 x calibre` walks the plate; `transmit` (> 0 for solid `hesh` layers, 0 behind a gap or in composite) and `interiorPen > 0` => one spall fan behind the inner face, no penetration; hull x transmit x 0.5 |
| `thermal` | seats with an open hatch (`hatchOpen`) within the radius burn and take heat |

- The round's own hit stops resolving armour on a vehicle: a shaped-charge / EFP round with a jet payload strikes with penetration 0 (wflib `Rounds.strike`) and `DamageSystem` takes it as contact only; the warhead's jet owns the verdict. Missiles gain the same armour interaction.
- Centre deeper than 0.5 m inside the main box, or `post_pen` burst behind the entry plate (`VehicleBlastResolver.interior`, size from `fillerKg`): no plate, hull x 0.5, modules by 32 rays, occupants by distance, all direct.
- Open hatch: blast also reaches the seat (line of sight along the mesh, 0.5 x blast damage); closed hatch shields. Thermite: seats within 1.5 m, 0.1 x heat.
- Wreck blast: charge of `2 x radius` size + fireball; vehicles in reach resolve it like any payload.
- Unarmoured vehicles: weighted blast damage through the old path (`damage_threshold`, core-line falloff).
- Estimates: HE pen constants, fragment pen / decay, jet damage per mm, interior shares.

Shipped plate sets: `humvee`, `fennek`, `m113`, `bmp2`, `tos1m`, `m1129`, `centauro`, `bob_semple`, `armored_dozer`, `m1a2`, `t90`, `t84`, `merkava`, `leopard_2a4`, `pzh_2000`, `gepard`; every outer hull / turret face bound, residual clutter = soft `*_fittings` / `curved` plate (`hull` 0.15, rha 4). Unbound by design: tracks, wheels, `*_back`, `interior_*`, `hit_*`, enclosed faces.
- Soft skin (doors, glass, hatches, ramps, fenders, skirts, thin sheet) `hull` 0.15; structural shell 1.
- Aircraft: coarse tiers = thin skin (2 mm RHAe, mq9 1; ESTIMATE) + glazing plates + sourced plates; all curved => no chip decals except `window` side plates:

| vehicle | plates | faces |
| --- | --- | --- |
| `a10` | `tub` rha 34 (Ti 38 x 0.9), `canopy` laminated 38 | cockpit shell below the canopy line; dark texels of node `canopy` |
| `av8b` `f22a` `f35a` `su33` `su47` `tornado` `rafale` `f16c` `b2a` `c5` `c130j` `tu95ms` | `canopy` laminated 20 | dark texels / body-mesh window faces |
| `ah64d` | `crew_tub` nera 20 (ESTIMATE, stands in for boron carbide), `canopy` + `window` laminated 40 | cockpit sides |
| `mi24` | `cockpit_side` rha 10, `canopy` + `window` laminated 40 | cockpit sides |
| `ka52` | `crew_tub` rha 17 (Ti approximated), `canopy` laminated 40 | crew tub |
| `mh60l` | `crew_seat` nera 15 (ESTIMATE), `window` glass 6, `windshield` laminated 12 | seat region |
| `ah_6` `ch47` `w3` `uh1d` `mv22` `mq9` | glazing only (`mq9` none) | no sourced armour |

- Aircraft hit modules (`tools/aircraft_hits.py`): `hit_engine_*` per real engine, `hit_fuel_*`, `hit_ammo_*`; positions = mesh features where drawn, else ESTIMATE. Engines: A-10 2, AV-8B 1, F-22 2, F-35 1, Su-33 2, Su-47 2, Tornado 2, C-5 4 (on the wings), B-2 4 (centre body), MQ-9 1, V-22 2 (nacelles), helicopters 1-2.
- Engines: thrust x mean engine pool effectiveness; stops only when every engine pool BROKEN.
- Module under a drawn wing node (`--parent wing_left`) => pool 0 when that wing pool is shed (C-5 engines + wing tanks). Jets: engines under `body` => discrete.
- Weapons on a wing: part `on_system` = wing pool; missile station whose pose lies on / <= 1.5 m under a spent wing's node box => round lost, station refuses loading (MQ-9 pylons without splitting the holder).

- Riverine (`riverine`; basis: en.wikipedia.org/wiki/Patrol_Boat,_River = PBR Mk II: GRP hull, ceramic vs .30 cal at gun tubs + coxswain, 1/4 in steel on coxswain flat): tiers 6 / 6 / 6 / top 4 / bottom 6 ESTIMATE; plates:

| plate | layer | faces |
|---|---|---|
| `cabin_side` `cabin_front` `cabin_quarter` | rha 6.35 (1/4 in, sourced) | `CABIN_*_ARMOR*` |
| `gun_tub` | rha 10 ESTIMATE (ceramic stand-in, .30 AP) | `MOUNT_*` |
| `hull_skin` | aluminium 8 ESTIMATE (no GRP material) | `HULL` |
| `deck` | aluminium 4 ESTIMATE, hull 0.3 | `DECK` |
| `jet_housing` | aluminium 6 ESTIMATE | `PROPULSION` |
| `collar` `canopy` | rha 2 / 1 ESTIMATE, hull 0.15 | inflatable tube, fabric |
| `fittings` | rha 3 ESTIMATE, hull 0.15 | rest; `FITTINGS_STERN_ARMOR.*` (degenerate) + `collider_*` unbound |

- Riverine hit nodes (pool id = `<system> <unit>`; side token for list must sit in the unit): `hit_engine` 60, `hit_fuel_{port,starboard}` 30, `hit_ammo` 30, `hit_rudder` 25, `hit_prop_{left,right}` 30, `hit_comp_{bow,left,right,stern}` 45 (health ESTIMATE; boxes below waterline y 0.18-0.36 inside the V hull, measured from `HULL` rings). 4 compartments + `sink_at` 0.6 => 3 lost sinks, 2 lost lists.
- `VehicleMobility`: `engine` / `propeller` / `rudder` pools averaged per kind (n pools: one lost = 1/n); riverine has 1 engine, 1 rudder, 2 propellers.

- Nimitz (`nimitz`; basis: en.wikipedia.org/wiki/Nimitz-class_aircraft_carrier = Kevlar over vital spaces + HY-80 / HY-100 at magazines / machinery, flight deck ~1-2 in). Tiers front 25 / side 63 / rear 25 / top 38 / bottom 30 ESTIMATE; `sink_at` 0.75, `list_max` 12 ESTIMATE (hard to sink); plates, all `curved`:

| plate | layers | faces |
|---|---|---|
| `belt` | rha 63 (HY-80 figure) + spall_liner 100 (4 in Kevlar, reported; costs 0 pen) | hull meshes, centroid z -124..117 |
| `hull_plating` | rha 25 ESTIMATE | hull meshes bow / stern, `07_SPONSONS` (flight deck overhang) |
| `flight_deck` | rha 38 ESTIMATE (1.5 in), hull 0.5 | `06_FLIGHT_DECK`, `11_JBD_*` |
| `elevator` `island` | rha 25 ESTIMATE, hull 0.3 | `10_ELEVATOR_*`; island walls up to the flag bridge (`12_ISLAND_base`, `13_BRIDGE_level_1`) |
| `bridge` | rha 12 ESTIMATE, hull 0.15 | navigation bridge and pri-fly (`13_BRIDGE_level_2` / `_3`) |
| `fittings` | rha 3 ESTIMATE, hull 0.15 | mast, radars, comms, catwalks, gun and launcher sponsons, `19_*` |
| `running_gear` | cast 25 ESTIMATE, hull 0.1 | screws, rudders |

- `decor`: `14_MARKINGS` (numerals, doors, vents over hull / island) and every `interior_*` node.
- Hit nodes (boxes ESTIMATE, below waterline inside the hull):

| pool | count | health | rha | box |
|---|---|---|---|---|
| `compartment b<1-8>_{left,right}` | 16 | 700 | 0 | 8 bays z -140..138, x 1..14, y -9..-1.8 (aft bay from -6.4) |
| `engine mmr<1,2>_{left,right}` | 4 | 800 | 63 | z -118..-68 |
| `engine reactor_{left,right}` | 2 | 1000 | 100 | z -62..-14 |
| `ammo {fwd,aft}` | 2 | 800 | 100 | z 78..108 / -138..-121 |
| `fuel jp5_{left,right}` / `hangar` | 3 | 600 / 400 | 3 | z 36..72; hangar y 8..15 |
| `propeller {left,right}_{outer,inner}` | 4 | 500 | 0 | hubs r 2.9: x ±11 z -145.5, ±4.6 z -150.5, under `04_SHAFT_*` |
| `rudder {left,right}` | 2 | 500 | 0 | under `05_RUDDER_*` |
| `optics bridge` / `mast` | 2 | 300 | 1 | bridge windows to pri-fly, under `13_BRIDGE_level_2` / `15_MAIN_MAST` |

- Flood: 12 of 16 compartments lost = 0.75 sinks; 8 one-sided = list 0.5 / 0.75 x 12 = 8 deg. Speed = mean(6 engine pools) x mean(4 propeller pools); turn = mean(2 rudders): one propeller lost = 0.75.

- Warty ships (`tools/internal/stage_warty_ships.py`: model + def + plates + pools regenerated from `~/models/warty/*_Blender_glTF.zip`; hand edits lost). Sources already at real length, no floating parts (components welded at 0.1 b), 0 junk removed; staging = root yaw +90 (bow -X -> +Z), degenerate tris dropped, tris wound against their normals flipped (narcosub 4 / 14, osa 0 / 42). Atlas 2048 x 2048 kept. Mass = displacement / 50 (nimitz / kilo ratio), speed from published kn, every figure below ESTIMATE unless a basis is named:

| ship | length | waterline / draft | speed b/t (kn) | `sink_at` / `list_max` | tiers f/s/r/t/b | plates | pools |
|---|---:|---|---|---|---|---:|---:|
| `meko_a200` | 121 (121 real) | 4.3 / 4.25 | 0.75 (29) | 0.6 / 18 | 8/8/8/6/8 | 12 | 21 |
| `visby` | 72.7 (72.7) | 2.2 / 2.2 | 0.9 (35) | 0.5 / 22 | 3/3/3/2/3 | 7 | 19 |
| `osa` | 38.6 (38.6) | 1.65 / 1.55 | 0.98 (38) | 0.5 / 25 | 6/6/6/4/6 | 8 | 25 |
| `narcosub` | 22.6 (~22) | 2.18 / 2.14 | 0.26 surf (10) / 0.15 sub (6) | 0.45 / 25 | 3/3/3/2/3 | 7 | 14 |

- Plates, all `curved`, whole mesh nodes bound (0 unbound; `def_sockets.py plates <id>` = report):

| ship | plate: layers | faces |
|---|---|---|
| `meko_a200` | `hull_plating` rha 8; `magazine_liner` rha 8 + spall_liner 25 (Kevlar liner figure from the brief); `superstructure` rha 6; `cic_liner` rha 6 + spall_liner 25; `bridge` rha 6 hull 0.3; `deck` rha 8 hull 0.5; `hangar` rha 6 hull 0.3; `gun_mount` rha 15 hull 0.3; `rws` rha 6; `launchers` rha 5; `fittings` rha 3 hull 0.15; `running_gear` cast 12 | liners = box splits of `HULL` (x +-9, y 3..10.3, z 28..48) / `SUPERSTRUCTURE` (z 5..23) |
| `visby` | `hull_sandwich` laminated 4 + gap 0.03 + laminated 4 (CFRP skins over PVC core; skins ESTIMATE); `deck_sandwich` / `superstructure` laminated 3 + gap + 3; `bridge` laminated 6; `gun_mount` aluminium 6; `fittings` rha 2; `running_gear` aluminium 8 | brittle plates: wear + chips per id |
| `osa` | `hull_plating` rha 6; `superstructure` / `bridge` aluminium 8 (Al-Mg alloy superstructure, thickness ESTIMATE); `deck` rha 4; `gun_turret` rha 10; `launcher` aluminium 4; `fittings` rha 3; `running_gear` cast 10 | |
| `narcosub` | `hull_grp` laminated 8 (GRP); `deck_grp` / `wheelhouse` laminated 6; `glazing` glass 6; `hatches` aluminium 3; `fittings` rha 2; `running_gear` aluminium 6 | |

- Pools (unit = pool suffix; compartments `<bay>_left|right` or `bow` / `stern`, boxes y below waterline, half-width = 0.8 x hull half-width from the HULL mesh): `compartment` 8 / 8 / 8 / 6 (health 110 / 75 / 60 / 25), `engine` 3 / 2 / 3 / 1, `fuel` 2 / 2 / 2 / 2, `ammo` 2 / 1 / 4 / 0 (MEKO magazines rha 10), `propeller` 2 / 2 (waterjet pairs, 4 sockets) / 3 / 1, `rudder` 2 / 2 (waterjet steering) / 3 / 1, `optics` 2 / 2 / 2 / 1, `ballast` fore + aft on `narcosub`. Order meko / visby / osa / narcosub.
- Flood: meko 5 of 8 = 0.625 sinks (4 = 0.5 survives); visby / osa 4 of 8 = 0.5 sinks; narcosub 3 of 6 = 0.5 sinks (2 survives); one side lost (3 / 3 / 3 / 2 pools) = list to that side. `engine` / `propeller` / `rudder` pools averaged per kind: one of n lost costs 1/n, all lost stops.
- Weapons: `meko_a200` `main_gun` = `cannon_127mm`; `visby` `gun_57mm` = `giat_30` (no 57 mm weapon def: stand-in); `osa` `gun_fwd` / `gun_aft` = `gsh_30_1` (AK-230 stand-in), `helm` fires `ssm_launcher` (`launcher_rack` holds 4 MEDIUM / LARGE, internal stations). RWS / VLS / canisters drawn only. Radar: `radar_surface` (`air_surface_search` meko / visby, `surface_search` osa, `radar_offset` at the drawn antenna); `narcosub` `sonar_passive`. Narcosub `submarine`: max_depth 12, crush 30 (ESTIMATE).

- Kilo (`kilo`; basis: en.wikipedia.org/wiki/Kilo-class_submarine = double hull, steel pressure hull; thicknesses unpublished, all ESTIMATE). Tiers 30 / 30 / 30 / top 20 / bottom 30; `sink_at` 0.5, `list_max` 20; plates, all `curved`, whole mesh nodes bound (`def_sockets.py plates kilo` = report):

| plate | layers | nodes |
|---|---|---|
| `pressure_hull` | rha 30 | `01_HULL_*` |
| `casing` | rha 6, hull 0.3 | `04_UPPER_DECK` |
| `sail` | rha 8, hull 0.3 | `05_SAIL` |
| `masts` | rha 4, hull 0.15 | `08_*` .. `11_*` |
| `hatches` | rha 10, hull 0.15 | `20_*` `21_*` |
| `control_surfaces` | rha 12, hull 0.1 | `12_*` .. `15_*` planes + rudders |
| `fittings` | rha 3, hull 0.15 | `06_SAIL_fixtures`, `18_*`, `23_*`, `24_*` |
| `running_gear` | cast 15, hull 0.1 | `16_PROPELLER`, `17_SHAFT_fairing` |

- Unbound decals: `07_*`, `17_HULL_white_markings`, `19_*`, `22_*` => tier value.
- Pools (boxes y -2.9..2.6 inside the pressure hull, half-width = 0.8 x hull half-width; left = +x), health ESTIMATE:

| pool | count | health | box z / note |
|---|---:|---:|---|
| `compartment {fwd,mid,aft}_{left,right}` | 6 | 90 | 10..34 / -12..10 / -33..-12 |
| `engine {diesel,electric}` | 2 | 80 | -22..-12 / -32..-23 |
| `propeller main` | 1 | 50 | under `16_PROPELLER` |
| `rudder main` | 1 | 40 | under `14_*` / `15_*` |
| `fuel tanks_{left,right}` | 2 | 60 | -10..8 |
| `ammo torpedo_room` | 1 | 80 (rha 10) | 18..33 |
| `optics periscope` | 1 | 20 | on `10_MAST_periscope`, above waterline |
| `ballast {fore,aft}` | 2 | 80 | y -4.2..-3.0; 12..32 / -30..-12 |

- Flood: 3 of 6 compartments = 0.5 sinks; one side lost = list. One engine of 2 lost = speed 0.5; propeller or rudder lost (1 pool) = speed / turn 0. Gametest `KiloSystemsGameTest`.

- Added panes (`mh60l` `ah_6` `mv22`): source meshes had no glass there (open frames); quads measured from the silhouettes, tint material `glass_armor:<id>`; positions approximate. Gap: blasts do not chip glazing-only sets; `ah_6` side bubble, `mh60l` side windows unmodelled. `ch47`: every pane modelled (`windshield`, `window`).
- Slope: mesh value declared (M1A2 glacis 75 / T-90 UFP 63 / T-84 glacis 78.5 vs real ~82 / 68 / ~68); lower front plates negative.
- Estimates (no public figure): Humvee hood / fender / roof / rear / floor, M1A2 `hull_nose` / `turret_side` / `turret_roof` / `turret_bustle` / `turret_rear`, T-90 `lfp` 115 / hull roof / belly, M1129 + Centauro plate mm (tuned to the coarse tier), Bob Semple roof / belly / turret, Merkava 4 all plates (public turret front 600-1030 / 750-1340 disagrees with 250-300 / 450-500), T-84 base los = published totals x ~0.7 KE / 0.5 CE.
- T-84 ERA = `kontakt_5` stand-in for Nozh / Duplet. Humvee glass laminated 40 (EN 1063 BR6), `window` panes in the 4 door nodes. M113 aluminium KE x 0.35: 44 side, 38 front / rear, 28 roof / belly / ramp / hatch.
- Zones deleted (plates cover them); no shipped vehicle uses `zones`.

Sources: theworldwars.net protection table (M1A2 SEP turret 940-960 / 1320-1620, glacis 560-590, LFP 580-650), Wikipedia T-90 / T-72 / T-80 / T-84 / Stryker / Centauro / M113, armorsite T-80U (T-84 row), inetres M113.

- Wear per region (6 faces of the main collider x 3x3 cells, `HullWear`); thickness `nominal x lerp(1 - wear, wear_floor, 1)`. Hull health no longer thins armour.
- Region durability `4 x nominal mm` points; every positioned hit adds `damage x share`: rounds 0.3, blasts 0.2 (+50% to same-face neighbours), thermite 1.2 (+35%), collisions 0.05 (+50%), other 0.2.
- Probe: node per worn face (lowest cell %); "Patch armour" = one 25% band off the face, hull tool, 3 s.
- Thermite (WFLib `ThermalAttackEvent`): hull point nearest the charge takes `heat` as `combinedassault:thermite` (no threshold, no armour answer, struck system); charge low and outboard under a track => that track x1.5.
- Barrel charge: weapon part with a member >= 75 mm (round in it, else reload default) => muzzle probe node while a thermite charge is carried; 1.5 s to drop it in. After its fuse: part health 0, sparks out of the muzzle, `LOADER` seat occupants burn (`combinedassault:breech_fire` passes `protect_passenger`).

### 3.8 `storage`

| field | type | default | notes |
| --- | --- | --- | --- |
| `slots` | int | `54` | **any count from 0 to 9999.** `0` means no hold at all |
| `cargo_mass_per_kg` | float | `1` | physics kg per kg carried; `0` opts out of load-dependent handling |
| `max_payload` | float | `0` | cargo kg; past it engine output × `1/overload²`, HUD `OVERLOADED n%`; `0` = no limit |

- Open: hull probe node "Open storage" (on foot); sneak + empty-hand click (not UAVs); wreck: any click. Ride-inventory key over a UAV link: refused.
- Screen sized to the hold (5 slots = one row of 5, 54 = six rows); deeper => widens in steps of 9 columns, then scrolls (wheel, shift = window, bar drag). Shift-click fills the whole hold.

`cargo_fill` box (open beds only; any number, each shows the whole hold):

- Empty node, +Y up, floor = box bottom: `socket_<name>` with `combinedassaultRole` `cargo_fill`, translation = centre, scale = full size.
- Fill = occupied slots / slots: heap peak = that share of the box height, full = flat at the box top. Rail wagon loader drops onto it (first box).
- Drawn: up to 4 item kinds (largest shares), block models stacked, others strewn; items drawn by code => barrel. Hidden past 128 blocks and on wrecks.

Changing `slots` on a pack that is already in a world resizes existing vehicles on load. Growing
keeps everything; shrinking drops whatever no longer fits rather than spilling it into the world.

### 3.9 `mount_points` and `mountable`

A **mount point** is a declared bracket on this vehicle where another vehicle can be bolted down —
a mortar on a pickup bed. This is not the same as a deck: a deck is geometry another vehicle parks
itself on and can be shaken off, whereas a mount is stated by the pack and holds through the engine
starting, someone taking the controls, and the vehicle being shot. Only an explicit unmount, or the
carrier being destroyed, releases one.

`mount_points[]`:

| field | type | default | notes |
| --- | --- | --- | --- |
| `id` | string | `""` | unique within the vehicle; also what a mounted vehicle records to find it again |
| `offset` | Vec3 | `[0,0,0]` | where the mounted vehicle's origin sits, in the carrier's frame |
| `yaw` / `pitch` / `roll` | float | `0` | facing relative to the carrier, in degrees |
| `accepts` | string[] | `[]` | vehicle ids, or `#tag` to match a tag the mountable declares. Empty accepts anything mountable |
| `max_mass` | float | `0` | heaviest `physics_info.mass` this point takes; `0` is no limit |

`mountable`:

| field | type | default | notes |
| --- | --- | --- | --- |
| `enabled` | bool | `false` | opt-in. A vehicle that says nothing cannot be mounted anywhere |
| `tags` | string[] | `[]` | names a point can match with `#tag` |

Placing: hold the vehicle's spawn item and right-click the carrier while looking at the point. The
point has to be within about 2 blocks of your line of sight, so two brackets a block apart are still
two brackets. Removing: sneak and right-click the *mounted* vehicle with an empty hand: it comes back
as its spawn item with state kept (creative: no item); refused while crewed.

`mount_zones[]` — free placement inside a bed; point filters as above, `id` unique across points and zones, no `#`:

| field | type | default | notes |
| --- | --- | --- | --- |
| `min` / `max` | Vec3 | `[0,0,0]` | corners, carrier frame; origin sits on `max.y` |
| `slots` | int | `1` | max mounts; ids `<zone>#<k>`, lowest free `k` |
| `accepts` / `max_mass` | | | as `mount_points` |
| `snap` | float | `0.1` | origin grid from `min`, blocks |
| `yaw` | float | absent | fixed facing; absent => faces the placing player |
| `clearance` | float | `1` | min horizontal distance between two origins |

Aim = look ray meets the plane `y = max.y`; hit clamped into the box, refused > 2 blocks outside. Saved
`<zone>#<k>` relinks to the zone by id, origin re-clamped; zone gone => mount dropped.
Mounted mass adds to the carrier's `cargoMass`. Mounted => own `storage` inert: container methods delegate to the carrier chain root's hold (none => size 0); own stacks stay empty. `pickup` refused while own stacks non-empty (`holdsItems`); a mounted vehicle holds none. Carrier destroyed => mounts released; a wreck takes none.

A mount is written into the mounted vehicle's save data and re-established when its carrier turns up
again after a reload. Mounting a vehicle onto something it is already carrying is refused.

A mounted vehicle keeps ticking its fuel and power even though its physics are off, so an emplaced
weapon can spin up its traverse and fire. What it does not do is solve movement — its pose is the
carrier's.

#### Worked example: SPG-9 on a carrier deck

`spg9` ships `"mountable": {"enabled": true, "tags": ["emplacement"]}`; no shipped land carrier has a point. Carrier side:

```json
"mount_points": [
  { "id": "rear_deck", "offset": [0, 1.78, -1.7], "accepts": ["#emplacement"], "max_mass": 200 }
]
```

`offset` y = deck top (SPG-9 origin = tripod feet).

Pickup bed: `"mount_zones": [{"id": "bed", "min": [-0.9,1.2,-2.4], "max": [0.9,1.2,-0.2], "slots": 2, "accepts": ["#mortar", "#tripod"], "max_mass": 250}]`;
`tripod` tag: `spg9`, `at_tripod_sit`, `at_tripod_prone`, `at_tripod_stand` (traverse y 1.4: clears Ural bed wall); `mortar`: `m252a1`.

### 3.10 `attributes`, per type

**`wheeled_vehicle`**

| field | type | default |
| --- | --- | --- |
| `brake_force`, `forward_force`, `backward_force` | float | — | N |
| `max_speed_forward`, `max_speed_backward` | float | — |
| `turn_step`, `max_turn` | float | — |
| `steer_fade_speed` | float | `max_speed_forward` | b/t where steering = 1/2; above holds 1/2 |
| `track_size` | float | `0.1` |

**`tracked_vehicle`**

| field | type | default |
| --- | --- | --- |
| `brake_acceleration`, `forward_acceleration`, `backward_acceleration` | float | — |
| `max_speed_forward`, `max_speed_backward` | float | — |
| `turn_acceleration`, `max_turn` | float | — |
| `track_size` | float | `0.3` |

- Tracked `physics_info.friction`: all of it while turning, braking, coasting; under power straight ahead only rolling resistance 0.04 `m g` (fades over 0.5 s).
- Wheeled steering lever: body length -> wheel span as lock builds up on the level (tighter); body length above 0.3 blocks/tick and on tilted ground.
- Tracked / wheeled hull refused a turn about its centre => turns about a corner.

Both ground types: `engine_power` (float, kW, default 0 = none). Drive force = `min(force, P / v)`, both directions (tracked: acceleration x pack mass x load); full force below `P / force`. Rated against pack `physics_info.mass`: pack mass below real => scale power by the same ratio (power-to-weight decides climb speed `P / (m g sin a)` and acceleration).

Both ground types also take a top-level `landing_gear_part_id` where applicable.

**Half-track** = `wheeled_vehicle` + `combinedassault:track` rear units + steered `suspension` front wheels; `display.track` as tracked.

- Track part `max_health` > 0 + `detachable: false`: destroyed => rows lift (side drags), mobility 0. `detachable: true` => pops off as debris.

**`transmission`** (both ground types, in `attributes`; absent => direct drive)

| field | type | default | notes |
| --- | --- | --- | --- |
| `shift` | enum | `automatic` | `automatic`, `manual`. Server `transmission.automaticOnly` => all automatic. Manual with a non-player driver (autopilot, NPC) shifts itself |
| `gears` | float[] | *required* | forward ratios, first first, strictly descending |
| `idle_rpm`, `max_rpm` | float | `700`, `3400` | |
| `shift_ticks` | int | `6` | clutch open (no drive) per shift |
| `lever` | `[x, z]`[] | none | degrees per position R, N, 1..n (length = gears + 2) |

- Gear g: top speed = `max_speed_forward * gears[last] / gears[g-1]`; drive = forward force / acceleration x `gears[g-1] / gears[0]`. R = `max_speed_backward`, backward force / acceleration. rpm = idle..max over 0..gear top; rev limiter at top.
- Automatic: W / S = throttle / brake by travel; stopped, the other pedal selects R / 1; upshift > 0.9 gear top, downshift < 0.8 lower gear top. Manual: W throttle (in R: backward; stopped in N: selects 1), S brake; `shift_up` / `shift_down` (default `]` / `[`, or Ctrl + wheel); R only while stopped. Throttle off in gear => engine braking 15 % of brake. Handbrake (`up`, Space): wheeled only.
- Synced: gear, pedals (throttle / brake / handbrake), rpm (as engine speed, audio `RPM`).

**`track_slip`** (tracked, in `attributes`; absent => tracks never slip)

| field | type | notes |
| --- | --- | --- |
| `drive_grip` | float > 0 | mu: static drive budget `drive_grip * G * share` (blocks/tick per tick; share = wheel-borne weight fraction, 1 afloat) |
| `kinetic_ratio` | float, 0 < r < 1 | budget while slipping = r x static |

- Per-tick drive gain above the budget => slipping on r x static; ends when gain < 0.9 x static. Belly-borne drive (`0.5 * drive_grip * G * bellyShare`) adds outside the cap. Braking uncapped.
- Slipping: yaw x `sqrt(1 - r^2)`. Synced `TRACK_SLIP` (0..1 lost drive fraction); slipping flag + `TRACK_SLIP` in the prediction snapshot.

**`wheelspin`** (wheeled, in `attributes`; absent => drive never limited by grip)

| field | type | default | notes |
| --- | --- | --- | --- |
| `drive_grip` | float | `0.8` | drive budget = `drive_grip * G * wheel load share * driven-wheel load fraction`. Lateral grip x 0.3 under handbrake |
| `kinetic_ratio` | float | `0.7` | spinning: delivered = ratio x budget; ends when demand <= ratio x budget |
| `handbrake_hold` | float | `0.8` | handbrake decel, G x wheel share x locked-wheel load fraction, never reverses. Present => replaces the legacy 2 %/tick handbrake drag |

- Wheels = `suspension` parts: `driven` (propels; none true => all) and `handbrake` (locked; none true => all), load fraction = spring force (`spring_stiffness * compression`, grounded + alive wheels; no load => unit count). Destroyed wheel => no drive / hold.
- Half-track: `track` parts take the same flags (steering wheels `driven: false`, belt `driven: true`). Tracked vehicles: no flags; `track_slip` budget = whole-vehicle track contact share, no handbrake.
- Load estimate: flat Humvee sum(k*c) ~ 0.9 m g, 1-block pad under the front axle shifts rear fraction 0.49 -> 0.40. Gap: 2-wheelers have no lean/balance model, so a motorcycle needs that separately.
- Handbrake: drive through locked wheels lost; locked wheel turns only if its drive share > `handbrake_hold * G * share` per unit load => 4 driven + 4 locked stands, rear-only driven + locked spins in place.
- Spinning: lateral grip + yaw cap scaled `sqrt(1 - (drive / lateral budget)^2)`; belly drive outside the cap. Synced `WHEEL_SPIN` (+-1), `driven_wheel_rotation` binding source (as `wheel_rotation`, param = radius) runs +0.4 b/t past ground speed while spinning. Tyre squeal: spinning, handbrake while moving, or sideways slide > 1.5 x grip.

**`rotary_wing_vehicle`** — plus top-level `landing_gear_part_id`

| field | type | default | notes |
| --- | --- | --- | --- |
| `main_rotor_force` | float | `13720` | N |
| `ceiling` | float | `256` | server `heightCaps = false` => ignored |
| `x_rot_speed_acceleration` / `_max` | float | — | pitch rate authority and cap |
| `y_rot_speed_acceleration` / `_max` | float | — | yaw |
| `z_rot_speed_acceleration` / `_max` | float | — | roll |
| `max_air_speed` | float | — | blocks/tick; drag reaches it at 20° nose-down |
| `fast_roping` | bool | `false` | |
| `fast_roping_door_id` | string | — | |
| `acro` | object | absent | acro control; absent means the stock helicopter model — [§8](#8-multirotor-and-fpv-flight) |
| `multirotor` | object | absent | multirotor force law replaces `main_rotor_force`/aero — [§8](#8-multirotor-and-fpv-flight) |

**`fixed_wing_vehicle`** — plus top-level `landing_gear_part_id`, `airbrake_part_id`, `thrust_part_id`

| field | type | default |
| --- | --- | --- |
| `thrust` | float | `8000` | N |
| `thrust_k` | float | `1.5` |
| `ceiling` | float | `512` | server `heightCaps = false` => ignored |
| `x_rot_input_step` | float | `0.2` |
| `y_rot_input_step` | float | `0.5` |
| `z_rot_input_step` | float | `0.2` |
| `air_drag_k_min` | float | `2` | N per (b/s)² |
| `air_drag_k_max` | float | `8` | N per (b/s)² |
| `lift_to_drag_k` | float | `6` | lift coefficient at AoA 10° = `lift_to_drag_k + 20/angle_of_attack_max`; linear, 0 at AoA −3°, past `angle_of_attack_min/max` decays e^−excess |
| `angle_of_attack_min` | float | `-10` |
| `angle_of_attack_max` | float | `25` |
| `x_rot_input_drag_k` | float | `1` |
| `y_rot_input_drag_k` | float | `0.25` |
| `z_rot_input_drag_k` | float | `0.125` |
| `turn_rate_by_speed` | float | `0.4` |
| `x_turn_rate` | float | `2` |
| `y_turn_rate` | float | `3` |
| `z_turn_rate` | float | `8` |
| `directional_stability` | float | `1` | fin share of weathercock + side force; rest flown by drag rudders: ≤ `y_turn_rate`, drag as yaw input (`y_rot_input_drag_k`). Flying wing ~`0.2` |
| `propeller_speed` | float | `0` | m/s; `thrust` holds to this airspeed, then × `propeller_speed` / airspeed (constant power) => top `∛(thrust·propeller_speed/k_min)`. `0` = jet |
| `propeller_wash` | float | `0` | m/s; slipstream over the tail at full power, added to airspeed for pitch / yaw authority (`turn_rate_by_speed`). Pusher: `0` |
| `vtol_turn_rate` | float | `0` | hover pitch/roll floor: share of `x/z_turn_rate` × power × \|sin(thrust part pitch)\| (reaction controls); needs `thrust_part_id`. Thrust part past 45° down, airborne, throttle keys idle: throttle trims to hold height. Hover: `thrust` > 9.8 × mass |
| `float_hull` | object | absent | seaplane; blocks: `waterline` (origin Y -> water at rest, full weight), `draft` (waterline -> keel), `length`, `beam` (outer width, both floats), `hull_beam` (one float of a pair; `0` = single hull). Resistance peaks at 0.16 × weight near 0.4 × lift-off speed: less thrust => never planes |
| `vortex_offsets` | Vec3[] | `[]` |
| `exhausts` | array | `[]` | jet nozzles, client effect only; entry keys below |
| `aerobatic_smoke_offsets` | Vec3[] | `[]` |

`exhausts` entry (vehicle frame):

| key | type | default | |
| --- | --- | --- | --- |
| `offset` | Vec3 | required | exit centre |
| `radius` | float | `0.5` | exit radius; scales glow, plume, smoke |
| `direction` | Vec3 | `[0,0,-1]` | flow |
| `pivot` | Vec3 | none | present => `offset`, `direction` turn with the `thrust_part_id` part's pitch about local X through this point |
| `heat` | float | `1` | nozzle glow share; `0` = cold fan air |
| `smoke` | float | `0.2` | smoke / haze density; `0` = none |

- Afterburner flame + light: throttle > 100, reachable only with `thrust_k > 1`.

- `rotor` systems (props, proprotors): `thrust` × Π effectiveness. Drawn under a part frame => part hit, no pool: tilting rotors = body nodes posed by script (`mv22`).

Takeoff, gear down, full fuel (m = mass + fuel, v in m/s, k(θ) = k_min + (k_max − k_min)·sin θ):
- ground cap `v² = (thrust − friction) / (k_min·(1 + gear drag_k))`; liftoff at 10° `v² = 9.8·m / (k(10°)·(lift_to_drag_k + 0.8))`. Liftoff ≥ cap => never leaves the ground.
- Upstream jets: `k_min ≈ m/700`, `k_max = 4·k_min`, `friction = 2·mass` => 150–300 block roll, top `√(thrust/k_min)` 60–87. `friction` is a constant force => thrust/weight < ~0.45 needs less than `2·mass` (B-2, C-5, A-10).

#### `walker`

| field | type | meaning |
| --- | --- | --- |
| `acceleration`, `brake_acceleration` | float | b/t² at curb weight |
| `max_speed_forward`, `max_speed_backward` | float | b/t; feet short of ground or reach => slower, down to 0 |
| `turn_acceleration`, `max_turn` | float | °/t², °/t |
| `trot_speed` | double | b/t; faster => `trot_group`, else `walk_group` |
| `stride`, `extent` | double | longest step; farthest foot from its home |
| `climb`, `clearance` | double | rise per stride, paces slopes only, ledge height limited by `leg` `length`; swing height over the ground passed |
| `foot_radius` | double | ledge margin of a foothold |
| `min_step_ticks`, `max_step_ticks` | double | step duration |
| `raise`, `crouch` | double | body height range above / below standing, Space / Shift; low => short steps, none in the last fifth |
| `tuck` | double, `park` | highest a foot folds up from standing |
| `park` | double | drop below standing with no driver, for boarding; a driver with power => back up, no steps until then |
| `body_slope` | double, `0.75` | share of the ground's slope the body takes |

**`satellite`**

| field | type | |
| --- | --- | --- |
| `panels` | part ids | each lost one takes its share of the solar charge; `switchable` ones open in orbit |
| `dish` | part id | lost => contact only near overhead |
| `instrument` | part id | lost => no payload |

Hull health = the bus: 0 => destroyed, lost parts alone never are. Parts need a low `defense_stats.damage_threshold`.

---

## 4. Parts

`parts` is a flat list. Each entry has a `type` and then the fields of the base part plus whatever
that type adds — there is no nested `data` object.

### 4.1 Part types

| `type` | what it is |
| --- | --- |
| `combinedassault:generic` | a plain part; seats are generic parts with `is_seat` |
| `combinedassault:switchable` | a part with an on/off state; probe node like `door` |
| `combinedassault:rotatable` | a part that turns; adds `rot_info` |
| `combinedassault:door` | adds `door_for_seat_id`; probe node (look + use / G, on foot) at its drawn bounds centre; shown + toggled (server too) only with no drawn surface of another part > 0.05 m short of it on eye -> node, or eye within 1 m (`VehicleHits.probeReaches`); named by an `interactions` `toggle` => that node instead; part click never toggles; destroyed = jammed. Boarding shuts it: seat's own door at once; `entry` come through (hatches too) at once, or up to 5 s later while a seat it leads to is free and a player on foot is within 5 m; no `entry` => same for the seat's `doors`, hold door excepted. Node name: `name` if a lang key, else `part.combinedassault.<id>`, else id spelled out |
| `combinedassault:landing_gear` | adds `drag_k` |
| `combinedassault:airbrake` | adds `drag_k` |
| `combinedassault:flaps` | notched deflection = part xRot; §4.6 |
| `combinedassault:control_surface` | part xRot follows pitch / roll / yaw input; §4.6 |
| `combinedassault:weapon_bay` | a bay that opens before its weapons fire |
| `combinedassault:missile_holder` | a pylon; adds `accepts`, `capacity` |
| `combinedassault:weapon` | a crewed weapon station |
| `combinedassault:auto_weapon` | an automatic one |
| `combinedassault:radar` | adds the radar block |
| `combinedassault:sensor` | generic part, defaults `component` `sensor`, `is_seat` / `detachable` false: camera, receiver, fire computer ([§6.6](#66-hit-geometry) `sensor`) |
| `combinedassault:thrust` | a steerable thrust source; takes `rot_info`. Pitch -90 = thrust up; pilot steps it 5° per functional up/down |
| `combinedassault:variable_sweep` | wing whose yaw follows airspeed; `rot_info` speed; its bone's hull/hits turn with it |
| `combinedassault:linked_hinge` | bone swung open while another switchable part is on (ramp with its doors); `rot_info` speed |
| `combinedassault:rope` | a winch; adds `max_length` |
| `combinedassault:suspension` | sprung wheel; `part` frame = wheel, its parent frame the sprung one; probe = the frame's colliders |
| `combinedassault:leg` | walker leg; `part` frame = foot (child of the body), non-solid colliders, bottom = sole; `thigh` -> `shin` posed by IK, drawn and hit as this part |
| `combinedassault:track` | track geometry and a `suspension` of its own; adds `tracks`, `track_width`, `road_wheels` |
| `combinedassault:payload` | drone ordnance hardpoint |

### 4.2 Fields every part has

| field | type | default | notes |
| --- | --- | --- | --- |
| `id` | string | *required* | unique within the vehicle |
| `name` | string | `part.combinedassault.default_name` | translation key |
| `max_health` | float | `-1` | `-1` means it cannot be destroyed separately |
| `defense_stats` | object | inherits | as [§3.6](#36-defense_stats) |
| `component` | string | inferred from `id`/type | a system kind ([§6.6](#66-hit-geometry) table); `generic`/`crew` = not a system |
| `on_system` | string | none | hull pool id this part rides (`left wing`); pool 0 => part BROKEN (no fire, effectiveness 0); `landing_gear` => feet dropped (gear key moves every `landing_gear` part; several need a hull body). Unknown id => error on use |
| `render_bone` | string | `suspension`: its `part` frame node; else none | glTF node that is this part: hidden when detached (drawn by the part entity instead); suspension travel moves it |
| `detachable` | bool | `true` | may be blown off as its own entity; `suspension` at 0 health on a live vehicle pops off, repair refits |
| `is_seat` | bool | `true` | **defaults to true** — a part that is not a seat must say so |
| `dismount_offset` | Vec3 | none | |
| `pose` | string | driver seat: `drive` (`pilot` on aircraft); else `sit` | rider pose: `sit` / `drive` / `pilot` / `stand` / `kneel` / `recline` (tank driver, ~70 deg back, fits 0.9 m hull height; `assets/combinedassault/animations/seat_*.glb`, AHF pose set: drawn = hit rig); unknown => load error |
| `protect_passenger` | bool | vehicle `protect_passenger` | seat override; `false` on exposed stations (shipped `stand` seats) => AHF rig hits land |
| `passenger_can_use_item` | bool | `false` | |
| `sensor` | string | none | seat: weapon part id whose sight it looks through and slews (SCOPE; WSO); fires nothing; reticle = boresight. Spotter seated => owner's SCOPE view-only, other views stop aiming it. `crew.required` => only this seat aims the station (empty => holds); station seat fires (SPG-9: `sight` aims, `gun` fires + loads) |
| `hatch` | string | none | seat: switchable part id; boarding refused (probe node unavailable) until on + its clip run out; seat switch into / out of it opens it, moves once open (closed again / jammed => dropped / refused). Unknown / non-switchable id => load error |
| `turn_out` | string | none | seat: its turned-out seat (a seat with `hatch`); `turn_out` key (`.`) moves between them; turning in closes the hatch unless another occupied seat has it. Unknown / hatchless id => load error |
| `ride_frame` | string | node-only | part-less seat: its `seat` socket rides another part's frame (turret) => seat, view, periscope, look clamp and operator yaw follow that frame. Derived from the socket |
| `entry_via` | string | none | seat: `entry` part that also leads to it without gating it (gunner boards through the commander hatch). Unknown / non-switchable id => load error |
| `doors` | string[] | none | seat, vehicle without `entry`: switchable part ids; boarding refused until one is on + clip run out, destroyed or gone, or the rider stands inside in sight of the seat (≤ 6 m). `door_for_seat_id` doors join it. Seat switch to / from a seat without doors opens the first, moves once open, shuts it. Unknown / non-switchable id => load error |
| `blocked_by_zone` | string | none | seat: `mount_zones` id; boarding / seat switch refused server-side while a vehicle is mounted in it (`<zone>#k`); seated rider stays; Enter node still drawn client-side (mount id unsynced). `/ride` bypasses |
| `periscope_yaw` | float | `45` | seat: periscope / binocular look limit, ± deg about the hull (`180` = all round) |
| `periscope_zoom` | float[] | `[1]` | seat: magnification steps (`switch_scope` cycles). `length > 1` without a `sight` socket => binoculars: same toggle, eye = seat `view` |
| `periscope_depth` | float | none | seat, ship: deepest `depth` (blocks) the periscope works; deeper => toggle falls back to the seat view. Any OPTICS cell `failed` on the vehicle => same |
| `enclosed` | bool | `false` | ship seat inside a watertight hull (eye under the waterline, `kilo`): rider's air refilled surfaced as well as submerged; client, own seat view (not periscope / scope / third person): no water overlay, water fog or underwater FOV, hull drawn with block light >= 11. Water surfaces are not masked: keep the room's ceiling under `waterline` |
| `view_hide` | string[] | `[]` | seat: base-model nodes (subtree) hidden while its rider is in first person. Each drawn subtree wholly within 1.5 m of one of the seat's `seat` / `view` / `sight` sockets, else load error. Last rung after an eye move (`/combinedassault camaudit`, `SightlineGameTest`) |
| `crew_roles` | enum[] | derived | `driver`, `gunner`, `commander`, `loader`; gate stations under server config `crew.required`; driver seat always. Absent => seat 0 `driver` (+ `gunner` if a weapon station), other weapon seat `gunner`, else `commander`. Driver = first occupied `driver` seat (`crew.required` off: none occupied => seat 0 drives too); boarding takes an empty `driver` seat first; free seat probe node boards that seat |
| `display_id` | id | — | |
| `display_offset` | Vec3 | — | |
| `mounts` | object[] | `[]` | `{"model": glTF id, "node": vehicle glTF node}` each: separate models carried by the part (e.g. shield on the yaw node + gun on the pitch node). Grafted under `node`: drawn (own instance, vehicle paint), hit ([§6.6](#66-hit-geometry)), sockets read ([§6.7](#67-sockets)). Unknown/duplicate `node` => load error. Kit mounts: added by `hardpoint` ([§21](#21-hardware-kits)), never authored. Mount clips appended to the vehicle's ([§6.4](#64-part-clips) naming), driving the mount instance |
| `sub_part_unit_ids` | string[] | `[]` | parts carried by this one. Carried `sensor` / `ammo` / `electrical` parts gate only their carrier; carried-by-nothing ones gate every station |

### 4.3 `rot_info` — `rotatable`, `weapon`, `auto_weapon`, `thrust`

| field | type | default |
| --- | --- | --- |
| `x_rot_speed` / `y_rot_speed` | float | `0` |
| `x_rot_max` | float | `90` |
| `x_rot_min` | float | `-90` |
| `y_rot_max` | float | `+MAX` (free traverse) |
| `y_rot_min` | float | `-MAX` | arc may cross ±180 (rear mount `110`..`250`) |

- Limits also from frame node keys ([§6.7](#67-sockets)): `x_rot_*` on the `pitch` frame (none: `part`), `y_rot_*` on the `part` frame. Json wins.
| `x_rot` / `y_rot` | float | `0` | resting angles |
| `need_power` | bool | `true` |

### 4.4 Weapon stations — `weapon`, `auto_weapon`

| field | type | default | notes |
| --- | --- | --- | --- |
| `weapons` | array | `[]` | see [§4.5](#45-the-weapons-list); with `hardpoint` => load error (kits bring them) |
| `hardpoint` | object | absent | swappable gun kits, fitted in the field: [§21](#21-hardware-kits) |
| `bolts` | array | none | each `{"offset": Vec3, "barrel_length": float, "x_rot": float, "y_rot": float}` — the muzzles |
| `ammo_capacity` | int | `-1` | `-1` is unlimited |
| `firing_mode` | enum | `ripple` | `ripple`, `salvo`, `full_salvo` |
| `cold_launch_time_tick` | int | `0` | ejects before ignition when non-zero |
| `cold_launch_velocity` | Vec3 | `[0,-1,0]` | |
| `parent_weapon_unit_aim` | bool | `false` | slaved to the parent station's aim |
| `operator_on_weapon_unit` | bool | `true` | |
| `lock_sensor_type` | enum | `none` | `none`, `ir`, `rf`, `eo`, `loc`, `ccip`. `loc`: no shot until coordinates are entered (`N`) |
| `indirect_fire` | object | absent | absent => direct fire only. `{}` enables laying ([§9](#9-indirect-fire)); `map` (`false`): operator orders fire missions on the map; `launch_elevation` (`45`): degrees up a self-guided round leaves at |
| `air_defense` | object | absent | interceptor launcher: hull node settings, automatic interception, `R` lock pick ([§18](#18-air-defence)) |
| `vehicle_ai` | object | absent | unmanned acquisition + fire, any weapon ([§18.1](#181-vehicle-ai)) |
| `optical_sight_type` | enum | `none` | `none`, `operator`, `optical_scope`, `crt`. `crt` scope => WFLib `wf_cam_optical` chain; a UAV gets it in every non-third-person view |
| `with_stabilizer` | bool | `false` | |
| `with_focus_locker` | bool | `false` | |
| `with_thermal_imager` | bool | `false` | `crt` only; WFLib `wf_cam_thermal` chain |
| `loading` | enum | `self` | `self`, `autoloader`, `manual`; read only under `crew.required`. `manual`: no `loader` aboard => no reload; two => reload * `crew.loaderReloadMultiplier`. `autoloader`: loader aboard => reload * `crew.loaderReloadMultiplier`. Loader aboard on either => ammo type (multi switch) is the loader's, cycling every served station |
| `with_night_vision` | bool | `false` | `crt` only; WFLib `wf_cam_intensifier` chain (image intensifier) |
| `with_ir` | bool | `false` | `crt` only; WFLib `wf_cam_ir` chain (active IR: own illuminator, sees through smoke). Illuminator synced per seat (`AbstractVehicle.IR_SIGHTS`) => other players' goggles see it. Cycle key: optical -> thermal -> night vision -> IR, unfitted skipped |
| `zoom_min` / `zoom_max` | float | `1` / `8` | |
| `crosshair_style` | enum | `circle` | `none`, `circle`, `square`, `cross`, `big_cross` |
| `handling` | enum | `remote` | `manual`: operator's own recoil, aim kicked by round momentum (`backblast` => x0.1), recovers; `remote`: visual jolt only. Local operator, client only. `manual` + `sight` socket + (`operator` sight or `optic`) => SCOPE = ADS: eye operator view -> `sight` (rides the pitch frame) over 0.25 s, world FOV / `zoom` x `max(1, fov / 70)`; `magnification_change` (RMB) tap toggles, hold = x1.4 zoom (MineAssault controls) |
| `optic` | object | absent | ADS picture-in-picture on the `sight_lens` mesh (WFLib `PipLens`): `zoom` float[] non-empty (magnification levels, vs the surrounding view), `reticle` RL png (absent: duplex), `reticle_size` MOA (`<= 0`: lens fill), `reticle_zoom` (second focal plane), `mask` RL png, `eye_relief` m (absent: `sight` -> lens; field stop = lens radius / it), `objective` m (picture pass origin ahead of the eye; clears the kit's own mesh, Flywheel-drawn => not hideable) |
| `rangefinder` | object | absent | `{mode, max_range}`. `mode` `zero` (default): tap `rangefinder` key (`/`) => reading along the sight, whole m, shown 5 s (`LRF`); DIRECT => zero := reading (refused past round / elevation limit). `info`: reading only (commander cupolas). `max_range` m (`4000`); no hit / beyond => `----`. PgUp/PgDn from an off-grid zero snap to the next 100 m step |

### 4.5 The `weapons` list

Entry: string (one weapon id) or object. Array form REMOVED: ammo kinds = one weapon's `reload.ammo` (§5.3).

- **object**:

  | field | type | notes |
  | --- | --- | --- |
  | `id` | id | one weapon |
  | `part_unit_id` | string | the part the weapon is actually mounted on |
  | `weapon_bay_unit_id` | string | a bay that must open first |
  | `secondary` | bool | fired by the secondary trigger |
  | `full_salvo` | bool | |
  | `salvo` | string | group; same-trigger entries sharing it fire together, selected as one (first member) |
  | `save_id` | string | defaults to `part_unit_id`; keeps ammo state stable across pack edits |
  | `round_bones` | string[] | model bones showing loaded rounds, firing order; bone i shown while `i >= bones - remaining`. Loaded round with a WFLib airframe, not `reload.ammo`'s default => that airframe at the bone (origin = round centre, +Z = nose), baked mesh hidden; else baked mesh. Name not a model node => load error. Jets: `store_<part>_<i>` nodes (`tools/split_stores.py`) |

### 4.6 Other part types

| type | field | type | default |
| --- | --- | --- | --- |
| `door` | `door_for_seat_id` | string | — | exit: door's `dismount_offset` (feet) else pivot − eye/2; nearest door serves seats without their own |
| `landing_gear`, `airbrake` | `drag_k` | float | `0.5` |
| `blade` | `dig` | string | required | `switchable`, on = raised. Off + driving forward => mines its `dig` zones ([§6.5](#65-colliders)); needs config `canDestroyBlock`; claims as the driver. Shipped tag `combinedassault:blade_breakable`: wood, glass, leaves, wool. Zones reach ahead of every solid collider and over its height, else the hull stops at the rows left |
| `mine_plough` | `mine` | string | required | mine item; not one => load error. `switchable`, on = raised (spawns raised). Down (clip run out) + rolling forward => buries one from the vehicle's storage every `spacing`; needs shovel ground; claims + mine owner = driver of the towing vehicle |
| | `spacing` | double | required | blocks |
| | `chute` | Vec3 | required | vehicle frame; mine goes to the ground within 1 above, 1.5 below |
| `mine_flail` | `strike` | [Vec3, Vec3] | required | opposite corners, vehicle frame. `switchable`, on = lowered (spawns raised). Lowered (clip run out) + engine on => sets off every mine inside the box; keep it beyond the mines' trigger range from the origin |
| `missile_holder` | `accepts` | enum[] | all | any of `SMALL`, `MEDIUM`, `LARGE`, `HUGE`, `POD` (MLRS cell), `POD_LARGE` (ATACMS) — upper case; item tags `wflib:missile/<size>`; `[]` = loads nothing |
| `missile_holder` | `excludes` | string[] | `[]` | holders sharing its room: loads only while they are empty |
| `missile_holder` | `true_size` | bool | `false` | refuses a WFLib round longer than the station (else drawn shrunk to it) |
| | `capacity` | int | station count | slots; slot i = `station` socket i ([§6.7](#67-sockets)); slots past the last station: internal (no draw, launch from the shot). < station count => load error |
| | `pods` | ingredient | — | WFLib pod items it seats; set => `accepts` unused, slots = seated pod's tubes ([§15](#15-pylon-missiles)) |
| | `hide_loaded` | string[][] | `[]` | slot i: model nodes hidden while it holds a round (client). Unknown node => load error; slots past `capacity` never hide |
| | `default_pod` | item id | — | pod seated, empty, at spawn; not a pod => load error |
| | `pod_swap_time` | int | `600` | ticks, crew-scaled |
| `rope` | `max_length` | float | `20` |
| `variable_sweep` | `sweep_angle` | float | `0` | part yaw at full sweep (`rot_info` sign) |
| | `sweep_start` / `sweep_end` | float | `1.5` / `3` | airspeed b/t: forward at or below start, full sweep at or above end |
| `flaps` | `stages` | float[] | `[0, 15, 30]` | deflection per notch, degrees; first 0; part xRot follows at `rot_info.x_rot_speed` (default 1°/t); drawn by [part clip](#part-clips) `flaps` |
| | `lift_gain` | float | `0.35` | lift x (1 + gain) at full deflection |
| | `drag_k` | float | `0.6` | like `airbrake`, at full deflection |
| | `stall_shift` | float | `3` | stall AoA lowered by this at full deflection, degrees |
| | `max_speed` | float | `2.0` | b/t; faster => retracts to 0 |
|  |  |  |  | every `flaps` part of a fixed-wing vehicle is used (terms = mean); keys `]` down / `[` up (driver) |
| `control_surface` | `pitch` / `roll` / `yaw` | float | `0` | part xRot degrees per full input, signed; full = \|pitch\|+\|roll\|+\|yaw\| > 0; xRot = clamp(pitch·p + roll·r + yaw·y, ±full) |
| | `rot_info.x_rot_speed` | float | `full/3` | °/t (full travel 0.15 s); needs no power |
|  |  |  |  | inputs as `stick_pitch` / `stick_roll` / `pedals` (+ = forward / right / right pedal), after dead band; no driver or no power => 0; every part of a fixed-wing vehicle driven; helicopter: pitch + roll only; drawn by [part clip](#part-clips) `<part id>` |
| `weapon_bay` | `need_power` | bool | `true` | `false`: hand-worked; no power needed, probe access node toggles (M1129 roof hatches) |
| `linked_hinge` | `link` | string | — | switchable part id (door, weapon_bay, landing_gear); required |
| | `open_x_rot` / `open_y_rot` | float | `0` | part pitch/yaw while the link is on |
| `suspension`, `track` | `spring_stiffness` | float | `200000` | N per block |
| | `damping` | float | `800` | N per b/s |
| | `rest_length` | float | `0.1` | recalibrated at spawn so curb weight sits the hull 0.01 above ground |
| | `max_compression` | float | `0.1` | raised to cover static deflection if smaller |
| | `max_extension` | float | `0.025` | |
| | `max_droop` | float | none | droop below bind pose; none => `max_extension` alone limits |
| `suspension` | `driven`, `handbrake` | bool | none | `wheelspin` roles, see there; chosen wheels only |
| | `stow_when_towed` | bool | `false` | landing leg: towed => reach 0, drawn at bind (modelled stowed); else reaches the ground; 2 s stroke |
| `track` | `tracks` | Vec3[][] | `track` sockets — each inner list is one closed track path |
| | `track_width` | float | `0.5` | collision box width per track |
| | `road_wheels` | `{node, track, center}`[] | `road_wheel` nodes | one probe per wheel (centre x/z, track-box bottom), own spring row; node drawn at its travel; lower run below axle height lerps between wheels, fades to 0 toward loop ends. None => probe per block of run, track drawn at unit travel |
| `leg` | `thigh`, `shin`, `render_bone` | string | required | nodes at hip / knee / ankle; `shin` child of `thigh`, foot child of the body. Rest pose must bend the knee: bend side kept |
| | `length`, `ankle` | double | required | hip to ankle joint, straight knee; ankle joint above the sole |
| | `joint` | [x, z] | over the foot | hip joint |
| | `folded` | [x, z] | at rest position | foot position while parked: steps there before the body goes down, back out once it is up |
| | `hip` | float | required | m above the sole; body carried there. Far below the centre of mass => topples on stairs |
| | `walk_group`, `trot_group` | int | `0` | legs of one group swing together; groups in order, 0-based |
| | spring fields | | | as `suspension`; `max_droop` >= `hip` + wanted reach |
| `payload` | `payload` | object | absent | `{"type": id, ...}` fixed payload; with `loadouts` leave out (loadout equips it) |
| | `attach_offset` | Vec3 | `[0,0,0]` | blast / drop origin |
| `radar` | `radar_type` | string | `""` |
| | `scan_sector_angle` | float | `45` |
| | `max_scan_distance` | float | `256` |
| | `anti_ground` | bool | `false` |
| | `ui_hide` | bool | `false` |
| | `radar_offset` | Vec3 | none | sensor position, vehicle frame (like `periscope_offset`); none => part frame node, else hull origin. Antenna in water => radar silent + not radiating; `radar_type` containing `sonar` => transducer must be in water (ships: origin below surface) |
| | `recon_role` | enum | `BOTH` (upper case). `EMITTER` sweeps and shares, `RECEIVER` listens only and stays dark, `BOTH` does both. No network in reach => own contacts only |

---

## 5. Weapons — `data/<ns>/weapons/<id>.json`

Launcher only. Every round is a WFLib item; the loaded one owns flight, warhead, damage, penetration, threat.
Rounds have no recipes in CA or WFLib; crafting = pack (GregTech).

### 5.1 Type

| `type` | extra |
| --- | --- |
| `combinedassault:cannon` | CCIP / indirect fire laid for the loaded round |
| `combinedassault:grenade` | smoke key fires grenade weapons that take `wflib:smoke_grenade` |
| `combinedassault:rocket` | |
| `combinedassault:aerial_bomb` | |
| `combinedassault:missile` | [5.4](#54-missile) |
| `combinedassault:decoy_flare` | flare key |
| `combinedassault:laser` | `power` (rated wflib laser damage/tick, `1`), `range` (`96`), `energy_per_tick` (vehicle energy, `0.0005`), `ammo` (item id taken from storage per beam tick; absent = none), `hit` (`VehicleLaser.HITS` id: replaces wflib `LaserDamage` burn + beam; absent = LaserDamage); no ammo/reload; one beam tick per shot, first entity on the aim line |
| `combinedassault:spray_jet` | `spray_pod` tank fired as wflib spray parcels (`Sprays.jet`, one per aim context per shot) toward the aim point; `max_capacity`, `mb_per_shot` as `spray_pod`; physics + hits = fluid's `SprayPayload.jet` |
| `combinedassault:jammer` | `range` (blocks, required), `angle` (`0` = all round; else full opening of a cone along the station's aim, degrees), `range_left` (`0.1`: share of a radar's range at which it still sees through; datalinks x its fourth power), `energy_per_tick` (`0`); no ammo / reload / round. Each press of the fire key switches it, runs on unmanned; next `jammer` selected on the station takes over running. Needs the part's `needs_on` fully deployed, engine power if `rot_info.need_power`. Inside: targets hidden from radar, datalinks cut, own side's too, the jammer's own vehicle excepted (shows as a radiating target); cone also blinds radars and radar seekers in it. Terrain ignored |
| `combinedassault:tool` | `dig` (collider `dig.id`) or `switches` (switchable part id: each press of the fire key toggles it, state shared with its lever; `mode`, `energy_per_tick` ignored), exactly one; `mode` (`hold` fire key held; `toggle` press starts, next press stops), `energy_per_tick` (`0`); no ammo / reload / round; mines while working, engine on only ([§6.5](#65-colliders)); card shows ACTIVE / STOWED, no ammo or round row, no muzzle effects; selecting another weapon stops it. Part: `weapon` with no aim frames (fixed), `operator_on_weapon_unit: false` |

### 5.2 Fields every weapon has

| field | type | default | notes |
| --- | --- | --- | --- |
| `name` | string | `vehicle.weapon.unknown` | translation key |
| `inaccuracy` | float | `0.5` | triangle spread `0.0172275 x (inaccuracy + preset dispersion)` per axis |
| `recoil` | float | `0` | sprung hull pitch / roll kick; unsprung (emplacement, trailer) => none |
| `shoot_interval` | long | `100` | milliseconds; `< 50` => `50 / shoot_interval` rounds per shot (fractional carry), launched `k / n` into the tick (shots arrive <= 1/tick) |
| `spin_up` | long | `0` | ms of held trigger (vehicle AI: engaged) before rounds leave; spins down 1 tick/tick released |
| `max_capacity` | int | `64` | rounds ready |
| `reload.time` | int | — | ticks |
| `reload.ammo` | ingredient | *required* (except `holder_only`) | item, `#tag`, or a list of either; list order = creative default first |
| `reload.variants` | id[] | any | WFLib ammo variants a cartridge must carry |
| `reload.magazines` | ingredient | — | WFLib magazine items it takes; set => magazine-fed |
| `reload.loose` | bool | `false` | with `magazines`: loose rounds too |
| `independent` | bool | — | |
| `sounds` | key -> [sound](#610-audio) | — | `fire` (pivot; server sends it past tracking range), `shell` (half a cycle later; single-round reload: half the reload, <= 1 s), `reload` |
| `casing_delay` | float | `0` | s from shot to spent case out of the bolt's `eject` socket; case = round's wflib calibre `casing` (`none` => nothing; `cannon` drawn at case length / 571 mm) |
| `backblast` | object | — | cone out of the bolt origin, opposite the bore: `length` (`8`), `half_angle` (`30`), `damage` (`12`), `knockback` (`0.8`, blocks/tick); x (1 - d/length)(1 - angle/half_angle); needs line of sight; own vehicle + riders spared |
| `barrel` | object | none | wflib `BarrelSpec` ([barrels](../../WF-Ballistics/docs/barrels.md)); absent => no heat, jams, cook-off, barrel change. Spread added to `inaccuracy`; jam roll per round (salvo = 1 roll); `cookOff.value` 0 = open bolt; `type` => spare barrel item, name key `barrel_type.<ns>.<path>` |
| `unjam_time` | float | `1.5` | s to clear a jam; `<part>.unjam` clip => its length |

Barrel runtime:
- Jammed / clearing / changing => no fire (client dry click). Clear: one round discarded.
- Cook-off: chambered, idle >= 0.5 s, not reloading => one round through the station, no operator.
- Change on foot: muzzle probe node (quick-change or hazy barrel), `swap.coop` while another player mans the station, else `swap.self`. Seated: `change_barrel` key, `swap.self`, spare from inventory or stores. Spare: main hand, else coolest. Done: spare => exchanged; none => barrel off into the inventory (gun refuses to fire); empty gun + spare => fitted.
- `barrel.variants` {id: {length m, velocity}}: spare variant fitted => muzzle at `length` past the breech, round speed x `velocity`; lang `barrel_type.<ns>.<path>.<id>`.
- Keys: `reload_clear_jam` (6): jammed => clear, else partly fired => breech back to stores + reload; `change_barrel` (7).

Muzzle light peak `clamp(6 caliber, 30, 900)`, `1.5 + caliber/40` ticks; caliber = loaded round's, floor 20.

### 5.3 Rounds

| item | fires as |
| --- | --- |
| `wflib:cartridge_<calibre>` (+ `wflib:ammo_variant`) | kinetic preset under the variant id; motor => interceptable rocket entity |
| `wflib:shell_*`, `combinedassault:rocket_*`, `combinedassault:bomb_*` (dumb) | kinetic preset; motor => rocket entity; speed 0 => dropped at vehicle velocity |
| `wflib:missile_*`, `combinedassault:missile_*`, `combinedassault:bomb_gbu_*` | WFLib missile to the aim point / lock; beam riders + SAR guided by the firing unit |
| `wflib:flare_cartridge`, `smoke_grenade`, `aps_grenade` | WFLib countermeasure entity |

- WFLib catalogue rounds exist only once requested: every `wflib:` item / `#wflib:` tag named in a pack def and every size tag a `missile_holder` accepts is requested at mod construction (`weapon/ordnance/Ordnance.java`); a tag requests the members of WFLib's own tag file.
- Same calibre, any variant: `"ammo": "wflib:cartridge_20x102"` takes HEI, API and every pack-registered 20x102 load.
- Size/calibre tags = mount compatibility: `#wflib:missile/<small|medium|large|huge|pod>`, `#wflib:bomb/<small|medium|large>`, `#wflib:rocket/<70mm|80mm>`, `#wflib:artillery_shells`. Third-party round tagged => loadable.
- Loose: one kind per load: reload takes the picked kind, else the first accepted stack (=> new pick); then only same item + components (variant).
- Magazine-fed: reload seats a stores magazine holding rounds: pick's kind (item + variants, any fill) with most rounds, else the fullest (=> new pick); loose pick + `loose` => loose. Empty / unloaded magazine => stores. Shot = top round (mixed belt fires in order). Capacity = magazine's; none seated => `max_capacity`.
- WFLib magazine item: use = fill from the inventory (first calibre match), sneak-use = unload. Shipped: `#combinedassault:magazines/<7_62x51|12_7x99|12_7x108|40x53>` (MineAssault belts / cans; no MineAssault => loose only), `wflib:drum_20x102` (1550) on `m61a1`; all `loose`.
- Pick: `F` (tap = next kind; held + wheel = scroll; release commits). Different kind in the breech => back to the stores (variant kept, overflow dropped), reload. Loader aboard on a `manual` / `autoloader` station => loader picks.
- List above the weapon card: stores' kinds + counts (synced every 10 ticks), ≤ 5 rows, cursor name scrolls sideways; fades 3 s after the last change. Magazine row: its variants, count = magazines. Rack: "Any loaded" + each racked kind; no unload.
- `ammo_creative` in the hold: full load of the pick, else the first magazine / `reload.ammo`'s first item / first `variants` entry; list = each magazine full of each accepted variant + every accepted variant if loose, ∞.
- Sync: item + variant (+ magazine contents) only.

### 5.4 `missile`

| field | type | default | notes |
| --- | --- | --- | --- |
| `x_rot_max` / `x_rot_min` | float | `10` / `-10` | launch limits |
| `y_rot_max` / `y_rot_min` | float | `10` / `-10` | |
| `missile_holder` | string | `""` | holder whose racked rounds fire first (lowest loaded slot) |
| `holder_only` | bool | `false` | racked rounds only: ammo = rounds racked, no reload |

Next round (rack slot of the selected kind, else magazine) sets the lock rules:

| round seeker | needs lock (non-EO station) | lock search |
| --- | --- | --- |
| `INFRARED`, `OPTICAL` | yes | IR in the round's seeker cone |
| `SEMI_ACTIVE_RADAR` | yes | main radar lock in the cone |
| `ACTIVE_RADAR` | yes | radar contacts in the cone |
| `BEAM_RIDING`, `DESIGNATED` | no | — |

High-altitude `DESIGNATED` round: coordinate screen previews climb 64 / dive 128 blocks to its cruise altitude.

---

### 5.5 Munitions — `combinedassault/<ns>/munitions/<path>.json`

- Read once at startup: change => restart, `/reload` ignores. Unknown key => load error.
- m, kg, N, s, m/s; `blast` = radius in blocks; `cda` = drag coefficient x frontal area, m².

| `type` | item | keys (**required**) |
| --- | --- | --- |
| `rocket` | `<ns>:rocket_<path>` | **`caliber`** mm, **`mass`**, **`speed`** (launch), **`thrust`**, **`burn`**, **`cda`**, **`damage`**, **`blast`**, `warhead` (`wflib:standard`), `stack_size` (`16`); HE only, HEAT rocket = [round](#56-calibres-and-rounds) with `motor` |
| `bomb` | `<ns>:bomb_<path>` | **`mass`**, **`cda`**, **`blast`**, `burrow` (`0`) |
| `guided_bomb` | `<ns>:bomb_<path>` | **`mass`**, **`cda`**, **`blast`** |
| `depth_charge` | `<ns>:bomb_<path>` | **`mass`**, **`cda`**, **`caliber`** (mm), **`speed`** (m/s, thrown; a bomb rack drops it at 0), **`sink_speed`** (m/s), **`influence`** (m: goes off at its closest to a submarine's hull within this; surface hulls never set it off), **`tnt`** (kg, against hulls under water), **`water_blast`** (radius under water), **`blast`** (radius in air) |
| `missile` | `<ns>:missile_<path>` | **`seeker`** (WFLib `SeekerMode`, lower case), **`caliber`**, **`mass`**, **`thrust`**, **`burn`**, **`cda`**, **`max_g`** at **`ref_speed`**, **`damage`**, **`blast`**, `threat` (`he`), `armor_pen` (mm; absent on `heat` / `tandem_heat` => 300), `proximity` (`0`), `warhead` (from `threat` + `blast`; `combinedassault:emp_burst` = 12-block EMP, machines untouched), `model` (`<ns>:entity/missiles/missile_<path>`) |
| `ballistic` | `<ns>:missile_<path>` | `missile` without `seeker`; **`cruise_altitude`** |

- Pack also supplies `assets/<ns>/models/item/<item>.json`, `item.<ns>.<item>` lang, membership of the size tag its mount takes ([5.3](#53-rounds)).

### 5.6 Calibres and rounds

- `calibres/` => item `<ns>:cartridge_<path>` (`.` `/` `-` -> `_`); `rounds/` => its loads. First round by path = default load. Round on a WFLib calibre: allowed. Redefining a WFLib id: load error.
- Keys = MineAssault `calibres/` and `rounds/`; rounds without `look`, `effects`, `pierce`, `sounds`, `heldModel`, `variant`; plus:

| round key | default | |
| --- | --- | --- |
| `penetrator` | `small_arms` | `small_arms`, `ap`, `apds`, `apfsds`: ricochet, slope, velocity loss, core |
| `core` | from `penetrator` | `soft`, `tip`, `hard`, `tungsten` |
| `threat` | derived | `heat`, `tandem_heat`, `he`, `hesh`, `kinetic`, `efp`, `small_arms` |
| `fillerKg` | `0` | burst behind the plate |

TODO: WFLib catalogue rounds (5.56 mm to 125 mm, RPG-7, Javelin, Stinger, Strela) not editable from a pack.

---

## 6. Model, display, recipes

One glTF per vehicle (`model`): drawn by GemRender, and the only skeleton. Frames, colliders, hit modules and sockets are glTF nodes tagged in `extras`; node names are labels only, never matched.

| `extras` key | value |
| --- | --- |
| `combinedassaultRole` | role (tables below); unknown => load error |
| `combinedassaultInterface` | role target: part id (frames, part sockets) or entry id (`era`, `slat`, `mount_point`, `hitch`) |
| `combinedassault` | role parameters; unknown key => load error |
| `gemrenderHidden` | `true` => not drawn (colliders, sockets, hit modules) |

Container: shipped models are `.glb`: images `extras.resourceLocation` (no `uri`), buffer 0 = BIN chunk (no `uri`, no `extras`). `.gltf` + `.bin` (buffer `extras.resourceLocation`) also loads.

### 6.1 `display`

Vehicle def `display` block; client only.

| field | notes |
| --- | --- |
| `icon` | slot texture; `tools/model_icon.py <rig>` renders it from the model |
| `controller` | `assets/<ns>/animation_controllers/<id>.json`; graph nodes `merge`, `blend`, `layered_blend`, `additive`, `script`, `bone_binding`. Ground `special_bindings` sources: `left_wheel_rotation` / `right_wheel_rotation` (param = radius; belt travel of the first left / right `track` loop; tracked + half-track), `tool_spin` (any vehicle; degrees, param = deg/s at full speed, default 360; eases up 1.2 s / down 2 s while the selected `tool` weapon works), `flail_drum` / `flail_chain` (degrees, first `mine_flail` part; chain param = row's angle round the drum; stopped => chains plumb), `throttle_pedal`, `brake_pedal`, `handbrake` (0..1, eased 0.12 s), `gear_lever_x` / `gear_lever_z` (degrees, transmission `lever`; H gate: crosses at N's x). Aircraft sources (eased 0.15 s): `stick_pitch` (+ fwd), `stick_roll` (+ right), `pedals` (+ right pedal fwd; rotary: yaw rate / `yRotSpeedMax`), -1..1; `throttle_lever` (fixed wing, 0..1 over 0..100·thrustK), `collective` (rotary, 0..1). Angle = source·multiplier + `offset`, then `min`/`max`; rows on same bone+axis sum (stabilator = pitch + roll). Missing bones skipped |
| `engine` | engine audio ([§6.10](#610-audio)) |
| `cabin_muffle` | 0..1, default `0`: outside sound low-passed for a first-person rider of a protected seat; own door open x0.25, others x(1 - 0.5 open fraction) |
| `tab_index` | creative tab order |
| `description` | |
| `paint` | paint id ([paint variants](#paint-variants)) |
| `track` | `{"model": glTF id, "module_length": blocks}`: one link per pitch along each `track` part loop |
| `cabin_model` | glTF drawn instead of `model` from the operator view |
| `reskin` | `{"<glTF texture location>": "<png>"}`: replacement textures, same size as the original; damage tiles `<png minus .png>_damaged.png` / `_wrecked.png`, absent => undamaged look |
| `variants` | `{"<id>": {"paint": …, "reskin": …, "tab_index": …, "replaces": former id}}`: extra spawn items, same model, own paint / reskin |


Any vehicle's script context: `getLegDeploy(part)` (`stow_when_towed` leg, 0 stowed .. 1 down), `getLegTravel(part)` (suspension travel from bind, blocks, + up), `isStationLoaded(part, slot)` (`missile_holder`), `getRoundUnderside(part, slot, along)` (centre line -> skin below, blocks, `along` toward the nose; 0 = none there). `setTranslation` takes 1/16 block.

Ship script context: `getShaft()` (telegraph summed per powered tick, lerped), `getThrottle()`, `getRudder()`.

### 6.2 `data/<ns>/recipe/<id>.json`

`combinedassault:vehicle_printing`; result = `vehicle_spawn_item` carrying the vehicle id:

```json
{
  "type": "combinedassault:vehicle_printing",
  "materials": [
    { "count": 16, "ingredient": { "tag": "c:ingots/copper" } },
    { "count": 12, "ingredient": { "item": "minecraft:redstone" } }
  ],
  "result": {
    "id": "combinedassault:vehicle_spawn_item",
    "count": 1,
    "components": { "minecraft:custom_data": { "CombinedAssaultId": "combinedassault:mavic" } }
  },
  "printingTime": 300
}
```

### 6.3 Frames

| role | interface | meaning |
| --- | --- | --- |
| `body` | — | hull frame; exactly one; world = identity (model origin, unrotated, unscaled) |
| `part` | part id | the part turns/moves this subtree (turret yaw, wheel, door); one per part |
| `pitch` | part id | weapon elevation; child of the part's frame; one per part |

- Role node outside the `body` subtree => load error. Untagged nodes ride the nearest frame above them.
- Weapon station: traverses on `part`, elevates on `pitch`; no `pitch` => elevates on `part`.
- Drawn: weapon / radar `part` + `pitch` frames = rest * Ry(-yaw) * Rx(pitch) of the unit; a joint the controller / script poses itself is left to it.
- Part with no `part` frame: inert (no collision, a suspension never grounds).
- Controller / script bone names = glTF node names; pose translation in 1/16 block.

### 6.4 Part clips

glTF animations, scrubbed by part progress p ∈ [0,1], never played on a clock: clip time = p × clip length.

| part | p |
| --- | --- |
| switchable (`door`, hatch, `landing_gear`, `weapon_bay`, `airbrake`, …) | → on ? 1 : 0 at 1/span per s, per tick, both sides; span = the part's longest clip |
| `flaps` | deflection / deepest notch |
| `control_surface` | 0.5 + deflection / (2 × full); keys at -full, 0 (0.5), +full |
| `linked_hinge` | rotation / open rotation (server hinge speed; collision and picture agree) |
| `weapon`, clip `<part id>.fire` | time since current weapon's last shot / clip length; `shoot_interval` < 50 ms in a sustained burst => time into the round's cycle at `shoot_interval` (one cycle per round); 50..100 ms fires every 2 ticks; never fired => 1 (end key = rest) |
| `weapon`, clip `<part id>.reload` | current weapon's reload progress; idle => 0; no `.unjam` clip => max with jam clear progress |
| `weapon`, clip `<part id>.unjam` | current weapon's jam clear progress; idle => 0 |

- Name `<part id>` or `<part id>.<suffix>`; no json. Weapon parts: suffix `fire` / `reload` / `unjam` only. Other names: warned once at bind, never played.
- Mount model (part `mounts`, kits): bare `fire` / `reload` / `unjam` = `<carrying part id>.<name>`.
- Weapon clips: key nodes under the pitch frame, never the frames (frames = aim); `.fire` and `.reload` key disjoint nodes.
- Start key = default state (p 0); end = other state, or full deflection.
- After the controller graph: clip wins on the channels it keys. Toggle sound: trapdoor.
- Hit mesh follows clips (server + client). Colliders: rest pose unless their frame has `extras.combinedassault.follows_clips: true` (frame group posed from the part clip each tick, hit nodes under it use the relative pose; frame's part must not be rotatable, e.g. `generic`); else moving collision = `linked_hinge`.
- `linked_hinge` collider turns by `+open_x_rot`; a script drawing the bone at `-xrot` swings the collider opposite the picture (C-5, CH-47 ramps rose into walls). Hinge frame rest rotation: same split (GemRender cancels it, colliders keep it).
- Script `if (context.isPartOn(..)) setRotation(..)`: snaps, no hit motion => bake to a clip (`tools/script_clips.py`).
- Author: Blender add-on Key part clip; staged models `tools/mqo.py` `append_clip` / `hinge_keys`.

### 6.5 Colliders

Role `collider`: a mesh node, the convex solid it bounds, in its frame. Collision only; hits: [§6.6](#66-hit-geometry).

| `combinedassault` key | type | default | notes |
| --- | --- | --- | --- |
| `main` | bool | `false` | physics hull; `body` frame only; at most one. Absent => largest solid `body` collider. Must span the ground footprint: support polygon = main hull; feet on other pieces => COM unsupported, tips |
| `solid` | bool | `true` | false => station / probe marker: bounds a part (missile station, suspension probe, gear leg), never collided |
| `hit` | bool | `false` | also a hit surface override ([§6.6](#66-hit-geometry)): replaces its parent's drawn subtree |
| `deck` | bool | `false` | others may stand / park / drive on it (wheels probe it; tilted piece = oriented box only in its own `part` frame, on `body` = upright bounding box; lip <= 1 climbable) |
| `world` | bool | `true` | false => vehicles only: blocks, hill fill, providers pass through. Ramp opened past the ground (C-5, CH-47: lip under the ground, no lift of the carrier) |
| `name` | string | node name | readout label |
| `ladder` | bool | `false` | climb zone, never collided: feet inside (+ half body width sideways) => vanilla ladder rules + hull carry; excludes `main` `deck` `solid` `hit` `dig`; lowest box reaches below the first rung to where the feet stand (`tools/ladder_zones.py`) |
| `dig` | object | absent | block-breaking zone, selected by a `tool` weapon ([§5.1](#51-type)) or a `blade` part ([§4.6](#46-other-part-types)); `{id, tool, level, speed, drops, blocks}` below |
| `boxes` | number[6][] | absent | `[x0,y0,z0,x1,y1,z1]` in the node frame: one collider per box, sharing the node's other keys; node needs no mesh; excludes `main` / `hit` / `dig` |

- A model gets 256 renderer palette slots, one per glTF node (hidden ones included) and skin joint; more => never drawn (client log `Could not load`). Server and game tests do not notice (`ModelPaletteTest` does). Many box colliders => `boxes`.

- `dig`: `id` string (required); `tool` `pickaxe` (default) / `axe` / `shovel` / `hoe` / `none`; `level` vanilla tier `wood` / `stone` / `iron` (default) / `gold` / `diamond` / `netherite`; `speed` float `6` (destroy speed on blocks `tool` is right for, others `1`); `drops` bool `true` (loot rolled against the tier's tool, only where harvestable); `blocks` block tag id (absent => as `tool` / `level` allow): nothing else mined, `speed` on all of them.
- Dig zone: cells within 0.35 of the box mined by vanilla progress `speed / hardness / 30` per tick (`/ 100` unharvestable, hardness 0 instant); cracks shown, decay 0.05 / tick off-zone. Wall (never mined, hull still collides): hardness < 0 or >= 20, `requiresCorrectToolForDrops` + tier-incorrect, WarForge `excavationVerdict` refusing (operator's faction; no player operator => outsider; claim rules follow wflib `excavationsRespectClaims`).
- Zone collides with nothing itself (`solid: false`): the hull's other colliders stop the vehicle at the block, the tool eats it. Pad the box past the drawn head (front, sides) so edge angles do not snag; keep its bottom above the ground plane (floor cells inside reach are mined).
- No `genHulls` extras => hand-made, kept through regeneration.
- Every collider a convex flat-faced solid; checked on load, the bad face named. Closure unchecked: T-junction fine, missing face = hole. Mesh with >1 primitive => one face per primitive (CoACD quads); else coplanar triangles merged.
- Compound: ground supports = downward faces (normal y < -0.3) of every solid `body` collider; other solid pieces posed in the main hull's frame. Turn geometry uses the `body` colliders' Z extent (not the main piece).
- Debug view (`/combinedassault debug true` / inspect key): colliders white, solid if the solve meets the world through it; hit surface faint, `hit` modules, rotor discs.

**Generating** (`tools/gen_hulls.py`, CoACD; setup in its header): per-node convex decomposition, written into the glTF as colliders; `--merge NAME`: `--nodes` decomposed as one mesh; `--main`: largest piece => `main` (another `main` present => exit); `"locked": true` keeps a hand-made piece through regeneration. `/reload` rereads. Blender add-on, Blockbench plugin, validator, player reference: `asset-tools.md`.

### 6.6 Hit geometry

Where shots land, what they damage, plate thickness; from the vehicle glTF at load, both sides. Vehicle def `"hitbox": false` => colliders are the hit surface, default pools only.

| glTF | meaning |
| --- | --- |
| drawn node | hit surface: exact triangles (BVH), true face normal => ricochet, plate id per triangle |
| node with rotor-kind `system` (self or ancestor) | surface = disc: spin axis = thinnest axis, radius = furthest vertex, height from blade span (> 50% radius), min 0.3 |
| role `hit` | module: never drawn, not surface; pool = `system` + `side` |
| role `hit_surface` (or collider `hit: true`) | surface override: replaces the parent node's drawn subtree (`hit` modules inside kept); own materials (`armor:<id>`), inherits `system`/`side`. Nested override inside a replaced subtree => load error |
| material `armor:<id>` (name ends with it, `_ . space` before: `paint_armor:ufp`; Blender `.001` suffix ignored) | that face belongs to plate `<id>` of `armor.plates` ([§3.7](#37-armor)); else the vehicle's aspect value. `armor_<mm>` is no longer read |
| material token `decor` (`paint_decor`, `decor.cloth`; `_ . space` delimited) | drawn only: not hit surface, not in generated colliders |
| material token `rubber` / `glass` / `soft` (`fabric`, `cloth`, `canvas`) | hit effect material ([Hit effects](#hit-effects)); untagged = steel |

Node frame => its part: a node under a part's `part`/`pitch` frame is that part's hit. `combinedassault` keys on frames, `hit` and untagged nodes:

| key | effect |
| --- | --- |
| `system` | system kind (table) or `none`; inherited by the subtree; required on `hit` |
| `side` | `left` / `right` pool split |
| `unit` | pool split by name (`FL`); inherited; HUD `ROTR FL` |
| `spin` | `cw` / `ccw`, rotor `unit` only; required there |
| `health` | pool size; `0` = 30% of `max_health`; larger of shared nodes wins |
| `rha` | `hit` module only: mm RHA a penetrator crossing it consumes; default by `system`: `engine` 40, `ammo` 6, `fuel` 3, `optics` 1, else 0 (estimates) |
| `swept` | force / forbid the rotor disc |
| `skip` | node has no hit geometry |
| `road_wheel` | untagged mesh only: road wheel of the track path with nearest mean x; no `track` socket => load fails |

| `system` | HUD | step s | effect |
| --- | --- | --- | --- |
| `hull` | HULL | 10 | vehicle pool (`max_health`); always present |
| `turret` | TRRT | 10 | traverse, ring |
| `barrel` | GUN | 8 | weapons |
| `track` / `wheel` | L-TR / R-TR, WHL | 10 / 6 | mobility; side by `side` |
| `tail_rotor` | TAIL | 10 | yaw authority; `1 - effectiveness` of torque (8°/tick x power x collective) yaws nose right airborne; BROKEN => stops spinning |
| `rotor` | ROTR | 12 | thrust, translational lift, attitude authority; BROKEN => no lift, stops spinning |
| `wing` | WING | 12 | wing, tail, control surface; pool per `side` (`left wing` / `right wing`). Sided pool 0 => its drawn nodes shed as debris (topmost per pool, subtree with it), that side 0 lift, roll toward it 7°/tick per b/t; live wing cutting a block collision box at >= 0.4 b/t => pool 0. Unsided pool: lift only on airframes with no sided ones |
| `engine` | ENG | 12 | BROKEN => engine will not run |
| `sensor` | SENS | 6 | parts only. Station: BROKEN => no vehicle AI; health ratio r => laid aim wanders <= `3 x (1 - r)` deg (vehicle AI tolerance widened alike). Remote link <= worst sensor r (picture degrades with it; BROKEN => link lost) |
| `electrical` | ELEC | 8 | parts only. BROKEN => station holds (no traverse, fire, vehicle AI); remote link 0 |
| `fuel` / `ammo` / `optics` | FUEL / AMMO / OPT | 8 / 8 / 6 | `ammo` part BROKEN => station refuses fire. `fuel`: leak, worst pool: x = 1 - ratio / 0.85, loss/tick = `energy_capacity` x x^2 / 800 (empty in 40 s at 0; 0 at ratio >= 0.85; fuel type only); drips at the pool node |
| `propeller` | PROP | 10 | ship speed (mean per kind, x engine mean) |
| `rudder` | RUD | 10 | ship turn authority only |
| `compartment` | COMP | 12 | loss => flood ([§13.1](#131-attributes)); side from `left` / `right` in pool id |
| `ballast` | BLST | 12 | submarine depth hold |

`tools/gen_hulls.py <vehicle> --hit-cylinder a,b [--sides 12] [--material rubber]`: circumscribed prism `hit_surface` per node (tyres: tread detail = noise; figures: memory `ywzj-vehicle-hit-geometry`).

Damage routing, resolved shot (armour model answered): struck drawn node's system (track, wheel, rotor, barrel) takes the hull damage; `interiorPen > 0` => every `hit` module on the line in order takes `damage x budget left / interiorPen` (budget = `PlateWalk` residual at its distance minus earlier modules' `rha`), the round ends where the budget does; no module reached => default pools (running gear always, engine only through). Hull takes the damage whole (no core-line falloff).
Resolved blast ray / jet: as a resolved shot per sample (`VehicleBlastResolver`). Unresolved shot or unarmoured-vehicle blast (burst -> hull core): first `hit` module along the line => its pool; else the struck surface node's system; else defaults. Struck system takes the hit unscaled; the hull takes it with core-line falloff. Scripts read `context.getRotorLift()` / `getRotorAntiTorque()`.

#### Hit panel and systems HUD

- Hit panel (vehicle HUD only, right of centre): latest round's message, summed damage, target's armour hit mesh as plate-coloured shaded surfaces turned to face the hit, every recent round's path (approach, crossing ticks, stop cross / exit tail; colour = outcome). Entity renderer not used: GemRender parts do not draw into the GUI buffer.
- `HitDetail` rides `ServerHitVehicleEvent`: outcome, plate, part, angle, nominal / effective / pen mm, `hull` share, hull pool lost, part damage, interior / residual pen, layers defeated, stop crossing, crossings (m from entry, winding, plate id), ERA / glass hits, spall. Null = no armour model.
- F3 (`DebugGate`): "Last hits" = last 4 rounds, two rows + `path:` row each; plate `unbound` = face value.
- Systems cells: several parts of one kind (and side) each get a cell, unit = first non-generic id token, 4 letters (`GUN COAX`); one part keeps the kind label. Schematic right of the grid (`vehicle_schematic` `"systems": true`): one marker per member anchor, state colour + cell label.

#### Hit effects

Per round strike, every player tracking the vehicle (hit indicator config regardless): server sends struck point, face normal, material, armour outcome, round kind, caliber. Size and count x caliber / 30 mm (0.35..4). Client: 16 strikes / tick with particles, 128 blocks; past budget => hole decal only.

| struck | effect |
| --- | --- |
| steel, `RICOCHET` | spark fan along the reflected path, flash |
| steel, `ABSORBED` / no armour answer | spark cone round the normal, embers, paint chips, grey puff, flash; hole |
| steel, `PARTIAL` / `PENETRATION` / `OVERMATCH` | entry sparks + spall cone inside along the shot, black wisp, flash; `OVERMATCH` + metal chunks; hole |
| steel, small arms (< 20 mm) | few sparks |
| steel, HEAT / tandem | big flash, molten droplets round the normal, spall jet, black smoke ring |
| HE round | none here (warhead FX) |
| `rubber` | black bits + dust, no sparks, no hole |
| `glass` | shards + glint, no hole |
| `soft` | dust + fibres, no hole |

Damaged systems (every 3 ticks, 160 blocks), at a live hit node of that system (none: hull top):

| system | `DAMAGED` | `BROKEN` |
| --- | --- | --- |
| `engine` | grey smoke | black smoke |
| `fuel` | — | black smoke |
| `ammo` | — | cook-off ember bursts |
| `rotor`, `tail_rotor`, `wing` | grey smoke | black smoke |

#### Fire

- Heat: wflib fire patches, burning spray, thermite in contact. Catches at 80 ticks of plain burning fuel x (unladen kg / 6000)^(2/3); armoured (`armor.side` >= 20) x 4, except within 1.6 m of an `engine` / `fuel` node. Also: running engine or fuelled tank going BROKEN.
- Burns in order: `engine`, `fuel` 12 s, `wheel` 18 s, `ammo` 40 s, hull throughout. Hull at 0 => destroyed; armoured one stops at 40 %, dies only by `ammo` cook-off (shells >= 75 mm aboard).
- Out: hull centre of the engine under water, dousing spray (`FireDouseEvent`), rain (slowly), `fire_suppression`, or engine + fuel burnt out. Relights no sooner than 10 s. Thermite: first 8 s ignore water + suppression, not foam (`FireDouseEvent.smothers`).
- Fuel vehicles drip falling fire patches; these burn whoever they land on.
- Server config `vehicleFire`.

#### Systems and repair

- Cell = every part, hit-model pool and default pool of one kind (+ side). State = worst member.
- Defaults, only when nothing of that kind is declared: `engine` (every type but `generic`), `left track` + `right track` (tracked, or any `track` part), `wheels` (wheeled). No geometry: hit in the main collider's low third => running gear on that side; above => 25% to the engine.
- Hull damage past 0 overflows evenly onto every member still above 0.
- **Destroyed iff every cell is BROKEN** (< 15%), or a strike breaks an `ammo` pool of a ground vehicle with shells >= 75 mm aboard (loaded or stored): blast x1.5, turret part thrown; any other death keeps the turret on. Hull at 0 alone != dead. Cells of carried parts only (`sub_part_unit_ids`) never hold it alive.
- `track`, `wheel`, `engine` feed mobility; a broken `turret`/`barrel` part stops traversing/firing.
- Repair: node per damaged cell at its member nearest the player; no geometry (hull, implied pools) => hull node row. Use key / G, alt+scroll. One step = one band up (BROKEN -> DAMAGED -> WORN -> full), timed; moving, being hurt, the vehicle moving or being hit stops it.
- Tool: any carried item in `#combinedassault:<code>_tool` (codes: `hull engine track wheel turret gun fuel ammo optics sensor electrical rotor tail_rotor wing`); costs durability per step. Every `_tool` tag includes `#combinedassault:all_tool` (= `repair_tool`).
- Parts: a step from BROKEN also takes one `#combinedassault:<code>_parts`, **only if that tag has members**; shipped empty.
- Damage tiles: `<image>_damaged.png` / `<image>_wrecked.png` beside a model image => its nodes wear them at DAMAGED / BROKEN, per system. `tools/damage_textures.py` derives both from the base colour.
- AO: material `occlusionTexture` (first UV map, `<image>_ao.png`) multiplied into the base colour at load => under paint and damage tiles too. Texels shared by several faces carry one shade.
- `/combinedassault ballistics components` lists colliders, hit nodes, pools and cells; `ballistics system <HUD label> <ratio>` sets one.

### Interactions

Def `interactions` actions: `{"type": <id>, ...params}`; unknown type / key => load error. Rows in action order.

| type | params | rows | apply (server, after sight) |
| --- | --- | --- | --- |
| `combinedassault:toggle` | `part` (door-like) | Open / Close (Stow / Deploy for `stowed_by`), refusals as door nodes | `AccessActions.toggle`; replaces the part's generated door node |
| `combinedassault:board` | `via` (entry id or ids, optional), `seats` (seat part ids, optional) | Enter per free seat (in `seats`) with open hatch that an open `via` in reach leads to; no `via`: every seat `mayBoard` | `board` |
| `combinedassault:storage` | — | Open storage (container only) | storage screen |
| `combinedassault:uncouple` | `end`: `front` / `rear` | "Uncouple", hidden while that end is free | splits the train there |
| `combinedassault:strap` | | "Strap down" / "Release straps", rail car with vehicles standing on it, stopped | locks them where they stand / lets them go |
| `combinedassault:train_schedule` | | "Schedule", locomotives on the track only | opens the schedule screen |
| `combinedassault:rail_doors` | | "Open doors" / "Close doors", standing car only | passenger doors; open by themselves at a scheduled stop, shut on moving off |
| `combinedassault:hose` | — | Tanker hose node, hidden without `energy_info.cargo_tank`: "Extend hose" / "Retract hose" | extend: caller holds the free end; retract: held or plugged hose removed ([§10.7](#107-cargo-tank-and-hose)) |
| `combinedassault:refuel` | — | Fuel cap node, hidden on electric vehicles: "Plug in hose from <tanker>" while holding one, else "Unplug hose" when one is plugged | plug: refusals in action bar; unplug: hose returns to caller's hand |
| `combinedassault:fill_port` | — | Tanker intake node, hidden without `energy_info.cargo_tank`: "Plug in hose from <tanker>" while holding one / "Unplug hose"; "Fill with <item> (<fluid> <n> mB)" per carried fluid storage, refused rows greyed; >= 3 storages => one "Open fill wheel" row ([§10.7](#107-cargo-tank-and-hose)) | row arg = 0 plug, 1 unplug, 2 wheel, 0x100 + storage slot |
| `combinedassault:jammer` | `part` (station with `jammer` weapons), `control`: `power` / `mode` / `aim` | "Switch jammer on" / "off", greyed while it cannot start; "Change mode", hidden with one weapon; turn / raise by 15 degrees, hidden while all round | as the station's own keys, nobody aboard needed |
| `combinedassault:cargo_winch` | — | "Winch aboard: <vehicle>" for the vehicle at the loading spot, "Winch cargo out" with one in the hold; hidden without `cargo.winch` | 5 s hold, creative at once ([§17](#17-cargo-holds-and-parachutes)) |

- New type: `InteractionTypes.register(id, (params, def) -> InteractionAction)` before vehicle data loads. `offer(ctx, rows)` client, `apply(ctx, arg)` server (re-validate); `available(ctx)` false on every action => node hidden; `riders()` (toggle: true) => offered to this vehicle's riders while free look (`free_camera`) is held; `claims()` = parts whose door node it replaces.
- Layout: `toggle` = outer handle on the leaf + inner handle (`handle_<part>_in`) where riders close it; `board` node on the body just behind the opening (leaf in the line of sight while shut).
- Inner handle the open leaf hides from a seat (edge-on behind its jamb, below a sill) => parent it to the frame (M113: rear door pull on the ramp, ramp control on the body).
- Wire arg: interaction << 24 | action << 16 | row arg (16 bit); <= 127 interactions, <= 255 actions each.
- Gap: sight traces the hit mesh => `decor` faces (interiors, M113 engine bay) never block.

### 6.7 Sockets

Role nodes read at load (rest pose, vehicle frame). Each fills a vehicle def key the def leaves out; a key the def has wins (a list wins whole). Node-only roles (`seat`, `view`, `sight`, `camera`, `camera_zoomed`): def key => load error. Unknown part or id => load error. Load log: `json repeats its glTF mounts` (equal: delete from def), `json overrides` (differs).

| role | interface | def key | from the node |
| --- | --- | --- | --- |
| `seat` | part | node-only | origin = rider eye (first-person eye absent `view`); yaw. None: part origin |
| `dismount` | part | part `dismount_offset` | origin |
| `view` | part | node-only | origin = first-person eye. Weapon without: part pivot |
| `sight` | part | node-only; weapon: `handling: manual` => ADS eye; other seat: periscope camera, OPERATOR + `magnification_change` toggled (seat change resets) (look clamped `periscope_yaw` (±45°), -10..15° pitch, about the seat's `ride_frame` else hull) | origin |
| `sight_lens` | part | none: lens mesh of the station `optic` (weapon only); drawn | the mesh itself |
| `bolt` | part | part `bolts` (by `index`) | origin = breech, +Z = bore, Z scale = `barrel_length` |
| `eject` | part | part `ejects` (by its bolt's `index`; 0..n-1) | origin = case port, +Z = throw, Z scale = speed (blocks/s); pitch frame, rest pose (recoil clips ignored) |
| `era`, `slat` | entry id | `addon_armor` entry: `kind`, `bone`, `center`, `normal`, `up`, `width`, `height` | quad mesh: normal = winding; `up` = edge nearest +Y (flat: nearest +Z); size/centre = extents. `surface` present => fills it instead |
| `mount_point` | entry id | `mount_points` entry: `offset`, `yaw`, `pitch`, `roll` | origin, rotation |
| `hitch` | entry id | `towing.hitches` entry `offset` | origin |
| `towable`, `axle` | — | `towing.towable.offset` / `.axle` | origin |
| `exhaust` | — | `energy_info.engine_particle_offsets` (by `index`) | origin |
| `vortex`, `smoke` | — | `attributes.vortex_offsets` / `aerobatic_smoke_offsets` (by `index`) | origin |
| `afterburner` | — | `attributes.exhausts` (by `index`) `offset`, `radius` | origin; mean scale = radius |
| `camera`, `camera_zoomed` | — | node-only | origin = third-person orbit centre. None: `[0,3,0]` / `[0,5,0]` |
| `light` | — | none: GemRender spot | posed frame; beam +Z, cookie up +Y |
| `propeller` | — | `attributes.propellers` (ship) | origin = hub; mean scale = radius |
| `station` | part (`missile_holder`) | holder station (by `index`) | origin = round centre, +Z = nose, Z scale = length (launch = origin − length/2 along +Z); rides the holder's `part` frame |
| `cargo_bay` | — | `cargo.bay_center`, `cargo.bay_size` | origin; scale = full size |
| `cargo_fill` | — | none: box the held items are drawn in (below) | origin = centre, scale = full size; rides its parent |
| `center_of_mass` | — | `physics_info.center` | origin |
| `pivot` | — | `center_offset` | origin |
| `track` | part (`track` type) | part `tracks` (by `index`) | mesh outline = path (edges of one triangle), winding order from the first triangle's outline edge; a face or fan |
| `hand` | part (seat) | node-only | origin = rider wrist target (fist end); rides its parent (wheel, lever, gun). `combinedassault.hand` `right` \| `left` (required), `action` (absent = rest grip) |
| `foot` | part (seat) | node-only | origin = rider sole target (leg cube end); rides its parent (pedal). `combinedassault.foot` `right` \| `left` (required), `action` (absent = rest) |
| `belt` | part | node-only | kit `belt` end, client draw only: `index` 0 feed (X belt leaving, Z cartridge axis), 1 box mouth (-X entering) |
| frame keys | — | part `rot_info` `x_rot_min/max` (`pitch` frame, none: `part`), `y_rot_min/max` (`part` frame); `suspension` part `render_bone` = its `part` frame name | `combinedassault.*` on the frame node |

- `combinedassault.index`: position in a list field; absent => file order.
- Weapon view / sight: relative to the part frame; bolt, eject: in its `pitch` frame (none: `part`).
- Addon `bone` = the socket's frame name.
- `light` keys (`combinedassault.*`): `kind` `head` (default) \| `search` \| `high` \| `nav` \| `taxi` \| `brake` \| `reverse`, `color` `#rrggbb`, `range`, `intensity` (E ~1 at `sqrt(intensity)` blocks), `inner`/`outer` half-angle deg (`0 < inner <= outer < 89`), `shadow`, `cookie`. Defaults per kind: `VehicleLight.Kind`. Toggle key (default `\`): driver -> `head`, other crew -> `search`; vehicle with one kind => that kind. Aux key (`]`, driver): `high` else `taxi`. Nav key (`[`, driver): `nav`. `brake` / `reverse` not toggled: `GroundVehicle` brake pedal or handbrake / gear R (no transmission: brake pedal while stopped or rolling back). Coupled trailer (`hitch`): its own `brake` / `reverse` lights follow the tractor's. Destroyed => off.
- Part `mounts` model: its part-target sockets with no interface => the carrying part; `view` / `sight`: the base model's wins. Kit mount `seat` / `view` / `bolt` / `eject` / `sight` / `sight_lens` replace the part's while that kit is fitted.
- `hand`: client only. Drawn riders: AHF `ArmSolver` on the body. Own rider in OPERATOR view (SCOPE on `operator` sights): wflib `PlayerArms` drawn in the level (world light, hull depth), `ArmViewPose` shoulders on the torso = eye + drawn seat yaw (traverse included), not the look; vanilla hands cancelled. Drawn rider body yaw = seat yaw per frame. `operator_on_weapon_unit: false` + rest `hand` under the traverse node => seat yaw follows traverse (pintle gunner faces gun). Side without rest grip => seat pose arm (first person: lap); actions blend from its wrist. Action live => rest -> action 0.12 s, back 0.16 s (smoothstep). `action`: `shift` = gear change (driver lever held 0.12 s for the reach, then travels; hand stays while it moves + 0.05 s); else clip track name ([§6.4](#64-part-clips); bare `fire` / `reload` / `unjam` = seat part's), live while `0 < p < 1`. Action contact position: mount clips posed too (kit `reload` hand goals). Kit `hand` (interface absent => carrying part) replaces the part's on that side while fitted; on a non-seat part => ignored. Unknown key, non-seat interface => load error.
- Both rest `hand`s of a seat (no kit, no weapon seat) under one turning node, axle between them => steering wheel: past 70 deg off level a hand grips anew on its own half, one at a time; wheel held => back to the rest grips. Tiller / spade grips / part under 70 deg: hands ride the node.
- `foot`: as `hand` on the legs (AHF leg override; knee up-forward). Leg short of the target => stretched along the leg, <= 1.3x vanilla. `action` `brake` = brake pedal off its stop (`shift` on a foot, `brake` on a hand => load error). Own rider in first person: own body drawn sans head / arms (armour layer only), neck 0.06 m over the `ArmViewPose` shoulders (body 0.13 m behind its third-person place).
- Mount model state nodes (posable, by name; carrying part's current weapon): `ammo_can` shown while rounds remain or reloading; `round@<k>` while remaining > k; `barrel@<variant>` (`standard` = no variant, weapon `barrel.variants`) while that barrel is on and not being changed. Drawn only; hits use the rest pose.
- Station sockets (gunner seat, view) belong in a mount, not the shared hull model: an unarmed sibling then loads.
- Model shared by two vehicles: its sockets apply to both; a part one lacks fails that one's load => per-vehicle offsets in the def.
- Def geometry -> sockets: `tools/def_sockets.py move` (shared model: only values every def agrees on), load, `prune <log>` deletes what the load reports repeated.
- Stays json: tuning (springs, forces, mass, health), crew, weapons.

### 6.8 Decorations

`combinedassault/<ns>/decorations/<path>.json`: `{"model": glTF id, "icon": png}`. Placed on a vehicle by the decoration item: hit-mesh trace => frame + offset; drawn in that frame.

Flags: WFLib items (its `docs/flags.md`). Cloth on a multirotor drone: hung under the belly, picture forward, one per drone.

### 6.9 GemRender specifics

- One instance per hull on Flywheel; posed through a bone palette on the GPU. Flywheel backend off => no hull.
- Material with colour and no texture draws white: give it a sheet (one cell per material, UVs pinned to cell centres, linear -> sRGB).
- Lighting per instance: no per-node fullbright.
- Suspension: `render_bone` node translated by the wheel's travel. Detached part: the vehicle model isolated to the part's `render_bone` subtree.

#### Paint variants

Variant = `display.variants` entry, same model, own `paint`; modding tool lists them.

| file | content |
| --- | --- |
| `<image>_paint.png` beside the base colour | alpha = coverage, rgb = colour the base is painted in. `tools/paint_layers.py mask <png> [#RRGGBB]` |
| `<image>_paint_solid.png` | optional; white = paint's mean colour instead of its pattern (placards, small panels), shading kept. `tools/paint_layers.py solid <png> x0,y0,x1,y1 ...` |
| `<image>_damaged_paint.png`, `_wrecked_paint.png` | per damage tile; else the base mask. `tools/damage_textures.py` writes both (and copies `_solid`) when a mask exists |
| `assets/<ns>/paints/<name>.json` | `{"texture": "<png>", "tile": <blocks per repeat, default 4>}` or `{"color": "#RRGGBB"}` |

- Masked texel = base * paint / mask rgb => base shading kept; `paint` unset = authored texture.
- Factory sheet of several hues (hue / patches survive `base * paint / mask rgb`) => variant `reskin` to `<image>_neutral.png` (mask with per-texel factory colour: `tools/internal/neutral_sheet.py`; else `neutral_body.py`; rerun after sheet or mask changes); reference colour = the model's own mask, not the reskin's; shader pack on => the neutral sheet.
- Pattern projected from each part's rest pose (triplanar): no per-model UV authoring; pinned to its part.
- Shader pack on => authored texture. Tracks, decorations: unpainted.
- Tileable sheets: `tools/paint_layers.py patterns` (woodland, winter, urban).

---

### 6.10 Audio

Played by WFLib (`com.wf.wflib.audio`): own distance curve, travel delay + Doppler at 343 m/s, air absorption, cabin low-pass: WFLib `docs/audio.md`. A weapon's `fire` also gets the muzzle report of its first `reload.ammo` calibre.

Sound = event id string, or:

| field | default | notes |
| --- | --- | --- |
| `event` | *required* | sound event (`sounds.json`) |
| `volume` | `1` | 0..1 |
| `pitch` / `pitch_random` | `1` / `0` | pitch + U[0,1) x random |
| `range` | `16` | blocks; gain 1 to `max(0.15 range, from)`, exponential to 0 at `range` |
| `from` | `0` | > 0: silent below `from/2`, full at `from` (far layer) |
| `delay` | `0` | s after the trigger, before travel time |
| `tail` | `false` | echo: `event` + `.open` / `.forest` / `.urban` by the listener's surroundings, silent indoors |

`engine`: `start` / `stop` sounds on the engine on/off edge; `loops`:

| field | default | notes |
| --- | --- | --- |
| `sound` | *required* | |
| `input` | `rpm` | `power` (spool), `rpm` (ground: engine speed, 0.6 = idle; `transmission` => rpm / `max_rpm`; air: = power), `throttle` (jets: > 1 afterburner; helicopters: collective), `speed` (ground: forward / `max_speed_forward`; jets: / 300 m/s; else / 100 m/s) |
| `volume`, `pitch` | `1` | curve of `input`: number or `[[x, y], ...]`, linear, clamped |
| `aspect` | `1` | curve of the angle (deg) nose -> listener; 0 ahead |
| `gate` | `1` | curve of `power`, x volume |
| `fade` | `0.1` | gain slew / tick |

- Overlapping rpm loops: `pitch = input / input_recorded` per loop => one firing frequency through a crossfade; other slopes => two engines heard. Effective pitch clamped `[0.5, 2]` => one loop per ~2x rpm.
- Loops from recordings: `tools/engine_audio.py` (`build`: pitch-synchronous resynthesis to a set rpm, or crossfaded loop; `check`: simulated sweep over a vehicle's `loops`).

## 7. Mass and cargo weight

```
mass = physics_info.mass          (curb weight)
     + fuel                       (electric: the full battery, whatever the charge)
     + fitted parts               (payloads, addon armour: ERA brick 5.6 / 13 kg, slat 25 kg/m²)
     + cargo kilograms × storage.cargo_mass_per_kg
```

- Battery mass constant from full to flat; tank lightens as it burns.
- Mass divides thrust in every drivetrain; no separate handling stat.
- `load = mass / (curb + fuel + parts)` divides pack kinematics declared unladen: tracked accel / brake / turn
  accel, helicopter rotation accel, fixed-wing pitch / roll / yaw rate, multirotor `tilt_rate`, FPV key rates
  (mouse exempt). Fuel burn × load.
- Cargo kg per item: Ultimate Weight (`wfweight`) value if > 0, else built in: block item = 1 L of material
  (tags: `c:storage_blocks/<metal>` by density, wool 0.1, leaves / hoe 0.3, axe 0.6, shovel 1.6, pickaxe 2.6,
  else 1 kg/L); `c:ingots|gems` 0.114 L, `c:raw_materials` 1.5×, `c:nuggets` /9, `c:dusts` /2; wflib
  cartridge / charge = own mass; filled bucket 0.3 kg + 1 L fluid; container / bundle contents counted
  (depth 4); else 0.25 kg. Hold recounted <= 1/s, only on change.
- Parts + cargo synced (`PART_MASS`, `CARGO_MASS`) => client prediction agrees.

---

## 8. Multirotor and FPV flight

### 8.1 `attributes.multirotor`

wflib `Multirotor` force law: thrust along the tilted disc only, airframe drag, gravity owned by the model
(vehicle `noGravity`). `thrust / (mass·9.8)` = live T/W => payload and fuel mass cost climb and top speed.
Skips `main_rotor_force`, aero, `max_air_speed`.

| field | default | notes |
| --- | --- | --- |
| `thrust` | required | N, all rotors at full output |
| `max_tilt` | `45` | deg; with drag sets top speed |
| `tilt_rate` | `10` | deg/tick |
| `linear_drag` / `quadratic_drag` | `0.04` / `0.02` | per tick, × v / × v² (blocks/tick) |
| `velocity_gain` / `vertical_gain` | `0.8` / `0.28` | STABILIZED velocity loop |
| `max_climb` / `max_descent` | `0.6` / `0.45` | blocks/tick; unpowered or FPV => none (drag only) |
| `max_speed` / `climb_speed` | `0.9` / `0.3` | STABILIZED stick authority, blocks/tick |
| `yaw_rate` / `yaw_response` | `8` / `0.35` | deg/tick cap; fraction of mouse-yaw error per tick |
| `mode` | `stabilized` | `stabilized` \| `fpv`; hover key toggles |
| `acro` | `{}` | FPV acro, §8.2 |

- STABILIZED: WASD/space/ctrl = velocity setpoint in heading frame, mouse = heading. Same controller as autopilot.
- FPV: §8.2.
- Not client-predicted; FPV attitude excepted (§8.2).
- ≥2 rotor `unit` pools => per-rotor thrust: max thrust share holdable at zero roll/pitch/yaw torque, each rotor ≤ its effectiveness (LP). Quad: any dead rotor => 0 => uncontrolled; rotors at power × last collective × effectiveness tumble it toward the dead one (yaw from spin), FPV attitude server-owned. Hexa/octa: hover on reduced share. <2 units => lumped `rotor` pool.

### 8.2 `attributes.acro`

Acro: body rates, no self-levelling, no attitude limit. Mouse = body pitch, heading about world vertical (sign by
body up => screen-right inverted too; tilt turns with it); W/S pitch, A/D roll, Q/E body yaw;
collective = throttle along the disc. Camera: OPERATOR = seat 0 `sight` socket fixed to the body; THIRD_PERSON = chase on
body heading.

| field | default | notes |
| --- | --- | --- |
| `pitch_rate` / `roll_rate` / `yaw_rate` | `12` / `15` / `8` | deg/tick, keys |
| `camera_tilt` | `0` | deg lens uptilt |

- Body yaw alone leaves thrust axis => no change of course.
- Attitude: operator client steps at input sample (previous keys, the ones render led by); server adopts every report, no own step. Gap: server-side tumble overwritten by next report.
- Absent => stock model.

---

## 9. Indirect fire

- Per station: `indirect_fire` ([§4.4](#44-weapon-stations--weapon-auto_weapon)); absent => `Y` refused. Shipped: `m252a1`, `m1129` (map), `pzh_2000` (map), `tos1m` (map), `krupp_c34`, `oto127`, `m142` (map), `m777`.
- Solved for the loaded round ([§11](#11-indirect-fire-and-ccip-rounds)). Missile station = self-guided: laid on the bearing at `launch_elevation`; the round flies its own guidance to the point.
- `Y` cycles `DIRECT` -> `MANUAL` -> `AUTO` -> `DIRECT`; a missile station skips `MANUAL`.

| mode | laid by |
| --- | --- |
| `MANUAL` | the keys ([§9.1](#91-laying-a-gun)) |
| `AUTO` | a point: coordinates (`N`) or a map fire mission ([§9.3](#93-fire-missions-from-the-map)) |

- `m252a1` numbers: elevation `-55`..`-85` (bipod screw runs out below ~53°; 45° buys +6% range); `wflib:81mm/he` (6 b/t, drag 0.01) => 50..324 blocks; one bolt `[0,0,0]`, `barrel_length: 1.31` = tube.

### 9.1 Laying a gun

`Page Up`/`Page Down` elevation, `,`/`.` traverse, `;` ladder, `'` arc.

| rung | a press moves |
| --- | --- |
| `10°` `1°` `0.1°` | the barrel, by that angle |
| `50m` `10m` `1m` | the fall of shot, by that many blocks |

- 0.1° on the 81mm ~0.8 block of impact, inside dispersion => finer rungs in blocks.
- Block rung: elevation keys add/drop range, traverse keys shift left/right; off the end of reach or onto the other arc => refused.
- Laid on a point => the point moves (ground height kept); hand-laid => level-ground range.

### 9.2 The gunner's board

Top left, `MANUAL`/`AUTO` only: quadrant (stops, barrel, laid mark), ELEV vs GUN, state `LAID`/`LAYING`/`AT STOP`, bearing tape, reach scale (window the stops leave lit), fire mission (target, time of flight, apex), standing map mission, splash countdown per round in the air.

### 9.3 Fire missions from the map

- Operator of a `map` station, on a map host (wflib `client/map`: JourneyMap, Xaero's World Map): toolbar "Fire mission" armed => click designates; right-click menu => round kind (loaded count) -> 1 / 2 / 4 / all (Xaero: second menu at the cursor).
- Mission: `AUTO` laying, round selected, each round fired once laid (missile 1°, gun 0.1°) and ready; ends at the count or when the kind runs out.
- Call for fire (wflib PDA carrier, any map host incl. the PDA's embedded map): menu "PDA: call for fire here" -> `CallForFirePacket` -> server: PDA + uplink (`Uplink.of != NONE`) else refused -> `FireRequestPacket` to same-side (`MarkerData.side`) players seated at a `map` station, same dimension. Operator: request cross + observer name on the map, menu "Fire request <obs>: designate", PDA alert; firing stays the operator's order. Requests live 120 s, 8 kept.
- Target height: rack rounds from an `indirect_fire` station take the surface server-side once the target chunk loads (map heights over unexplored ground read 64).
- Xaero minimap default top left = indirect panel: move one.
- Mixed rack: `F` picks the next round (§5.3); the server fires only the selected kind ([§15](#15-pylon-missiles)).

---

## 10. Fuel and electricity

### 10.1 Units

1 unit = 1 kg fuel = `mb_per_unit` mB at efficiency 1. Gauge = energy / `energy_capacity`. One hour at full
power: `consumption = capacity / 72000`.

A fuel vehicle's tank is a real Forge fluid handler on the entity. Anything that can see a tank —
a bucket, the fuel can, another mod's pump — sees this one.

### 10.2 Declaring fuels

```jsonc
"energy_info": {
  "energy_capacity": 4000,
  "energy_consumption_per_tick": 0.02,
  "fuels": [
    { "fluid": "#combinedassault:fuel", "efficiency": 1.0 },
    { "fluid": "minecraft:lava",     "efficiency": 0.25 }
  ]
}
```

| field | type | default | notes |
| --- | --- | --- | --- |
| `fluid` | id or `#tag` | *required* | a fluid id, or a fluid tag with a leading `#` |
| `efficiency` | float | `1.0` | range multiplier |

Entries are matched **in order**, so a specific fluid listed before a tag it belongs to wins.
An id nothing registered is dropped rather than matched, so a typo refuses that fuel instead of
accepting every fluid in the game.

`#combinedassault:fuel` is a tag this mod ships: its own fuel, plus optional entries for `#c:diesel`,
`#c:gasoline`, `#c:fuel` and a few named fluids from other mods. Entries that do not resolve are
skipped, so the tag is exactly as wide as the modpack it is in.

**Efficiency is fuel economy, not power.** A fuel at 0.5 makes no less power and accelerates no
worse; it burns twice as fast for the same work, so the tank lasts half as long. That is the whole
of it — the endurance readout on aircraft already accounts for what is in the tank.

**A vehicle that declares no `fuels` inherits the default fuels** (`fuel`, `gas`, `lava`
by substring, at efficiency 1), which is what every vehicle did before fuels were data-driven. None
of the shipped vehicles declares any, so shipped content behaves exactly as it did. Declaring
`fuels` opts one vehicle into the stricter, rated list.

### 10.3 One fluid at a time

A tank holds one fluid. While there is anything in it, only more of the same goes in — a bucket of
the wrong thing is refused with a message rather than quietly mixed, and a pump underneath is
refused the same way. **Running the tank dry clears it**, so switching fuels needs no drain: burn it
off, or sneak-click with any container to pull the rest back out.

### 10.4 Getting fuel in

| gesture | effect |
| --- | --- |
| click with a full container | pours it in |
| sneak-click with any container | draws fuel back out |
| click with the fuel can | the same — the can is an ordinary fluid container |
| park over a tank | fills from the block directly below, 50 mB/t |

The parked route exists because no fluid or energy system pushes into an *entity*: pipes and cables
address blocks. A vehicle therefore pulls from the block it is standing on, which makes any mod's
tank a fuel depot without either mod knowing about the other. The block has to *offer* a fluid
handler — a tank does, a pool of lava does not, so parking on a lava lake is not a fuel source.
Config: `parkedResupply`.

### 10.5 Electric vehicles

```jsonc
"energy_info": {
  "energy_type": "electric",
  "energy_capacity": 250,
  "energy_consumption_per_tick": 0.01,
  "fe_per_unit": 20,
  "charge_rate": 2048
}
```

That is a 5000 FE battery — `0.25 × 20000` — good for a bit over twenty minutes at full power, which
is about right for a quadcopter. No `fuels`, and no fuel goes in: a jerry can gets a message saying
so.

The vehicle exposes an `IEnergyStorage` **entity capability**, receive-only, so a charger can fill one
but a cable cannot quietly drain a parked one. Charge does not change mass ([§7](#7-mass-and-cargo-weight)).

| gesture | effect |
| --- | --- |
| click with an FE battery | empties as much of it as fits |
| click with a GregTech battery | the same, converted at GregTech's own EU:FE ratio |
| park over an FE block | charges from the block below at `charge_rate` |
| park over a GregTech block | the same, if that face outputs energy |

**GregTech EU** is bound reflectively and is absent-safe: with no GregTech installed the bridge
answers zero and nothing else changes. It converts at `FeCompat.ratio`, GregTech's own converter
setting, so a vehicle charges at the rate a GT energy converter would give it — 4 FE per EU by
default. Both routes exist because GregTech, like every other energy system, has no way to push into
an entity.

### 10.6 Making a shipped vehicle electric

- None shipped electric: no FE mod => no charging. Drones are the candidates.
- Own pack: `energy_info` above into `mavic.json`. Stored energy kept across the switch (units either way).

### 10.7 Cargo tank and hose

```jsonc
"energy_info": {
  "cargo_tank": {
    "capacity": 20000,
    "fluids": [ { "fluid": "#combinedassault:fuel" }, { "fluid": "minecraft:lava" } ]
  }
}
```

| field | type | default | notes |
| --- | --- | --- | --- |
| `capacity` | int mB | *required* | > 0 |
| `fluids` | `fuels` entries | *required* | accepted fluids, order irrelevant; `{"fluid": "*"}` = any fluid (also valid in `fuels`); `efficiency` unused; blank / unregistered id / empty list => load error (no default-fuels fallback) |

- Separate from the vehicle's own `tank_capacity`; one fluid at a time, empty clears it. Saved; not synced to clients.
- Exposed as the last tank of the vehicle `FluidHandler.ENTITY` (fill: fuel, cargo, pods; drain: fuel, pods, cargo). Hand / parked routes untouched ([§10.4](#104-getting-fuel-in)).
- Destroyed: cargo released. Flammable (wflib spray payload or `#combinedassault:fuel`) => blast x(1 + fill share), x1.5 below 15 %, burning fuel round the wreck; any other => ordinary blast, fluid sprayed out.
- Nodes: `combinedassault:hose` on the tanker, `combinedassault:refuel` on the receiver, `combinedassault:fill_port` on the tanker intake ([Interactions](#interactions)).
- Fill port: storage = any carried stack whose `FluidHandler.ITEM` holds fluid (selected slot, off hand, inventory, wflib carry); poured whole into cargo tank, refused: fluid not in `fluids`, would mix, full. Creative players do not drain the source. Hose in: held hose from another tanker, cargo -> cargo 25 mB/t (`FuelHose` state `Intake`); same breaks as above.
- Fuel can (`combinedassault:fuel_tank`): 20000 mB, any fluid, one type, component `combinedassault:fluid`; right-click vehicle = fuel cap path, sneak = draw out; survival: held, 1 s, then full tank per 2 s; creative: at once. Model + hand clips: `tools/fuel_can.py`.
- Hose: one per tanker; one held per player; one plugged per receiver. Plug refused: electric, cargo empty, fluid not burnt (receiver `fuels`), would mix, node gap > length.
- Flow: plugged, 25 mB/t, tanker cargo -> receiver fuel tank. Full or dry => idle, still plugged.
- Breaks (state cleared, nothing else): held hand-to-tanker-node > length; plugged node-to-node > length; holder dead / gone; receiver gone. Not saved.
- `hoseLength` (`combinedassault/energy.toml`, default 10, 1..32).
- Drawn as a GemRender rope (`textures/entity/fuel_hose.png`, tube texture), owned by the tanker's visual: node -> hand while held, node -> node plugged.

---

## 11. Indirect fire and CCIP rounds

- Firing solution + CCIP pipper: loaded round's muzzle speed, linear + quadratic drag, gravity, life; CCIP adds motor.
- Quadratic drag => stepped flight, unreachable past `life`; linear only => closed form, life ignored.
- Empty breech => laid for the weapon's default round (`reload.ammo` first item / first variant).
- Calibre `TANK` kind (tank, naval, mortar) loads chunks it flies into; others lost over unloaded ground.

---

## 13. Ships

`combinedassault:ship` is a hull the water holds up. Its motion is a surge, sway, yaw, heel, trim and
heave model whose size dependence comes from the hull itself; the
physics engine only ever applies gravity to it while it is afloat, and the contact stage handles the
seabed and the banks the way it handles walls. `can_wade` is forced on and `physics_info.density` is
forced to 0 for every ship.

### 13.1 `attributes`

| field | type | default | notes |
| --- | --- | --- | --- |
| `waterline` | float | `0` | local Y that sits at the surface when level and surfaced |
| `draft` | float | to the physics hull's underside | blocks from the waterline down to the keel |
| `max_speed_forward` | float | `0.5` | blocks per tick |
| `max_speed_backward` | float | `0.2` | |
| `acceleration_time` | float | `10` | seconds: `v(t) = v_max tanh(t / this)` at full throttle from rest; the hull's mass ratio (curb over loaded) scales it |
| `throttle_rate` | float | `0.5` | telegraph travel per second while W or S is held; released, the telegraph stays where it is |
| `rudder_rate` | float | `1` | rudder travel per second; it self-centres at the same rate |
| `turn_rate` | float | `10` | degrees per second, steady turn at full speed and full rudder; scales with the speed actually kept in the turn |
| `turn_lag` | float | `1` | yaw time constant as a multiple of `L / v`: a hull needs about a length of travel to establish a turn |
| `low_speed_turn` | float | `0` | rudder authority at rest as a fraction of `turn_rate` (water jets, bow thrusters) |
| `drift` | float | `0.15` | sway time constant as a fraction of the yaw one; larger slides more in turns |
| `heel` | float | `1` | degrees of heel per degree per second of turn at full speed; positive heels outward (ships), negative inward (planing boats). Capped at 30 |
| `trim` | float | `2` | degrees of bow-up pitch at full forward thrust; capped at 15 |
| `heave_period` | float | `3` | seconds; the hull settles onto its waterline critically damped at this period |
| `righting_rate` | float | `4` | degrees per second heel and trim move toward their targets |
| `min_keel_clearance` | float | `1` | blocks under the keel below which the water reads as shallow |
| `shallow_drag` | float | `2` | drag multiplier reached at zero clearance |
| `air_cushion` | float | `0` | `> 0`: hovercraft. Highest ground step the skirt rides over; rides land as water, `waterline` = skirt edge, tilts to and is slowed by slopes, sags half this with the engine off. Physics hull underside must sit above it |
| `submarine` | object | absent | present makes the hull a submarine: |
| `submarine.max_depth` | float | `40` | deepest setting, blocks below the surface; server `depthCaps = false` => unbounded (seabed still stops it) |
| `submarine.crush_depth` | float | `60` | past this the hull loses health: 2%/s at the line, ramping to 20%/s at `implode_depth`; destroyed below it => implodes: no explosion, no wreck |
| `submarine.implode_depth` | float | 1.5 x `crush_depth` | past this the hull is destroyed at once; `crush_depth` / `implode_depth` ignored when `depthCaps = false` |
| `submarine.dive_rate` | float | `0.15` | blocks per tick the setting moves while space or shift is held |
| `submarine.max_speed_submerged` | float | `0.4` | replaces `max_speed_forward` once the hull is under |
| `submarine.dive_angle` | float | `12` | pitch adopted while changing depth |

Flooding (hull pools, [§6.6](#66-hit-geometry) kinds `compartment`, `ballast`, `propeller`, `rudder`):

| field | type | default | notes |
| --- | --- | --- | --- |
| `sink_at` | float | `0.6` | flood level (mean lost effectiveness of `compartment` pools) past which the hull sinks to the seabed; 600 ticks sunk => destroyed |
| `flood_draft` | float | half the draft | blocks the hull settles at `sink_at`, linear below |
| `list_max` | float | `20` | degrees of list at `sink_at`, all flooding on one side; side from a `left`/`right` token in the pool id |

- `propeller`, `engine` pools scale speed; `rudder` pools scale turning only.
- `ballast` pools: effectiveness < 1 => depth drifts down at `0.5 x dive_rate x (1 - e)` and rise slows by `e`; `e < 0.5` => the setting is no longer capped at `max_depth`.

### 13.2 Controls and readouts

W and S step the telegraph, A and D put the rudder over, space and shift move a submarine's depth
setting. The helm HUD shows telegraph, rudder, speed in knots, heading, water under the keel (or
`SHALLOW WATER`, `AGROUND`, `BEACHED`) and, for a submarine, depth against setting. Passengers of a
submerged hull do not drown.

`/combinedassault naval spawn <id> <pos> [yaw]` spawns any vehicle fuelled from a console;
`naval status` prints the nearest ship's state; `naval helm <throttle> <rudder>`, `naval depth`,
`naval engine on|off`, `naval fuel` drive it without a player; `naval fire <preset> <from> <target>`
launches a WFLib missile or torpedo preset.

### 13.3 Grounding

The physics hull should run from the keel to the main deck and no wider than the hull at the
waterline: what it spans is what stops it. A seabed shallower than the draft or a bank in the way
stops the hull dead through the ordinary contact stage, a ship climbs nothing (`maxUpStep` is 0), and
the readout says `AGROUND` while the telegraph is set and the hull is not going anywhere. A probe
column ahead of the bow reports shoals before they are met.

### 13.4 Decks, mounts, weapons

A `deck` bone makes the ship a carrier: vehicles that park on it ride it and sleep, players walk it.
Emplacements are ordinary `mount_points`; torpedo tubes are a `missile_holder` feeding a
`combinedassault:missile` weapon, and WFLib' torpedo items are in the `missile/medium` tag.
The shipped hulls are `riverine` (patrol boat, 3 gun stations), `nimitz` (carrier, six `#naval_emplacement`
points, a flight deck), `kilo` (submarine, six tubes), `ghadir` (midget submarine, two tubes, lock-out trunk), `meko_a200` (frigate, 127 mm), `visby` (corvette, 57 mm gun),
`osa` (missile boat, 2 twin guns + 4 launcher housings), `narcosub` (semi-submersible, unarmed), `zodiac` (inflatable, unarmed, 4 seats, slingable) and `lcm3` (landing craft: `cargo` hold
<= 27.2 t behind the bow ramp).
Open well: `waterline` = light draft, floor above it (world water fills anything lower). Physics hull bow = upright face: an edge meets a bank in one point => yaw kick.
Speed: 1 kn = 0.0257 b/t (kilo 0.31 = 12 kn, nimitz 0.77 = 30 kn).
`nimitz` is walked inside (`tools/internal/model_nimitz.py`, `_interior.py`, `_engineering.py`, `_compartments.py`,
`_gear.py`; build with `_paint.py`): hangar bay (floor y 8) with the fantail and forecastle; second deck (y 4.4:
mess, berthing, sick bay, ship's store, fitness room); engine rooms aft of it (two reactor compartments, two main
machinery rooms, enclosed operating station; lower flat y 1.0, gallery y 4.4, hatches up to the hangar); gallery deck
(y 16.1: combat direction, ready rooms, wardroom, staterooms, catapult room, arresting gear); flight deck y 19; island
(flight deck control, electronics, flag bridge, navigation bridge with both seats, pri-fly). The deck and hangar
tractors and carts are scenery with colliders; no aircraft are modelled, the hangar is left clear for vehicles.
Colliders are axis boxes (stairs = one per tread, <= 0.42 rise), interior ones `world: false`; the main box stops
under the engine rooms. Nothing walkable below the waterline (world water would fill it), so the engine rooms sit
higher than the real ship's. Elevators are fixed at deck level. Checks: `model_nimitz_audit.py` (walk routes,
dismounts, gun platforms); in Blender `model_nimitz_holes.py` (see-through faces, z-fighting), `_inspect.py`
(stretched textures, floating pieces, covered signs, fittings through each other) and `_tour.py` (renders every room
and the outside from several angles).
`kilo` seats: `helm` (driver, weapon `crt`: own view = central post, scope = lens on the large sensor mast), `planesman`
(periscope), `sonar`, `torpedo`, `crew` (mess table), all `enclosed`; `bridge` = open sail-top driver seat. Rooms
`interior_control` / `interior_torpedo` / `interior_quarters` (`tools/internal/interior_kilo.py`).

---

## 14. Towing

A vehicle can be hung off another and dragged along behind it, either on a rigid hitch or on a
cable. Both are declared in one block on the vehicle file, `towing`, and both are optional: a vehicle
that says nothing here cannot tow and cannot be towed.

```json
"towing": {
    "hitches": [
        {
            "id": "fifth_wheel",
            "name": "hitch.combinedassault.fifth_wheel",
            "offset": [0, 1.45, -2.65],
            "modes": ["hitch"],
            "accepts": ["#semi_trailer"],
            "max_mass": 4000
        }
    ],
    "towable": {
        "enabled": true,
        "tags": ["semi_trailer"],
        "modes": ["hitch", "cable"],
        "offset": [0, 1.45, 0],
        "axle": [0, 0, -7.22]
    }
}
```

### 14.1 `hitches[]` — what this vehicle can pull with

| field | type | default | notes |
| --- | --- | --- | --- |
| `id` | string | `""` | unique within the vehicle; a saved coupling records it |
| `name` | string | `""` | translation key for the readout; falls back to the id |
| `offset` | Vec3 | `[0,0,0]` | where the joint is, in the vehicle's own frame, like a `seat` socket |
| `modes` | enum[] | `["hitch"]` | which couplings this point makes: `hitch`, `cable`, `sling` |
| `accepts` | string[] | `[]` | vehicle ids, or `#tag` against the towed vehicle's own tags. Empty accepts anything towable |
| `max_mass` | float | `0` | heaviest train this point will take, kg. Zero is no limit |
| `cable_length` | float | `8` | sling: blocks paid out. Cable: cap; paid out = distance at couple time, min 3. Cable coupling also stops the towed heading 100 deg off the tractor's |
| `yaw_limit` | float | `78` | `hitch`: deg the towed heading may differ |
| `recovery` | bool | `false` | underlift: takes the front of any ground vehicle except walkers, wrecks too; `accepts`, the towed side's `modes` and `stowed_by` not asked. Joint > 0.5 above or below the eye => refused |
| `lifted_by` | string | none | switchable part whose clip carries the joint along `path` |
| `path` | Vec3[] | `[]` | joint at evenly spaced clip fractions, first = part off |
| `winch` | object | none | cable: `speed` blocks/s (`0.8`), `max_mass` kg it reels in (`30000`; driving off with the load is not limited by it) |

Ground vehicles without a cable hitch get `tow_rope`: `cable`, 8 blocks, rear of the hull, no `max_mass`.

### 14.2 `towable` — what can pull this vehicle

| field | type | default | notes |
| --- | --- | --- | --- |
| `enabled` | bool | `false` | opt-in for `hitch` / `sling`; ground vehicles + aircraft take a cable regardless |
| `cable` | bool | `true` | `false` => never cable-towed (drones) |
| `tags` | string[] | `[]` | names a hitch can match with `#tag` |
| `modes` | enum[] | `["cable"]` | which couplings this vehicle accepts |
| `stowed_by` | string | none | switchable part id that must be off to couple; on => `NOT_STOWED`, tip `tips.tow.not_stowed`; deploying while towed refused |
| `offset` | Vec3 | `[0,0,0]` | the kingpin, lunette or towing eye, in this vehicle's own frame |
| `lift_eye` | Vec3 | none | where a `recovery` hitch lifts; none => 0.35 ahead of the main hull box's front lower edge |
| `axle` | Vec3 | `[0,0,0]` | the wheels it pivots about while towed; only the ground-plane position is used |

**`axle` is the field that matters.** A towed vehicle is not steered: it rolls, and its tyres do not
slip sideways at the axle, which is what makes a trailer track round a corner instead of being dragged
round it square. Put it at the middle of the axle group that carries the load, on the centreline. For
a tandem, that is between the two. The distance from `offset` to `axle` is the drawbar, and it is
what decides how far the trailer cuts the inside of a turn.

A coupling forward of the axle tows nose first, which is every normal trailer. One behind it is towed
tail first, and that is honoured rather than refused, because a recovery tow of a vehicle that has
lost its front end is exactly that.

### 14.3 What a coupling does

A hitch is a ball joint in the physics step: the coupling is held on the hitch and the pair behave as
one articulated vehicle. The trailer pitches about its own wheels, so it noses down into a dip and
stands up over a crest by itself. A fifth wheel has stops at 78 degrees, and past them the cab drags
the trailer round rather than letting it fold any further.

A cable does nothing at all until it comes tight. Past its length it can only pull, and it hangs in a
visible curve between the two vehicles. That curve is drawn as one instanced rope when GemRender is
present and a vertex at a time when it is not.

The load is real mass on the joint: a trailer holds a truck back up to speed and shoves it along under
braking. A towed vehicle rolls (no ground friction) and pays its own `friction` as rolling resistance.
A coupling more than four blocks past its length parts, as does one held more than 1.2 open for five
seconds.

A sling (helicopter cargo hook) hangs the load by the top centre of its main hull box on a rope of the
sling's length, so the aircraft carries the weight. Hanging: heading follows
the aircraft at 2°/tick, hull righted and spin damped. More than 3 blocks past its length in a tick
=> parted. Released (couple key again) => free fall, landing damage ([§17](#17-cargo-holds-and-parachutes)).
Shipped hooks (`max_mass` = real external-load limit, 8-block sling): `mh60l` 4082 kg, `mi24` 2400,
`w3` 2100, `uh1d` 1760. Slingable: `humvee*`, `m252a1`, `walker_biped`, `walker_quad`, `walker_spider` (28 t: no shipped hook lifts it).

Trains chain: anything towed can itself tow, and a whole train is solved together. A train cannot be
closed into a loop.

Vehicle key `service`: `{"reach": 4, "seconds": 30}` => worst system of every vehicle parked within `reach` blocks up one
band per `seconds`, free, while the owner stands still. Moving off restarts the count.

### 14.4 Controls, commands and trials

`P` couples or uncouples from the driver's seat: if anything is on the back it comes off, otherwise
whatever is in reach of a hitch goes on, preferring a rigid hitch, then a sling, then a cable. Which hitch, which
vehicle and which coupling are all decided on the server.

`/combinedassault tow couple <tractor> <towed> [hitch] [mode]` and `tow uncouple <towed>` do it by hand;
`tow status <vehicle>` prints the whole train with the gap, strain and articulation at every
coupling.

`/combinedassault tow trial <course> [radius] [laps] [speed] [mode]` cuts a ring of test ground and
drives a tractor and trailer round it under a fixed driving law, writing a row per tick to
`combinedassault_trials/`. Courses are `lap` (flat, washboard, ruts, whole-block noise, kerbs and a
crest, one sector each), `flat`, `rough` and `washboard`. `tow trial report` hands back the verdict,
which is the worst of the coupling gap, the trailer's clearance and the articulation chatter.

### 14.5 The shipped pair

`combinedassault:m983` is an 8x8 heavy tractor with a fifth wheel at `[0, 1.45, -2.65]` that takes
`#semi_trailer`, a cable-only pintle hook at the rear bumper, and its own towing eye on the front
bumper so it can be recovered on someone else's cable. `combinedassault:mim104` is the Patriot launcher
trailer: a semi-trailer with its kingpin over its origin, its tandem axle 7.22 blocks behind that. Four `stow_when_towed`
legs, the rear pair soft (they only carry the pads); `scripts/mim104.js` folds the outriggers over them.
Unmanned launcher: [§18](#18-air-defence).

`combinedassault:m984`: recovery truck.
- Underlift: lower -> back up to the front bumper -> `P` -> raise. Lifted vehicle rolls on its rear suspension units. 25 t.
- Winch (`pintle`): probe node "Reel in" / "Pay out" / "Stop winch" with a load on the rope; truck braked while the drum turns, load not advancing for 3 s => stops.
- Wrecks: ground vehicles last 5 min, others 60 s. On a coupling: no expiry, >= 30 s left once let go.

`combinedassault:m777`: towed 155 mm howitzer, `#artillery` on the M983 `lunette` hitch (`hitch`, 8000 kg), tow eye = barrel yoke.
- Elevation `-71.7`..`0`. Traverse unlimited (real gun +-23 deg): cradle clips the wheels below ~20 deg elevation.
- Wheels stay down in firing order (real gun lifts them, sits on its base).
- Part `deploy` (switchable, probe node "Trails": Deploy trails / Stow for towing): clip `deploy` 4 s, trails + stabilisers tow -> ground. Colliders follow the clip: frames `trail_l/r`, `stab_l/r` (`follows_clips`).
- `towable.stowed_by: deploy` => deployed trails block coupling. `gun.needs_on: deploy` => stowed gun fires nothing (any part: `needs_on` = switchable id that must be on; unknown / non-switchable id => load error).
- `screens` (vehicle level): `{"<id>": {"layout", "kind"? "gun_computer" | "dash" | "sight", "part"?, "max_fps"? 20, "units_width"? 192}}` binds the model's `screen_<id>` slot mesh (material `extras.textureSlot: "screen_<id>"`, textured quad, UVs 0..1 across the screen) to a layout. Pose, bone, size, normal = the mesh. Drawn unlit through GemRender direct path (`GemScreens`, after the body). Binding without slot => error log, skipped; `screen_*` slot without binding => warning. `gun_computer`: `part` default = first weapon part. `sight`: live picture of `part`'s sight (pose, aim, zoom; operator's sight mode, else optical) + layout over it (subject `computer`, + `zoom`; `combinedassault:tank_sight` = reticle / state / round / EL / AZ), 512 px wide, passes only while the local player rides the vehicle outside SCOPE and the screen drew last frame, <= `max_fps`; operator of `part`: `magnification_change` toggles OPERATOR <-> SCOPE (full-screen sight), `switch_scope` in SCOPE steps zoom. `dash` (any vehicle): subject `dash` = `speed` km/h, `rpm`, `max_rpm` (NaN without transmission), `fuel` 0..1, `gear` (R / N / 1..; no transmission: R / N / D by travel), `tool` (a tool weapon works), `check_engine` / `check_tires` (engine / wheel cell worse than PRISTINE), `handbrake`, `engine_on`; any subject `vehicle.engine_speed` 0..1 (0.6 = idle); `mfd` on a walker: subject `walker` = `speed` km/h, `gait`, `height` / `highest` / `lowest` / `lowest_walking` (blocks off standing), `legs_lost`, `off_balance` 0..1 (driver's client only, else 0); widget `combinedassault:walker_stance` (`w`, `h`); layouts `walker_stance` / `walker_systems` / `walker_stores` / `walker_map`; layout `combinedassault:dash`. Layout: `scaling: absolute` + `size: [w, h]` (design size); fitted into the quad, bars where aspect differs. m777: `screen_computer` on `traverse`, layout `combinedassault:gun_computer` (subject `computer`: state STOWED / UNLOADED / LOADING / READY, elevation, azimuth, level-ground range + time of flight, round, load progress, crew, hull pitch / roll, stops).
- Model: `tools/internal/model_m777.py` -> `m777_paint.py`.
- `crew.required`: `gun` gunner, `loader` + `assistant` loaders; `loading: manual` => one loader to load, both => reload * `crew.loaderReloadMultiplier`.

---

## 15. Pylon missiles

- Rack = `missile_holder`, one `station` socket per station ([§4.6](#46-other-part-types)), fed to a `missile` weapon with
  `missile_holder` + `holder_only` ([§5.4](#54-missile)). Right-click with a tagged round => first free slot of
  the first holder that accepts its size.
- Probe node per station, on foot: fitting round carried => load that station; loaded + empty hand / round carried => unload. Same for weapon `round_bones` stations when `ammo_capacity` == bone count (jet pylons): load fills the next bone, unload empties the lowest loaded.
- WFLib round: its own preset flies to the aim point, or homes on the lock; leaves the station tail on the
  vehicle's velocity. Preset ascent `air_launch` => 8 ticks motor cold, then attack. Ground vehicle, ascent `ascent`,
  no cold launch => + ascent speed along the station: climbs at the tube angle; level tube => attack at once.
- `missile/small` = station-sized (≤ 1.9 long, ≤ 0.36 across): wfcore's `missile_atgm`, `missile_atgm_frag`,
  `missile_guided_rocket`, tagged from wfcore's data. No WFLib airframe outside `atgm`/`guided_rocket` fits.
- Slot fires any WFLib round (§5.3); fit = `wflib:missile/<size>` tag alone.
- Drawn: WFLib airframe at true size; any other round, its item sprite.
- Selected round (`F`, map fire mission): lowest slot of that kind; none loaded => nothing fires.
- `POD` = MLRS cell: `wflib:missile_gmlrs`, `missile_gmlrs_aw`. `POD_LARGE`: `wflib:missile_atacms`.
- `pods` holder: slot i = seated pod's tube i; pose = pod tube offset (x, y) from the `station` sockets' centroid, station 0 rotation; length = pod's. No pod => no slots. Pods: `wflib:pod_gmlrs` (6 x `missile/pod`, tubes = `m142` stations), `wflib:pod_atacms` (1 x `missile/pod_large`, centred).
- Right-click with a pod => seated; previous pod, as loaded, to the player. Pod item use = fill empty tubes from the inventory; sneak-use = unload.
- Seated pod dry + stores hold a loaded pod + crewed => `pod_swap_time` => swap; empty pod to the stores.
- Shipped: `mq9` (UAV, six stations); `m142` (pod on the elevating launcher: holder frame under the launcher's `pitch` frame; `default_pod` `wflib:pod_gmlrs`).

## 16. ERA and slat

`addon_armor[]` on the vehicle file: flat panels players fit, refill, strip and weld in place. Trace-only:
never collide, never deck.

| field | type | default | notes |
| --- | --- | --- | --- |
| `id` | string | *required* | unique per vehicle; save key |
| `kind` | `era` \| `slat` | `era` | |
| `bone` | string | `""` | model frame carrying it (turret, door => moves with it); `""` = hull frame; unknown => dropped, warned |
| `center` | Vec3 | `[0,0,0]` | vehicle-local blocks, rest pose. ERA: on the hull face; slat: bar plane |
| `normal` | Vec3 | `[0,0,1]` | outward |
| `up` | Vec3 | `[0,1,0]` | projected onto the panel; slat bars run across it |
| `width` / `height` | float | `1` / `0.5` | blocks |
| `cells` | `[cols, rows]` | `round(w/0.40)`, `round(h/0.25)` | ERA bricks; ≤ 64 |
| `standoff` | float | `0` | slat bracket length, drawn only; physics measures the real gap to the hull |
| `surface` | object | absent | baked `{center, normal, up, residual}`; replaces the authored frame. Do not hand-edit |

An `era` / `slat` role quad supplies the frame and size ([§6.7](#67-sockets)).

Authored frame = where to look; `tools/bake_addon_armor.py [vehicle...] [--pack dir]` fits it to the glTF
triangles at rest and writes `surface`. ERA: plane through the outermost skin under the panel (hits within
0.12 of the shallowest). Slat: authored orientation, centre = skin + `standoff`. Re-run after moving a point or
changing the model. `residual` > ~0.08 => panel spans a bend: split it. Panels up to 1 block behind a
collider's face still meet rounds first.

Slat bars: `floor(h / 0.09)`, 15 mm across, 50 mm deep.

### 16.1 Items

| item | fits | cost | removal |
| --- | --- | --- | --- |
| `era_brick` | `era`, light (`combinedassault:era_light`) | 1 / cell | live bricks back, spent = scrap |
| `heavy_era_brick` | `era`, heavy (`combinedassault:era_heavy`) | 1 / cell | same |
| `slat_panel` | `slat` | `ceil(w*h)` | `floor(cost * condition)` |

Right-click a point with a kit: empty => fit; same ERA type, spent cells => refill. Mount nodes (kit or `#hull_tool`
carried): fit / refill / remove / weld. Weld = carried `#hull_tool`; bent bar free, broken bar 1 of
`#combinedassault:slat_repair_stock` (iron, steel ingots). Holding a kit or a `#hull_tool` outlines valid points.

### 16.2 What they do

| threat | light ERA | heavy ERA | slat |
| --- | --- | --- | --- |
| `heat` | jet `-65%`, fires | `-75%`, fires | nose on bar => fires 0.3–0.6 off hull, jet `/(1+0.6*gap)`; body wedged (60–110 mm) => `80%` dud, else jet `x0.5` |
| `tandem_heat` | precursor spends brick, jet untouched (`tandem_cut` 0) | same | wedged => `10%` dud, else jet `x0.9` |
| `kinetic` | `-5%`, fires ≥ 20 mm | `-35%`, fires ≥ 35 mm | bar struck or body wedged => bar broken, `-15 mm` |
| `small_arms` | stopped, brick survives | same | bar struck => stopped; gap => through |
| `he` | fires ≥ 25 mm; blast unchanged | fires ≥ 40 mm | bar or wedge => bursts on cage |

- Every panel = a leading layer of the plate walk: `AddonStrike.Lead` (cuts + standoff gap, path order) feeds `HullResolver.resolve(.., lead)` before the entry plate => same budget as plates; `Result.penetrationScale` deleted. Cut `keep` = `PlateWalk.cut`; slat standoff = `PlateWalk.gap`. `Result.damageScale` (`Lead.scale(kind)`) = same cut on direct-hit damage for rounds without penetration.
- ERA cut x `clamp(sin(obliquity)/sin 60°, 0.3, 1)`; within 12% of a brick edge x0.5. Spent cell = hole.
- Brick detonation: `blast_kg` + `fragments` of its type as a `BlastPayload` (wflib `ExplosionAEF`, 1.2-block entity reach, no blocks) => vehicles resolve it as a `BlastTarget`, infantry take the blast. Brick on a hull plate thinner than `back_plate_mm` (KE RHAe): `flyer` replaces `fragments`. `sympathetic` chance per neighbouring cell (8-neighbourhood), one hop, no chain.
- Fragments initiate mounted bricks: `BlastRays` counts the fragments of the blast's payload landing on each live brick; one fragment with energy `>= fragment_initiation_j` sets it off. Brick fragments stay under every shipped threshold: no chain. Integral arrays are not set off by fragments or blast.
- Blast: `BlastRays` pass (also the plates' sample rays, 3.7 Warhead payloads): 1024 rays over reach `2*size`, fixed energy each => fluence `~size/d^2`. First surface consumes: hull,
  live brick (ERA ignores blast, shields). Bar takes cover `c = (15 mm + 50 mm*tan) / pitch` of a ray, passes
  `1-c`; bend `= sum c * 2*size*(4pi/1024)*(1-d/reach)^2 / (pitch*width)`, < 0.05 ignored. Hull blast damage x
  surviving ray share.
  WFLib shaped charge: rays inside its cone only; hull outside the cone takes nothing.
- Wedge = body diameter > gap between present neighbours; a broken bar doubles the gap.
- Round penetration 0: the same cut applies to direct-hit damage.
- Threat = the WFLib round's (`wflib:heat` 450 mm, `wflib:ap` 550 mm, shells otherwise `he`; cartridges by warhead;
  missiles `heat` for `shaped_charge`, else `he`).
- A burst on a panel moves the warhead's blast there (`ProjectileStrikeEvent.detonation`).
- TACZ rounds (taczwf + WFLib): hit test via `PreciseHitbox` (hull + panels, not the AABB); threat and
  warhead per ammo id, taczwf `taczwf/ordnance`. RPG-7 = 85 mm `heat`.
- WFLib missiles: the warhead's jet resolves the hull (3.7 Warhead payloads) after the brick it burst on.
- `/combinedassault ballistics addon fill <era_light|era_heavy|slat|arrays> | clear | stats | shoot <mount> <round> [obliquity]`:
  nearest vehicle with `addon_armor` (or an integral array) within 32 blocks; `arrays` refills every integral array.
- Shipped vehicles: mount points only, nothing fitted. `m1a2` socket frames unbaked.
- ERA behind a slat point: legal; a held kit aims at its own kind through the other.
- Folding ramp: no slat on it (ramp down => cage below ground).

### 16.3 `era_types`

`combinedassault/<ns>/era_types/<path>.json`, id `<ns>:<path>`; parsed before vehicles, replaced on `/reload`; bad value => load error naming the type. Items `era_brick` / `heavy_era_brick` need `combinedassault:era_light` / `era_heavy`; other types serve integral arrays and any pack-registered fit. Both ship with the mod, not a pack; a pack def of the same id replaces them.

| field | default | notes |
| --- | ---: | --- |
| `heat_cut` / `kinetic_cut` / `tandem_cut` | 0 | fraction of penetration removed at >= 60 deg obliquity (0..1) |
| `kinetic_initiation_mm` | 20 | smallest `kinetic` / `efp` calibre that fires it; `small_arms` never |
| `he_initiation_mm` | 76 | same for `he` / `hesh` |
| `fragment_initiation_j` | 4000 | one fragment's energy |
| `thickness` | 0.10 | blocks, along the panel normal |
| `back_plate_mm` | 0 | hull plate under it thinner than this (KE RHAe) takes the `flyer` |
| `sympathetic` | 0 | chance per neighbour (0..1) |
| `blast_kg` | 0.1 | brick blast, TNT-equivalent (> 0) |
| `fragments` / `flyer` | none | `{count, mass_g, speed}` |

Shipped: `era_light` (Kontakt-1 class), `era_heavy`, `kontakt_5` (heat 0.5, kinetic 0.3), `relikt` (`tandem_cut` 0.45, unused by shipped vehicles). Estimates: `fragment_initiation_j`, `sympathetic`, `blast_kg`, brick fragments, flyer plates, `back_plate_mm`, `era_light` HE 25 mm, `kontakt_5` figures.

### 16.4 Integral arrays

Factory-fitted bricks of an `armor.plates` plate: first layer `{"era": "<ns>:<type>", "cells": n}` (1..64), beside `los` or solid layers; the bricks are not RHAe (`nominal` excludes them: the Kontakt share lives in the layer, not the face figure).

```json
"ufp": {"facing": "front", "slope": 68, "los": {"ke": 490, "ce": 550}, "layers": [{"era": "combinedassault:kontakt_5", "cells": 28}]}
```

- Cell under a strike = `EraGrid` tiling of the plate plane (0.40 x 0.25 m cells, `ceil(sqrt n)` columns, wrapping, in the part's rest frame); neighbours = 8-neighbourhood.
- Walk: entering crossing only; live brick the threat sets off (`EraType.strike`) => `PlateWalk.era` cuts the budget and lists `WalkResult.eraHits`. `resolve` reads state through `HullBody.eraLive` and never spends: `IntegralEra.commit` spends once the shot is final (`DamageSystem` after the round's resolve, the warhead's jet in `VehicleBlastResolver`). Strike-event resolve + `DamageSystem` resolve see the same bricks.
- Direct hit by `he` / `hesh` (no penetration to walk): `IntegralEra.strike` spends the brick under it when the calibre reaches `he_initiation_mm`.
- State: `AddonArmorLayer` (plate id -> spent bit mask), NBT `AddonArmor.Arrays`, rides `ServerAddonArmorSync`. `/combinedassault ballistics addon stats` lists arrays; `fill arrays` refills.
- Shipped (`kontakt_5`): T-90 `ufp` 28 cells, `turret_front` 5, `turret_cheek_a` / `_b` 12 each; T-84 `ufp` 64, `turret_front` 12, `turret_cheek` 7, `turret_side` 26. Cells = bound area / 0.1 m2 (cap 64).
- Gaps: two rounds in one tick (TACZ split hurt) resolve the second against the spent brick; fragments and blast do not set arrays off.

## 17. Cargo holds and parachutes

`cargo`:

| field | type | default | notes |
| --- | --- | --- | --- |
| `door` | part id | *required* | switchable part closing the hold; open vehicles too (`m172`: ramps raised = load lashed down) |
| `max_mass` | float | `0` | kg over stowed vehicles' current mass; `0` = no limit |
| `bay_center`, `bay_size` | Vec3 | from `cargo_bay` socket | box, vehicle frame; both required |
| `winch` | Vec3 | none | side-door hold: loading spot (centre of the parked load, ground level, vehicle frame); needs a `combinedassault:cargo_winch` interaction |

- Door shut => every vehicle with origin in the bay stowed: entity NBT inside the carrier (no tick, no collision; saved, unloaded, dimension-changed with it), drawn rest pose / authored paint, mass added to the carrier. Mounts on a stowed vehicle stow with it.
- Close refused (reason to the player; pilot boarding leaves it open) while a vehicle in the bay is occupied, tow-coupled, outside the box by > 0.3, or over `max_mass`.
- Door open + carrier on ground or ship afloat, below 0.3 b/t => all back at their stowed pose. Airborne => fitted-parachute vehicles leave rear-first (bay -Z end, 3 blocks below and behind), one per 20 ticks; unfitted never leave.
- `winch` set => no drive-in, no roll-out on opening. Interaction on foot: nearest vehicle with its box within 2 of the spot -> foremost free stretch of the bay, and back (load nearest the door first). 5 s, creative at once; walking off, damage or moving off cancels. Needs door open, carrier standing on the ground.
  - Load: rest box (body + parts + mounts) inside `bay_size`, empty, uncoupled, not locked to the player, `max_mass`.
  - Unload: leaves the hold 3 s after the work, only if the spot is still clear and the carrier still stands; else stays aboard. Ground within 1.5 of the spot's height.
  - Airborne, door open: chuted loads leave 3 below the hold at the spot's x, z.
- Carrier destroyed or `/kill`ed => cargo released in place (`winch`: beside the door if clear). `discard` (figure box, `/combinedassault reload`) keeps it in the NBT.
- Rebuild failure (vehicle id gone, UUID taken) => stays stowed, logged. Def loses `cargo` => saved hold carried unread.

Landing (ground vehicles; aircraft excluded): touchdown faster than 9 m/s vertical hurts, damage = `2 * max_health * ((v - 9) / 16)^2` at the hull bottom (25 m/s = wreck). Sprung hulls land on suspension, which reports no contact impact.

Transfer cargo: hull-node row `Transfer cargo with <vehicle>` per other vehicle with a hold within hull-box gap (Euclid) `transferRange` (`combinedassault/cargo-server.toml`, default 8). No `interactions` entry needed. >= 2 partners => one row `Open transfer wheel` instead: radial (click picks, Esc cancels), nearest 8, snapshot at open; pick re-validated server-side as the per-vehicle row.
- Menu = two holds, no player inventory. Click / drag / shift-click only; throw, swap, clone, collect-all, click-outside ignored.
- Carried on close => source hold, other hold, then player inventory (only if both full or source removed).
- A vehicle is in <= 1 open transfer menu; second opener refused (action bar). Claim stale once owner's `containerMenu` != it.
- Closes: either vehicle removed, gap > range + 2, player out of probed vehicle's reach, lock denies.

Cargo parachute (`combinedassault:cargo_parachute`): use on a vehicle to fit, sneak-use to take back (survival 3.3 s, creative at once); not aircraft or UAVs. Model + hand clips: `tools/cargo_parachute.py`. Opens falling > 0.6 b/t, or 10 ticks after leaving a hold. Quadratic drag to 0.35 b/t (7 m/s), opening shock <= 0.5 b/t per tick, rights the hull; spent on ground/water. Canopies: one per 8 t, up to 6.

## 18. Air defence

- Per station: `air_defense` ([§4.4](#44-weapon-stations--weapon-auto_weapon)). Shipped: `mim104` (`remote`; four `LARGE` canisters on the elevating launcher; `indirect_fire` map); `laser_trailer` (LOCUST module on towed chassis), `laser_emplacement` (LOCUST cabinet; `mountable` `naval_emplacement`): weapon `laser`; turret = part mounts `weapon/locust/locust_yoke` (yaw node) + `locust_head` (pitch node).
- Laser station `AUTO`: same battery; lead speed 1e6, fire = beam tick with clear line, energy-gated. Damage: wflib `LaserDamage` per vehicle mass (kg) + nominal armour of the face toward the source; `DamageSystem` LASER = no threshold, THERMAL wear at nearest hull point. Measured: Mavic burns, MQ-9 > 95 % after 100 beam ticks (`LaserGameTest`). Probe: no salvo / interceptor rows.

| field | default | |
| --- | --- | --- |
| `range` | `384` | engagement + own radar range, blocks |
| `mast` | `3` | own radar antenna height |
| `min_elevation` / `max_elevation` | `15` / `80` | launch window, degrees up; lead point outside => clamped |
| `salvo_spacing` | `10` | ticks between rounds of a salvo (>= weapon `shoot_interval`) |
| `cooldown` | `40` | ticks after a salvo |
| `dwell` | `40` | laser station: beam ticks per engagement (replaces salvo/spacing) |

- Hull node: mode `MANUAL` / `AUTO`, target source (radar network / own radar), engagement timing CLOSE / EARLY, salvo 1 / 2, claim / release.
- Owner = claimed side (WarForge faction, else scoreboard team), else crew team. Settings, claim and UAV controller pairing: owner's allies only; anyone while unowned. Missiles carry the owner's side.
- `MANUAL`: operator via UAV controller. `R` locks the engageable missile / drone nearest the sight line (3°) => launcher tracks it; fire => interceptor LOCKed on it, else NEAREST. Map fire missions ([§9.3](#93-fire-missions-from-the-map)) offer non-interceptor rounds only.
- `AUTO`, station empty: WFLib `InterceptBattery`; launcher laid on the lead point's bearing, elevation clamped to the window; interceptors only.
  - CLOSE: track inside the station's range that resolves to a loaded entity (line of sight by the net's own rules).
  - EARLY: nearest hostile CONFIRMED track on the owner's net, range and LOS ignored; meet point from `Lead.time`, then the racked round's speed / fuel / intercept chance launch a sim interceptor locked on the tracked id. No track => "no radar coverage", holds.
  - radar network: owner's recon net picture; none => "no radar coverage", holds.
  - own radar: surveillance radar registered on the owner's net (feeds it too).
  - Unowned => private net: the shared unaffiliated net reads unaffiliated missiles as friendly.
- Interceptor leaves along its canister (WFLib `intercept` ascent keeps a launch velocity).
- `remote` vehicles = `InterceptTarget` class: `remote.autonomy` (UAV body) => `DRONE`, else `VEHICLE` (side = claim, else operator faction). Gap: manned aircraft/vehicles are not => never engaged.

### 18.1 Vehicle AI

| field | default | |
| --- | --- | --- |
| `mode` | `OFF` | placed mode: `OFF` / `AUTO` |
| `range` / `min_range` | `32` / `3` | blocks; held target dropped past 1.1 x `range` |
| `scan_interval` | `10` | ticks between searches while targetless |
| `energy_per_tick` | `0` | vehicle energy drawn per tick while not OFF; short => idle |
| `aim_tolerance` | `5` | degrees off the solution that still fires |
| `thermal` | `true` | sees invisible |
| `indirect` | `false` | no sight line: target column open to sky (`MOTION_BLOCKING` <= target top); laid by `indirect_fire` on `arc` |
| `arc` | `high` | `low` / `high`, indirect only |
| `classes` | hostile, missiles, autonomous | initial target classes |
| `direct` | absent | indirect station: second profile (same keys) for mode `AUTO_DIRECT`; its `indirect` / `classes` / `direct` ignored |

- Runs while station empty, part intact, powered (`need_power`). Reload / pod swap proceed unmanned while mode != OFF.
- Modes `OFF` / `AUTO` / `AUTO_DIRECT` (`direct` profile) / `QUEUE` (needs `indirect_fire`: fires listed points, oldest first).
- AUTO: nearest acceptable in sight, kept until dead / refused / out of sight. Lead = target motion relative to the mount x flight time of `leadSpec` (3 passes); laser / homing missile => no lead, missile gets the target as lock.
- Classes (`TargetClasses.CLASSES`, wheel wedges, disjoint): `hostile` (`Enemy`, dragon parts), `passive` (animals, ambient, water, NPCs, golems), `players`, `aerial` (fixed / rotary wing, not autonomous), `ground` (every other vehicle: wheeled, tracked, ships, emplacements), `autonomous` (engageable `InterceptTarget` DRONE: `remote.autonomy` UAVs, wflib drones), `missiles` (engageable `InterceptTarget` MISSILE); other mods register more.
- Always refused: creative / spectator players, own hull + riders, same recon side, `never` list, `VehicleAI.VETOES`. `always` list engages despite the classes; both lists take player names (case-insensitive) or entity type ids, 64 x 96 chars, an entry already listed removes it.
- Probe: one `Targets` row opens the `ActionWheel` (server-built slots, clicks return as probe actions): class wedges toggle, the lists slot opens the two list slots, each opens its entries for removal (8 per wheel, over the cap from the probe row). Two text rows add/remove list entries (player names or entity type ids). Queue point row `x y z`.

---

## 19. Autonomy

`remote` fields:

| field | default | notes |
| --- | --- | --- |
| `crewed` | `false` | `true` => seats boardable too; remote only while a PDA operator is connected |
| `camera_seat` | `0` | seat whose sight is the lens |
| `link_range` | config `defaultRange` (4000) | blocks; honoured iff config `perVehicle`; config `rangeCap` (> 0) clamps it |
| `net_max_kg` | config `defaultNetKg` (25) | honoured iff config `perVehicle` |
| `autonomy` | absent | below; absent => manual only, and `InterceptTarget` class `VEHICLE`, not `DRONE` |

`remote.autonomy` => `VehicleDrone`: wflib `ControllableDrone` (missions, squads, telemetry, pads). Autopilot follows `AbstractVehicle.mobility()` (rotary, fixed wing, wheeled, tracked, ship); `NONE` (default) => spawn error.

| field | default | notes |
| --- | --- | --- |
| `tasks` | `[]` | wflib `DroneTask.Kind` ids flown: `moveto`, `loiter`, `exfil`, ...; others refused at dispatch |
| `cruise_speed` | wflib `0.75` | blocks/tick |
| `cruise_altitude` | wflib `40` | blocks AGL; ground pilot forces `0` |
| `min_speed` | `0.8` | fixed wing: orbit / climb-out floor; rotates at 0.9x on the roll |
| `release_speed` | cruise | attack-run speed, blocks/tick |

Pilot by class: `multirotor` => `Multirotor.step` setpoint; rotary => hover loop with velocity target; `fixed_wing_vehicle` => aim + throttle steps, slow setpoint = orbit; wheeled/tracked => steer + bang-bang speed. `generic` has none (refused).

- Plans fly only while nobody is aboard: remote pilot suspends; dismount => resumes from current position.
- Airborne => engine on, own chunk tickets along the route; landed IDLE => engine off.
- Charge = energy / full-power burn x wflib hover drain => wflib reserves apply unchanged.
- Drone pad: an idle body within 8 blocks that flies the kind takes the pad's dispatch before a wflib drone is spawned; home = pad.
- Gaps: fixed wing lands by descending orbit (no runway approach); ground pilot has no path planning.

---

## 20. Loadouts

```json
"loadouts": [
  {"id": "plain", "flight_mode": "stabilized"},
  {"id": "kamikaze", "part": "hardpoint", "payload": {"type": "combinedassault:warhead", "arming_ticks": 40}, "flight_mode": "fpv"}
]
```

| field | notes |
| --- | --- |
| `id` | lang `loadout.combinedassault.<id>` |
| `part` | `payload` part the hardware goes on; absent = nothing to fit |
| `payload` | type + config, with `part` (both or neither, else load error); strapped items = cost |
| `flight_mode` | multirotor default on selection |

- First loadout applied at first spawn. Modding tool button cycles: free, strapped hardware back to the player.
- Probe node on current loadout's `part`: strap one accepted item per action; take off => refund.
- UAV + use with item: current payload accepts => strapped; else first payload loadout accepting it selected, then strapped. Item fits => hull probe storage row omitted (else it claims use).
- Load errors: unknown part, not a payload part, unknown payload type.

| payload type | holds | trigger | config |
| --- | --- | --- | --- |
| `warhead` | 1 `#wflib:drone_explosive` (wflib `StrappedExplosive`) | impact >= `fuze_speed`, operator (LMB), shot down => consumes drone; release (secondary shoot) => unpowered wflib round, drone velocity, impact fuze | `arming_ticks` 40, `fuze_speed` 0.12, `hit_damage` 30, `slots` 1 |
| `grenade_rack` | `#mineassault:drone_droppable` `ChargeItem`s | operator only; one dropped per trigger, drone velocity, full fuse | `slots` 4 (<= 4 synced) |
| `speaker` | 1 `wflib:loudspeaker` (0.6 kg) | none; carrier radio voice = SPEAKER | - |

- Autopilot STRIKE ([§19](#19-autonomy)): offered only while loaded; rack drops one per release tick (stick); `warhead` => terminal dive on the aim point.
- Shipped: `mavic`, `amazog` (plain / kamikaze / bomber / speaker).
- Radio (wflib `RadioCarrier`): synced `RADIO` station, NBT `Radio`; voice = SPEAKER if `speaker` loaded, else CABIN for non-UAV hulls with seats and not destroyed. Key K (`radio_station`) cycles while riding; PDA Radio app for linked bodies. HUD `hud/radio`.

## 21. Hardware kits

Gun = kit def; vehicle part = typed `hardpoint`. Fitted / taken off in the field with the kit item, no modding tool.

```json
// combinedassault/<ns>/hardware/m2.json
{"model": "combinedassault:models/weapon/m2/m2.glb", "weapons": ["combinedassault:gun_12.7mm"],
 "fits": ["pintle", "tripod"], "install_ticks": 120, "station": {"optical_sight_type": "operator", "zoom_max": 2}}

// vehicle part (type combinedassault:weapon; `weapons` only without `hardpoint`)
"hardpoint": {"node": "weapon", "accepts": ["tripod"], "fitted": null,
  "overrides": {"combinedassault:m2": {"vehicle_name": "entity.combinedassault.spg9_m2", "rot_info": {"x_rot_min": -30}}}}
```

| kit field | notes |
| --- | --- |
| `model` | mount glTF, grafted under the hardpoint `node`; role nodes `seat`, `view`, `bolt`, `eject`, `sight`, `sight_lens`, `hit`, `hit_surface`, `hand`, `belt` only; clips `fire` / `reload` / `unjam` ([§6.4](#64-part-clips)); state nodes (below) |
| `weapons` | [§4.5](#45-the-weapons-list) entries; each gets `kit` + `save_id` `<kit>/<weapon>` |
| `fits` | hardpoint classes (free strings) |
| `install_ticks` | fit / take off duration, default 100 |
| `station` | weapon part keys over the hardpoint part's own |
| `item` | another mod's item id the kit is carried as, instead of `hardware`: fit takes that stack (data kept on the part, NBT `KitItem`), take off gives it back; unregistered => kit absent (no error; overrides naming it skipped) |
| `replaces` | kit id hidden while this kit loads; that id resolves here (`fitted`, overrides, saved `Kit`) |
| `belt` | `{link, pitch}`: wflib `BeltChain` links (link glTF, pitch m) `belt` 0 -> 1, MA `BeltView` boxed: box mouth > 3 mm off rest => 4-link stub; links = remaining rounds; shots advance it |

| hardpoint field | notes |
| --- | --- |
| `node` | vehicle glTF node the kit model grafts under |
| `accepts` | classes; kits = every loaded kit with a `fits` class here, by id; none => load error |
| `optional` | bool, default false: every fitting kit's mod absent => vehicle still loads, hardpoint empty (else vehicle skipped) |
| `fitted` | kit at first spawn; absent / null = empty |
| `overrides` | kit id -> station keys for this vehicle only (`seat_offset` beats the kit model's `seat` / `view` sockets), + `vehicle_name` (lang key: vehicle display name while fitted), + `node` (graft node for that kit: a model in another frame) |
| `fired_by` | weapon part id: kit weapons join that station's list (after its own), mounts stay on this part; this part `is_seat: false`. Kit off => station falls back to its next weapon |
| `door` | switchable part id: fit refused until on + clip run out; closing it refused while a kit is on (probe, key, pilot-boarding auto-close skips it); kit `fitted` at spawn => on. Unknown / non-switchable => load error |

- Kit `model` not in a CA pack => read from any other wflib pack host (MineAssault's).
- Station keys: `pose`, `dismount_offset`, `protect_passenger`, `passenger_can_use_item`, `crew_roles`, `rot_info`, `bolts`, `ejects`, `ammo_capacity`, `firing_mode`, `operator_on_weapon_unit`, `lock_sensor_type`, `optical_sight_type`, `with_*`, `loading`, `zoom_min`, `zoom_max`, `crosshair_style`, `handling`, `optic`, `rangefinder`, `seat_offset`. Other key => load error.
- Merge: part (glTF sockets applied) < kit `station` < hardpoint override; objects (`rot_info`) merge by key, else replace.
- No kit => no gun: `currentWeaponId` null, kit mounts hidden and unhit, never fires. Seat switch cycles within the fitted kit; modding tool swaps refused.
- Item `combinedassault:hardware`, component `combinedassault:hardware_kit` = kit id; name lang `hardware.<ns>.<path>`; drawn from the kit model. Recipes: result `{"id": "combinedassault:hardware", "components": {"combinedassault:hardware_kit": "<kit>"}}`.
- Probe node `hardpoint:<part index>`: empty => one timed `hardpoint_fit` row per OWNED kit only (arg = part << 8 | kit index; carried or in inventory, creative = all), item consumed; none owned => one grayed `Mount hardware`; >= 4 owned => one `Open hardware wheel` row (`hardpoint_wheel`) -> radial, pick requests the same `hardpoint_fit`; fitted => timed `hardpoint_take_off`, item back. Refused: wreck, part detached, kit already on, eye > 4 blocks from pivot, pivot > 1.5 m behind hull surface from the eye, a seat of the part occupied, item missing (creative exempt).
- NBT `Kit` (id, "" = empty) per hardpoint part.
- Shipped kits: `m2`, `kord` (`pintle`, `tripod`, `door`), `m2_remote` (`remote`; crew under armour: no `hand` / `sight` sockets, station keeps the vehicle's sight; `tools/internal/stage_m2_remote.py`), `mk19` (`pintle`, `tripod`), `spg9` (`tripod`), `tow` (`tow`: EO station, 4x / 12x sight, -20..10; clip `reload`, `ammo_can` = missile container; fitted to the Humvee's shield and ring; `tow_paint.png` => olive surfaces take the vehicle's finish; model `tools/internal/stage_tow.py`), `m134`, `pkm` (`door`), `ma_pkm` (replaces `pkm`), `ma_m240b`, `ma_m249` (MineAssault item; `door`, `pintle`), `ma_lahti_l39`, `ma_ntw20`, `ma_trex`, `ma_alligator` (MineAssault item, `mineassault:shoulder_only`: carry-only, hand-held on an exo shoulder rig only; fitted from the carry; `at_tripod`), `ma_m2`, `ma_kord`, `ma_mk19`, `ma_spg9`, `ma_m134` (MineAssault `ma_crew` item, same; `replaces` the native kit, CA model / weapon / station kept) (MA kits: model + weapon from `tools/internal/stage_ma_kits.py`: MA glb + belt box / magazine `ammo_can`, `reload` = MA empty reload (belt / box / internal), manual action `fire` = MA `cycle`: parts + `action` hand goals; `belt` = MA belt link), `stinger_pod` (`arm`: IR station, 4 rounds; model `tools/internal/stage_stinger_pod.py`), `spray_pod` (`door`; weapon type `combinedassault:spray_pod`: `max_capacity` = tank mB, `mb_per_shot`, `radius`; no reload; filled through the vehicle `FluidHandler.ENTITY` tank 1+; fuel-spec fluids go to the fuel tank only; model procedural `tools/internal/stage_spray_pod.py`). Class `arm` also: `m134`, `m2`, `kord`, `mk19`, `ma_m134`, `ma_m2`, `ma_kord`, `ma_mk19`, `ma_lahti_l39`, `ma_ntw20`, `ma_trex`, `ma_alligator`. Hardpoints: `walker_biped` right arm (`arm`, M134, `fired_by` turret), `humvee` roof (`pintle`, `tow`, empty), `riverine` bows / stern (`pintle`, M2 / M2 / Mk 19), `spg9` weapon tripod (`tripod`, empty, `kneel`), `at_tripod_sit` / `at_tripod_prone` / `at_tripod_stand` (`tripod` + `at_tripod`, `optional`, empty, `sit` / `prone` / `stand`; SPG-9 tripod rescaled by `tools/internal/stage_at_tripod.py`; `spg9` kit seat = model socket over the pivot => override `seat_offset` per tripod, eye 1.62 / 1.0 / 0.31); `door`, `door` key: `mh60l` door guns (M134, `gun_window_*`), `w3` door gun (PKM, `cabin_door_r`), `ch47` door guns (M134, `gun_window_*`) + ramp gun (M2, `cargo_doors`).
