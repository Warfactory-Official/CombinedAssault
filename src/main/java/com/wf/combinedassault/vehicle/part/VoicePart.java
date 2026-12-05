package com.wf.combinedassault.vehicle.part;

import com.wf.wflib.radio.api.RadioVoice;
import org.jetbrains.annotations.Nullable;

/** A part that makes the vehicle speak on the radio; null => silent. */
public interface VoicePart {

    @Nullable
    RadioVoice voice();
}
