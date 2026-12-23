package net.sprocketgames.mainframe.core;

import java.io.*;
import java.util.*;

/** Lots with the same signature identity and original size share a counter on this physical platter. */
public final class SignaturePlatter implements MaterialDataStorage {
    private static final int LEGACY_MAGIC = 0x4d465331;
    private static final int MAGIC = 0x4d465332;
    private static final int BIO_MAGIC = 0x4d464231;
    private final boolean biological;
    public SignaturePlatter(){this(false);}
    public SignaturePlatter(boolean biological){this.biological=biological;}
    public boolean biological(){return biological;}
    public static final int CAPACITY = RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB;
    private static final String FAMILY_PREFIX = "#f/";
    private final SortedMap<String,TreeMap<Integer,Integer>> lots = new TreeMap<>();
    private int used, softwareMb;
    public void reserveSoftware(int mb){
        if(mb<0 || mb>CAPACITY-used || reserved())throw new IllegalArgumentException();
        softwareMb=mb;
    }
    private Held held;
    private Output outputHold;

    public final class Output implements AutoCloseable {
        private final Held input;
        private final Signature signature;
        private final int count,size,mb;
        private Output(Held input,Signature signature,int count,int size){
            this.input=input;this.signature=signature;this.count=count;this.size=size;mb=count*size;
        }
        @Override public void close(){if(outputHold==this)outputHold=null;}
    }

    private final class Held implements Reservation {
        final String id;
        final Map<Integer,Integer> sizes;
        final int mb;

        Held(String id,Map<Integer,Integer> sizes,int mb){
            this.id=id;
            this.sizes=sizes;
            this.mb=mb;
        }

        @Override public void close(){
            if(held==this){
                if(outputHold!=null && outputHold.input==this)outputHold.close();
                held=null;
            }
        }
    }

    public int used() { return used; }
    public int free() {
        return CAPACITY-softwareMb-used-(outputHold==null?0:Math.max(0,outputHold.mb-(outputHold.input==null?0:outputHold.input.mb)));
    }
    public boolean reserved(){return held!=null || outputHold!=null;}
    public int available(Signature signature){return held==null?count(signature):0;}

