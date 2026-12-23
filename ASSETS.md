# Asset licensing

Code: GPLv3 (`LICENSE.txt`). Assets below; paths under `src/main/resources/`.

| Assets | Author | Terms |
|---|---|---|
| `combinedassault_packs/combinedassault/.../{models,textures}/{aircraft/mq9,aircraft/mavic,ground/m983,ground/mim104,ground/m777,ground/m113,emplacement/m252a1,emplacement/spg9,ships/*}`, `models/effect/m113_track_link.glb`, slot icons, `assets/combinedassault/textures/{entity/addon_armor,entity/tow_cable,item/*}.png` | MrNorwood | CC BY-NC 4.0 (`LICENSE-CC-BY-NC-4.0.txt`) |
| `combinedassault_packs/combinedassault/.../{models,textures}/{ground/m1a2,ground/t84,aircraft/b2a,aircraft/ah64d,aircraft/ah_6,aircraft/mh60l,aircraft/mi24,aircraft/ka52}`, `models/effect/{m1a2,t84}_track_link.gltf`, their slot icons | EMB4 (MCHeli 1.0.3 `tanks/{m1a2,t84}`, `planes/b-2a`, `helicopters/{ah-64,ah-6,mh-60l_dap,mi-24,ka52}`) | Third-party; see below |
| `combinedassault_packs/combinedassault/.../{models,textures}/ground/humvee`, humvee slot icon | EMB4 (McHeliCE addon `tanks/humvee_mk19`) | Third-party; see below |
| `combinedassault_packs/combinedassault/.../{models,textures}/ground/bob_semple`, `models/effect/bob_semple_track_link.glb`, its slot icon | TODO: author / terms unrecorded (`~/models/warty/bob_semple_finalized.blend`), staged by `~/models/warty/bob_semple/ca_stage.py` | TODO: terms unrecorded |
| `combinedassault_packs/combinedassault/.../{models,textures}/weapon/mk19` | "MK19 (Low-Poly)" (`mk19-low-poly.zip`, MK19.blend 2018), staged by `tools/internal/stage_mk19.py` | TODO: author / terms unrecorded |
| `combinedassault_packs/combinedassault/.../{models,textures}/aircraft/ch47`, its slot icon | CH-47F, original geometry and paint made in Blender by `tools/internal/model_ch47.py`, `tools/internal/ch47_paint.py`; replaces the EMB4 model | TODO: author / terms unrecorded |
| `combinedassault_packs/combinedassault/.../{models,textures}/ground/m142`, its slot icon | M142 HIMARS, original geometry and paint made in Blender by `tools/internal/model_m142.py`, `tools/internal/m142_paint.py`; replaces MrNorwood's model | TODO: author / terms unrecorded |
| `combinedassault_packs/combinedassault/.../{models,textures}/weapon/tow` | BGM-71 TOW launcher, original geometry and paint made in Blender by `tools/internal/stage_tow.py` | TODO: author / terms unrecorded |
| `combinedassault_packs/combinedassault/.../{models,textures}/weapon/m2` | GoldbergR, "M2 Browning (Low-Poly)" (sketchfab.com/3d-models/b3ccf9641d474e7fa928cce6dcfc30ae), staged by `tools/internal/stage_m2.py` | CC BY 4.0 |
| `combinedassault_packs/combinedassault/.../{models,textures}/{aircraft/w3,emplacement/oto127,emplacement/krupp_c34}`, their slot icons | EMB4 (McHeliCE jar stock `helicopters/w3`, `vehicles/{oto127mm,krupp_c_34}`; absent from MCHeli 1.0.3) | Third-party; see below |
| `combinedassault_packs/combinedassault/.../{models,textures}/emplacement/flak36`, its slot icon | EMB4 (MCHeli 1.1.4 `vehicles/flak36`) | Third-party; see below |
| `combinedassault_packs/combinedassault/.../models/effect/cargo_parachute.glb`, `.../textures/effect/cargo_parachute.png` | EMB4 (MCHeli 1.0.3 `models/parachute2.mqo`) | Third-party; see below |
| `combinedassault_packs/combinedassault/.../{models,textures}/emplacement/mk15`, its slot icon | mount geometry EMB4 (MCHeli 1.0.3 `vehicles/mk15`); gun, radome, drum, repaint, fasteners MrNorwood | geometry third-party (see below); repaint CC BY-NC 4.0 |
| `combinedassault_packs/combinedassault/assets/combinedassault/sounds/**`, `assets/combinedassault/sounds/**` | various | Presumed freeware; traced to public-domain / free sound repositories. Per-file provenance unverified |
| `assets/combinedassault/textures/{particle/**,ui/hit_*,block/*}.png`, `combinedassault_packs/combinedassault/assets/combinedassault/textures/entity/decoy_flare.png` | YWZJ-Studio upstream | Non-model upstream assets: not under upstream asset restriction (maintainer ruling 2026-10-08; restriction = models) |
| `combinedassault_packs/combinedassault/assets/combinedassault/{models,textures}/decoration/{0..9}` (models: glTF from the Bedrock originals), `textures/item/decoration_item.png` | LesRaisins-Studios | Shipped per maintainer ruling (2026-09-27); `wine_fox_doll` not |

`*_damaged.png` / `*_wrecked.png`: derived from the base texture beside them; base's author and terms.

## EMB4 assets

© EMB4. No license is granted by this project.
Redistributed per permission from former MCHeli maintainers and long-standing community practice.
Removed on request by the rights holder.
