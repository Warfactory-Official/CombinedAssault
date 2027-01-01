package com.wf.combinedassault.rocket;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import org.joml.Vector3d;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/** {@code /combinedassault rocket}: assembled spawn and flight controls. */
final class RocketCommand {

    private static final SimpleCommandExceptionType NOT_A_ROCKET = new SimpleCommandExceptionType(Component.literal("not a rocket"));

    private RocketCommand() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> get() {
        return Commands.literal("rocket")
                .then(Commands.literal("spawn").then(Commands.argument("stage", ResourceLocationArgument.id())
                        .then(Commands.argument("pos", Vec3Argument.vec3()).executes(context -> spawn(context, null))
                                .then(Commands.argument("payload", ResourceLocationArgument.id())
                                        .executes(context -> spawn(context, ResourceLocationArgument.getId(context, "payload")))))))
                .then(Commands.literal("stage").then(rocket()
                        .executes(context -> say(context, "staged", of(context).stage()))))
                .then(Commands.literal("throttle").then(rocket()
                        .then(Commands.argument("share", DoubleArgumentType.doubleArg(0, 1)).executes(context -> {
                            of(context).throttle(DoubleArgumentType.getDouble(context, "share"));
                            return say(context, "throttle", of(context).root());
                        }))))
                .then(Commands.literal("turn").then(rocket()
                        .then(Commands.argument("pitch", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("roll", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("yaw", DoubleArgumentType.doubleArg()).executes(context -> {
                                            of(context).turn(new Vector3d(Math.toRadians(DoubleArgumentType.getDouble(context, "pitch")),
                                                    Math.toRadians(DoubleArgumentType.getDouble(context, "roll")),
                                                    Math.toRadians(DoubleArgumentType.getDouble(context, "yaw"))));
                                            return say(context, "turning", of(context).root());
                                        }))))));
    }

    private static int spawn(CommandContext<CommandSourceStack> context, @Nullable ResourceLocation payload) {
        return say(context, "spawned", RocketVehicle.assemble(context.getSource().getLevel(),
                ResourceLocationArgument.getId(context, "stage"), Vec3Argument.getVec3(context, "pos"), 0, payload));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> rocket() {
        return Commands.argument("rocket", EntityArgument.entity());
    }

    private static RocketVehicle of(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (EntityArgument.getEntity(context, "rocket") instanceof RocketVehicle rocket) {
            return rocket;
        }
        throw NOT_A_ROCKET.create();
    }

    private static int say(CommandContext<CommandSourceStack> context, String what, RocketVehicle rocket) {
        context.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "%s %s: %d stages, y %.0f, %.0f m/s, tilt %.1f, %s",
                what, rocket.getUUID(), rocket.stages().size(), rocket.getY(), rocket.getDeltaMovement().length() * 20, rocket.tilt(),
                rocket.getName().getString())), true);
        return 1;
    }
}