    /** Reserve the whole batch at commit time. No callbacks or mount changes can
     * interleave the final deletes on the server thread. Empty means no spend. */
    public static List<SignaturePlatter> consume(List<SignaturePlatter> pool,Signature signature,int quantity){
        if(quantity<=0)return List.of();
        var inputs=new LinkedHashMap<SignaturePlatter,Reservation>();
        try{
            for(var disk:pool){
                int part=Math.min(quantity,disk.available(signature));
                if(part==0)continue;
                inputs.put(disk,disk.reserve(signature,part));
                quantity-=part;
                if(quantity==0)break;
            }
            if(quantity!=0)return List.of();
            for(var entry:inputs.entrySet())
                if(!entry.getKey().delete(entry.getValue()))throw new IllegalStateException("Invalid batch reservation");
            return List.copyOf(inputs.keySet());
        }finally{
            inputs.values().forEach(Reservation::close);
        }
    }
    public int occupied(Signature signature){
        var sizes=lots.get(key(signature));
        return sizes==null?0:sizes.entrySet().stream().mapToInt(lot->lot.getKey()*lot.getValue()).sum();
    }
    public Output reserveOutput(Reservation input,Signature signature,int count,int size){
        if(outputHold!=null || signature==null || biological && signature.kind()!=Kind.FAMILY || count<1 || size<1 || input!=null && held!=input)return null;
        Held credit=input==null?null:held;
        if((long)count*size>free()+(credit==null?0:credit.mb))return null;
        return outputHold=new Output(credit,signature,count,size);
    }
    public boolean commit(Output output,SignaturePlatter source,Reservation input){
        if(output==null || outputHold!=output || source.held==null || source.held!=input
                || (source==this?output.input!=input:output.input!=null)
                || source!=this && source.outputHold!=null && source.outputHold.input==input
                || output.mb>CAPACITY-softwareMb-used+(source==this?source.held.mb:0))return false;
        output.close();
        source.delete(input);
        put(key(output.signature),output.size,output.count);
        return true;
    }
    public int count(String item) {
        var sizes=lots.get(item);
        return sizes==null?0:sizes.values().stream().mapToInt(Integer::intValue).sum();
    }
    public Set<String> items() {
        return lots.keySet().stream().filter(key->!key.startsWith("#")).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    public boolean hasIndividualSignatures() {
        // Family keys form one contiguous range in the sorted index.
        return !lots.isEmpty() && (!lots.firstKey().startsWith(FAMILY_PREFIX) || !lots.lastKey().startsWith(FAMILY_PREFIX));
    }
    public Set<Signature> signatures() {
        return lots.keySet().stream().map(key->key.startsWith(FAMILY_PREFIX)?new Signature(Kind.FAMILY,key.substring(FAMILY_PREFIX.length()))
                :key.startsWith("#m/")?new Signature(Kind.MATERIAL,key.substring(3)):new Signature(Kind.LEGACY,key))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    private static String key(Signature signature){
        return switch(signature.kind()){
            case FAMILY -> FAMILY_PREFIX+signature.id();
            case MATERIAL -> "#m/"+signature.id();
            case LEGACY -> signature.id();
        };
    }
    @Override public int count(Signature signature){return count(key(signature));}
    public boolean add(Signature signature,int size){return addKey(key(signature),size);}
    boolean addBatch(Signature signature,int size,int count){
        if(!biological || signature.kind()!=Kind.FAMILY || reserved() || size<1 || count<1 || (long)size*count>free())return false;
        put(key(signature),size,count);
        return true;
    }
    public boolean add(String item,int size) {
        return validId(item) && addKey(item,size);
    }
    private boolean addKey(String item,int size){
        if(size<1 || size>free() || biological && !item.startsWith(FAMILY_PREFIX))return false;
        put(item,size,1);
        return true;
    }
    public boolean take(String item) {
        return validId(item) && delete(reserve(new Signature(Kind.LEGACY,item),1));
    }
    private void put(String id,int size,int count){
        lots.computeIfAbsent(id,k->new TreeMap<>()).merge(size,count,Integer::sum);
        used+=size*count;
    }
    private static boolean validId(String id){return id!=null && !id.isEmpty() && id.length()<=256 && !id.startsWith("#");}

    @Override public Reservation reserve(Signature signature,int count){
        String id=key(signature);
        if(held!=null || count<1 || count(id)<count)return null;
        var selected=new TreeMap<Integer,Integer>();
        int mb=0;
        for(var lot:lots.get(id).entrySet()){
            int quantity=Math.min(count,lot.getValue());
            selected.put(lot.getKey(),quantity);
            mb+=lot.getKey()*quantity;
            count-=quantity;
            if(count==0)break;
        }
        return held=new Held(id,selected,mb);
    }

    @Override public boolean delete(Reservation input){
        if(held==null || held!=input || outputHold!=null && outputHold.input==held)return false;
        var sizes=lots.get(held.id);
        held.sizes.forEach((size,count)->sizes.compute(size,(key,current)->current.equals(count)?null:current-count));
        if(sizes.isEmpty())lots.remove(held.id);
        used-=held.mb;
        held.close();
        return true;
    }
    @Override public boolean exchange(Reservation input,Signature output,int count,int size){
        try(var hold=reserveOutput(input,output,count,size)){return commit(hold,this,input);}
    }
    @Override public boolean move(Reservation input,MaterialDataStorage destination){
        if(held==null || held!=input || outputHold!=null && outputHold.input==held
                || !(destination instanceof SignaturePlatter disk) || disk.biological!=biological || disk==this || disk.free()<held.mb)
            return false;
        var moving=held;
        delete(input);
        moving.sizes.forEach((size,count)->disk.put(moving.id,size,count));
        return true;
    }
    public static boolean encoded(byte[] bytes) {
        if(bytes.length<4)return false;
        int version=java.nio.ByteBuffer.wrap(bytes).getInt();
        return version==MAGIC || version==LEGACY_MAGIC || version==BIO_MAGIC;
    }
    public static boolean legacyEncoding(byte[] bytes){
        return bytes.length>=4 && java.nio.ByteBuffer.wrap(bytes).getInt()==LEGACY_MAGIC;
    }
    public byte[] bytes() {
        try {
            var buffer=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(buffer)){
                out.writeInt(biological?BIO_MAGIC:MAGIC);out.writeInt(lots.size());
                for(var entry:lots.entrySet()){
                    out.writeUTF(entry.getKey());out.writeInt(entry.getValue().size());
                    for(var lot:entry.getValue().entrySet()){out.writeInt(lot.getKey());out.writeInt(lot.getValue());}
                }
            }
            return buffer.toByteArray();
        } catch(IOException e){throw new IllegalStateException(e);}
    }
    public static SignaturePlatter read(byte[] bytes) {
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            int version=in.readInt();
            var disk=new SignaturePlatter(version==BIO_MAGIC);
            if(!disk.biological && version!=MAGIC && version!=LEGACY_MAGIC)throw new IOException();
            int kinds=in.readInt();
            if(kinds<0 || kinds>CAPACITY)throw new IOException();
            for(int i=0;i<kinds;i++){
                String item=in.readUTF();
                int n=in.readInt();
                boolean typed=version!=LEGACY_MAGIC && (item.startsWith(FAMILY_PREFIX) || item.startsWith("#m/")) && validId(item.substring(3));
                if(disk.biological && !item.startsWith(FAMILY_PREFIX))throw new IOException();
                if(!(typed || validId(item)) || disk.lots.containsKey(item) || n<1 || n>CAPACITY)throw new IOException();
                var sizes=new TreeMap<Integer,Integer>();
                for(int j=0;j<n;j++){
                    int size=in.readInt(),count=in.readInt();
                    long cost=(long)size*count;
                    if(size<1 || count<1 || cost>disk.free() || sizes.put(size,count)!=null)throw new IOException();
                    disk.used+=(int)cost;
                }
                disk.lots.put(item,sizes);
            }
            if(in.available()!=0)throw new IOException();
            return disk;
        }catch(IOException bad){throw new IllegalArgumentException("Invalid signature platter",bad);}
    }
}
