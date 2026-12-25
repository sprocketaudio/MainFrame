package net.sprocketgames.mainframe.terminal;

import java.util.List;
import java.util.UUID;

/** Bounded production pages carried in an authorised station session. */
public record ProductionView(Mining mining, PlatterPage platters, MachineDirectory machines, MachineDetail detail,
                             Choices miningChoices, Choices recipeChoices, boolean local, List<net.sprocketgames.mainframe.hardware.BioNode.View> chambers) {
    public record Target(String id, boolean enabled, int priority, long progress, long goal, int vramMb,
                         int signatureMb, long stored, double rate, String status, String card, String cardName,
                         int cap, int additionalVramMb, String name, String icon,int stockLimit) {}
    public record Platter(UUID id, String name, long pos, net.sprocketgames.mainframe.core.StorageUsage.Assignment assignment,
                          int used, int capacity) {
        public boolean mining() { return assignment == net.sprocketgames.mainframe.core.StorageUsage.Assignment.MINING; }
    }
    public record PlatterPage(List<Platter> rows,int start,int total,Platter selected,
                              net.sprocketgames.mainframe.core.StorageUsage storage,MaterialPage material) {
        public PlatterPage(List<Platter> rows,int start,int total,Platter selected,net.sprocketgames.mainframe.core.StorageUsage storage){
            this(rows,start,total,selected,storage,null);
        }
    }
    public record MaterialRow(net.sprocketgames.mainframe.core.MaterialDataStorage.Signature signature,int quantity,int used,String name,String icon){}
    public record DiskChoice(UUID id,String name){}
    public record MaterialPage(List<MaterialRow> rows,int start,int total,UUID platter,String name,List<DiskChoice> disks,
                               net.sprocketgames.mainframe.core.MaterialDataStorage.Signature requestedSelection,MaterialRow selected){}
    public enum MiningStorage {
        UNAVAILABLE, NO_DRIVE, UNASSIGNED, FULL, READY;

        public static MiningStorage state(boolean drive,boolean available,int used,int capacity,boolean targetCannotFit){
            if(!drive)return NO_DRIVE;
            if(!available)return UNAVAILABLE;
            if(capacity==0)return UNASSIGNED;
            return used>=capacity || targetCannotFit?FULL:READY;
        }
    }
    public record Mining(List<Target> jobs, int start, int total, int cards, int rated, int available, int allocated, int paid, int reserved, int vram,
                         int used, int capacity, long requiredVramMb, long additionalVramMb, int unplacedTargets, MiningStorage storage) {}
    public record Ingredient(String item,int count,int missing) {}
    public record Choice(String id,String item,String input,int count,int work,List<Ingredient> ingredients,int vram,int difficulty,int size,int availableVram,long availableSignatures) {
        public Choice(String id,String item,String input,int count,int work,List<Ingredient> ingredients,int vram,int difficulty,int size,int availableVram){this(id,item,input,count,work,ingredients,vram,difficulty,size,availableVram,-1);}

        public Choice(String id,String item,String input,int count,int work,List<Ingredient> ingredients){this(id,item,input,count,work,ingredients,0,0,0,0);}
        public Choice(String id,String item,String input){this(id,item,input,0,0,List.of(),0,0,0,0);}
    }
    public record Choices(String query,int start,int total,List<Choice> rows){
        public static final int LIMIT=64;
    }
    public record Machine(UUID id, String name, String type, long pos, String dimension, String status, String operation) {}
    public record MachineDirectory(String query,int start,int total,List<Machine> rows) {
        public static MachineDirectory page(String query,int offset,List<Machine> machines) {
            String term=query.toLowerCase(java.util.Locale.ROOT);
            var matches=machines.stream().filter(m->m.name().toLowerCase(java.util.Locale.ROOT).contains(term))
                    .sorted(java.util.Comparator.comparing(Machine::name,String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(Machine::id)).toList();
            int start=Math.min(offset,Math.max(0,matches.size()-1));
            return new MachineDirectory(query,start,matches.size(),
                    matches.subList(start,Math.min(start+Choices.LIMIT,matches.size())));
        }
    }
    public record Job(String id, String item, String input, boolean enabled, int priority, long progress, long goal,
                      int inputCount, int outputCount, long batch, long completed, String status,
                      int batchInput, int batchOutput, String reagent, int reagentCount, double rate,List<Ingredient> ingredients,
                      long signaturesAvailable,String mode,boolean pinned,boolean reuse,int lane,boolean ordered,boolean stockCredit) {}
    public record OrderItem(String item,long required) {}
    public record OrderRow(String target,String order,String output,int lane,long completed,long total,String status,List<OrderItem> needs) {}
    public record OrderQueue(boolean accepting,boolean held,int start,int total,List<OrderRow> rows) {}
    public record Face(String name, String mode, boolean accessChanged, List<String> filters) {
        public static final int MAX_FILTER_ITEMS=9;
        public boolean configured(){return accessChanged || !filters.isEmpty();}
    }
    public record SynthesisModule(String id,boolean automaticInput) {}
    public record SynthesisCard(String id,String name) {}
    public record SynthesisRow(String id,String route,boolean active,boolean locked,boolean enabled,int priority,long batch,long completed,
                               long cpu,long cpuGoal,int gpu,int gpuGoal,int familyCount,int legacyCount,boolean redeeming,double rate,String status,int chamber,boolean configured) {}
    public record Synthesis(String status,List<SynthesisModule> modules,boolean fieldPowered,List<SynthesisRow> rows,
                            List<SynthesisCard> cards,String card) {}
    public record LaneSettings(int priority,long batch,boolean locked) {
        public static final LaneSettings DEFAULT=new LaneSettings(1,0,false);
        public static final String PREFIX="#lane/";
    }
    public record MachineDetail(Machine machine, List<Job> jobs, List<Face> faces, boolean cpuLimited, int cpuPercent,
                                int effectiveCpu, boolean autoExport, String process, List<String> attachments, List<String> acceptedInputs,
                                Synthesis synthesis,boolean collectionPending,OrderQueue queue,java.util.Map<Integer,LaneSettings> pendingLanes) {}
    record Command(String section,String action,String id,String value) {}
}
