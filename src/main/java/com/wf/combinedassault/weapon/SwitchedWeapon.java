package com.wf.combinedassault.weapon;

/** Weapon that is on or off rather than loaded. */
public interface SwitchedWeapon {

    /** Client: the server's state. */
    boolean running();
}
