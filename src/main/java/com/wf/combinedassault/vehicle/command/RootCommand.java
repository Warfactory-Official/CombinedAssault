package com.wf.combinedassault.vehicle.command;

import com.wf.wflib.core.api.command.CommandGates;
import com.wf.wflib.core.api.command.CommandRoot;

public final class RootCommand {

    public static final CommandRoot ROOT = CommandRoot.create("combinedassault", CommandGates.OPS);

    private RootCommand() {
    }
}
