package net.sprocketgames.basecontrol.terminal;

import net.sprocketgames.basecontrol.core.StarterRule.Input;

/** Exact directory filter carried separately from the player's free-text query. */
record DeviceCapability(Input input, String action) {
    static final DeviceCapability ALL=new DeviceCapability(null,"");
    static DeviceCapability decode(byte[] bytes){
        if(bytes.length==0)return ALL;
        int code=bytes[0];
        if(code==-1)return new DeviceCapability(null,"redstone");
        if(code==-2)return new DeviceCapability(null,"gate");
        return code>=0 && code<Input.values().length?new DeviceCapability(Input.values()[code],""):ALL;
    }
    byte[] encode(){
        if(input!=null)return new byte[]{(byte)input.ordinal()};
        return action.isEmpty()?new byte[0]:new byte[]{(byte)(action.equals("redstone")?-1:-2)};
    }
    boolean matches(StationView.Device device){
        if(equals(ALL))return true;
        if(!device.connected())return false;
        if(input!=null)return device.role().equals("sensor") && device.inputs().contains(input);
        return device.role().equals("actuator") && (action.equals("gate")?device.profileSupport()>0:!device.hasPort());
    }
}
