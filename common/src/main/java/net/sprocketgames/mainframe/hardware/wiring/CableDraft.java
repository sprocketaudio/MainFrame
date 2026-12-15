package net.sprocketgames.mainframe.hardware.wiring;

import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.terminal.StationPlatform;

/** The server owns approved sections. The stack carries a copy for client prediction. */
record CableDraft(UUID token, String dimension, CableKind kind, WireMap.Port start, int anchor,
                  List<CableGeometry.Pin> pins) {
    static final int MAX_PINS=128;
    private static final String KEY="cable_draft";
    private static final Map<UUID,CableDraft> sessions=new HashMap<>();
    private static String lastText="";
    private static CableDraft lastRead;

    static InteractionHand hand(Player p){
        for(var hand:InteractionHand.values()){
            var stack=p.getItemInHand(hand);
            if(CableKind.of(stack)==null || !stack.has(DataComponents.CUSTOM_DATA))continue;
            if(p instanceof net.minecraft.server.level.ServerPlayer){
                if(active(p,stack)!=null)return hand;
                cleanMarker(stack);
            }else if(read(stack,p.level())!=null)return hand;
        }
        for(var hand:InteractionHand.values())if(CableKind.of(p.getItemInHand(hand))!=null)return hand;
        return null;
    }
    static CableDraft active(Player p,ItemStack stack){
        var expected=sessions.get(p.getUUID());
        return expected!=null && expected.kind==CableKind.of(stack) && expected.dimension.equals(StationPlatform.clientDimension(p.level()))
                && expected.token.toString().equals(StationPlatform.text(stack,KEY+"_id")) ? expected:null;
    }
    static CableDraft read(ItemStack stack,Level world){
        String value=StationPlatform.text(stack,KEY);
        if(value.isEmpty() || value.length()>400000)return null;
        synchronized(CableDraft.class){
            if(!value.equals(lastText)){
                lastText=value;lastRead=null;
                try(var in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(value)))){
                    var token=new UUID(in.readLong(),in.readLong());String dim=in.readUTF();
                    var kind=CableKind.values()[in.readUnsignedByte()];var port=WireMap.port(in);int anchor=in.readInt();
                    int n=in.readUnsignedByte();if(n>MAX_PINS)return null;
                    var pins=new ArrayList<CableGeometry.Pin>();int total=0;
                    for(int i=0;i<n;i++){
                        var pos=readPoint(in);int packed=in.readUnsignedByte();if(packed/8>=ClipGrid.FIRST+ClipGrid.SITES || packed%8>=6)return null;
                        var face=Direction.values()[packed%8];int count=in.readUnsignedShort();
                        if((total+=count)>CableGeometry.MAX_POINTS)return null;
                        var leg=new ArrayList<Vec3>();for(int j=0;j<count;j++)leg.add(readPoint(in));
                        pins.add(new CableGeometry.Pin(pos,face,leg,packed/8));
                    }
                    lastRead=new CableDraft(token,dim,kind,port,anchor,List.copyOf(pins));
                }catch(IOException|IllegalArgumentException|IndexOutOfBoundsException ignored){return null;}
            }
            return lastRead!=null && lastRead.kind==CableKind.of(stack) && lastRead.dimension.equals(StationPlatform.clientDimension(world))?lastRead:null;
        }
    }
    static Vec3 readPoint(DataInput in)throws IOException{
        var v=new Vec3(in.readDouble(),in.readDouble(),in.readDouble());
        if(!Double.isFinite(v.x)||!Double.isFinite(v.y)||!Double.isFinite(v.z)
                ||Math.abs(v.x)>30000032||Math.abs(v.z)>30000032||Math.abs(v.y)>2048)throw new IOException("Invalid cable point");
        return v;
    }
    static void writePoint(DataOutput out,Vec3 v)throws IOException{out.writeDouble(v.x);out.writeDouble(v.y);out.writeDouble(v.z);}
    void sync(Player p,ItemStack stack){
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)){
                out.writeLong(token.getMostSignificantBits());out.writeLong(token.getLeastSignificantBits());out.writeUTF(dimension);
                out.writeByte(kind.ordinal());WireMap.port(out,start);out.writeInt(anchor);out.writeByte(pins.size());
                for(var pin:pins){
                    writePoint(out,pin.position());out.writeByte(pin.face().ordinal()+8*pin.guide());out.writeShort(pin.approach().size());
                    for(var v:pin.approach())writePoint(out,v);
                }
            }
            String encoded=Base64.getEncoder().encodeToString(bytes.toByteArray());
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{tag.putString(KEY,encoded);tag.putString(KEY+"_id",token.toString());tag.remove("patch_start");});
            sessions.put(p.getUUID(),this);
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    static void clear(Player p,ItemStack stack){
        if(active(p,stack)!=null){
            sessions.remove(p.getUUID());
            CableTerrain.forget(p.level(),p.getUUID());
        }
        cleanMarker(stack);
    }
    private static void cleanMarker(ItemStack stack){
        if(CableKind.of(stack)==null || !stack.has(DataComponents.CUSTOM_DATA)
                || StationPlatform.text(stack,KEY+"_id").isEmpty() && StationPlatform.text(stack,KEY).isEmpty())return;
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{tag.remove(KEY);tag.remove(KEY+"_id");tag.remove("patch_start");});
        if(stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).isEmpty())stack.remove(DataComponents.CUSTOM_DATA);
    }
    static void forget(Player player){
        sessions.remove(player.getUUID());
        var inventory=player.getInventory();
        for(int i=0;i<inventory.getContainerSize();i++)cleanMarker(inventory.getItem(i));
        cleanMarker(player.getOffhandItem());
        cleanMarker(player.containerMenu.getCarried());
    }
}
