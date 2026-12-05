package com.wf.combinedassault.vehicle.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public class ClientStationAction implements CustomPacketPayload {

    public static final StreamCodec<FriendlyByteBuf, ClientStationAction> STREAM_CODEC = StreamCodec.of((buf, msg) -> msg.encode(buf), ClientStationAction::decode);
    public static final CustomPacketPayload.Type<ClientStationAction> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CombinedAssault.MOD_ID, "station_action"));
    public int vehicleEntityId;
    public int partUnitIndex;
    public boolean shoot;
    public int weaponIndex;
    public List<AimContext> aimContexts = new ArrayList<>();
    public float xAimRot;
    public float yAimRot;

    public ClientStationAction() {}

    public static ClientStationAction decode(FriendlyByteBuf buf) {
        ClientStationAction control = new ClientStationAction();
        control.vehicleEntityId = buf.readInt();
        control.partUnitIndex = buf.readInt();
        control.shoot = buf.readBoolean();
        if (control.shoot) {
            int ammoCount = buf.readInt();
            for (int index = 0; index < ammoCount; index += 1) {
                AimContext aimContext = new AimContext();
                aimContext.from = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                aimContext.direction = new Vec2(buf.readFloat(), buf.readFloat());
                aimContext.position = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                control.aimContexts.add(aimContext);
            }
            control.weaponIndex = buf.readInt();
        } else {
            control.xAimRot = buf.readFloat();
            control.yAimRot = buf.readFloat();
        }
        return control;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(vehicleEntityId);
        buf.writeInt(partUnitIndex);
        buf.writeBoolean(shoot);
        if (shoot) {
            int ammoCount = aimContexts.size();
            buf.writeInt(ammoCount);
            for (int index = 0; index < ammoCount; index += 1) {
                AimContext aimContext = aimContexts.get(index);
                buf.writeFloat((float) aimContext.from.x);
                buf.writeFloat((float) aimContext.from.y);
                buf.writeFloat((float) aimContext.from.z);
                buf.writeFloat(aimContext.direction.x);
                buf.writeFloat(aimContext.direction.y);
                buf.writeFloat((float) aimContext.position.x);
                buf.writeFloat((float) aimContext.position.y);
                buf.writeFloat((float) aimContext.position.z);
            }
            buf.writeInt(weaponIndex);
        } else {
            buf.writeFloat(xAimRot);
            buf.writeFloat(yAimRot);
        }
    }

    public static void handle(ClientStationAction message, IPayloadContext ctx) {
        Player player = ctx.player();
        Level level = player.level();
        Entity entity = level.getEntity(message.vehicleEntityId);
        if (!(entity instanceof AbstractVehicle vehicle) || !vehicle.aboard(player) || message.partUnitIndex < 0) {
            return;
        }
        if (message.partUnitIndex < vehicle.getPartUnits().size() && (message.shoot
                ? validShot(vehicle, (ServerPlayer) player, message) : Float.isFinite(message.xAimRot + message.yAimRot))) {
            vehicle.getPartUnits().get(message.partUnitIndex).onClientMessageReceived(message, player);
        }
    }

    private static boolean validShot(AbstractVehicle vehicle, ServerPlayer player, ClientStationAction message) {
        if (message.aimContexts.isEmpty() || !(vehicle.getPartUnits().get(message.partUnitIndex) instanceof WeaponUnit unit)
                || message.weaponIndex < 0 || message.weaponIndex >= unit.indexedWeapons.size()
                || message.aimContexts.size() > unit.indexedWeapons.get(message.weaponIndex).getWeaponUnit().getBolts().size()) {
            return false;
        }
        for (AimContext aim : message.aimContexts) {
            if (!Float.isFinite(aim.direction.x + aim.direction.y)
                    || !Double.isFinite(aim.position.x + aim.position.y + aim.position.z) || !vehicle.nearHull(player, aim.from)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

}
