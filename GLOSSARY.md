# CombinedAssault

Vehicles (ground, naval, aircraft, UAV), their weapons and parts, defined by content **packs**.

## Language

**System**:
A package-root feature unit, either mandatory or switchable.
_Avoid_: module, feature

**Guarded edge**:
A reference onto a switchable **System** that stays inert while that system is off.

**Pack**:
A content bundle of vehicle, display, weapon and part definitions loaded at startup.
_Avoid_: mod, addon

**Part unit**:
The behaviour attached to one named node of a vehicle's rig.
_Avoid_: component, attachment

**Seat**:
A position a rider occupies, with its own controls and view.

**Remote role**:
How a vehicle of any class is operated from the parked body of its **Operator** over a **Datalink**, never boarded; optionally flies its own program.
_Avoid_: UAV flag, drone mode

**Operator**:
The player whose parked body stays behind while a **Remote role** vehicle is flown.

**Datalink**:
The remote connection between an operator and a UAV; losing it neutralizes the drone's controls.

**Prediction**:
Client-side driving of a vehicle ahead of the server's confirmation.

### Vehicle body

**Vehicle body**:
The collision geometry of a vehicle and the rules for moving it through the world.
_Avoid_: hitbox (that is the ballistic target, not collision)

**Sweep**:
Moving a **Vehicle body** along a displacement and finding where it stops.

**Contact**:
A place where the **Vehicle body** touched something during a **Sweep**.

**Support**:
A **Vehicle body** carrying entities or other bodies that stand on it.
