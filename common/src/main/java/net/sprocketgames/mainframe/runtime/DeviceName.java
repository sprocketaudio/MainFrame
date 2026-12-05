package net.sprocketgames.mainframe.runtime;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.ProgramBook;

/** Saved display name and the device's permanent number within its equipment type. */
public class DeviceName {
    private int number;
    private String custom="";
    private boolean customised;

    public int number(){return number;}
    public String custom(){return custom;}
    public boolean customised(){return customised;}

    public void restore(int savedNumber,String savedName,boolean savedCustomised){
        number=Math.max(0,savedNumber);
        custom=ProgramBook.validDeviceName(savedName)?savedName.strip():"";
        customised=savedCustomised || !custom.isEmpty();
    }

    public void ensureNumber(ServerLevel world,String kind,Runnable changed){
        if(number>0)return;
        number=NativeDeviceNumbers.next(world,kind);
        changed.run();
    }

    public Component displayName(Component type){
        if(!custom.isEmpty())return Component.literal(custom);
        return number>0?Component.translatable("mainframe.device.numbered",type,number):type;
    }

    public boolean rename(String label,Runnable changed){
        String value=label.strip();
        if(!ProgramBook.validDeviceName(value))return false;
        if(customised && custom.equals(value))return true;
        custom=value;
        customised=true;
        changed.run();
        return true;
    }
}
