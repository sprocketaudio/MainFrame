package net.sprocketgames.mainframe.runtime;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.sprocketgames.mainframe.client.PeripheralConfigScreen;
import net.sprocketgames.mainframe.core.PortLimits.Family;

final class NativePeripheralConfig {
    private NativePeripheralConfig(){}

    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path){
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mainframe",path));
    }

    static void receive(PeripheralConfig.View view){Client.receive(view);}

    static int resourceId(Family family,String id){
        var key=ResourceLocation.tryParse(id);
        if(key==null)return -1;
        if(family==Family.CHEMICAL)return net.sprocketgames.mainframe.MachineMeasurements.chemicalId(key);
        return family==Family.ITEM?BuiltInRegistries.ITEM.getOptional(key).map(BuiltInRegistries.ITEM::getId).orElse(-1):
                BuiltInRegistries.FLUID.getOptional(key).map(BuiltInRegistries.FLUID::getId).orElse(-1);
    }

    private static final class Client {
        static void receive(PeripheralConfig.View view){
            var client=Minecraft.getInstance();
            if(net.sprocketgames.mainframe.terminal.StationClient.receiveResourceInterface(view))return;
            if(view.open()){ var screen=new PeripheralConfigScreen(view,net.sprocketgames.mainframe.MachineMeasurements::chemicalName); if(view.remote())screen.parent(client.screen); client.setScreen(screen); }
            else if(client.screen instanceof PeripheralConfigScreen screen)screen.receive(view);
        }
    }
}
