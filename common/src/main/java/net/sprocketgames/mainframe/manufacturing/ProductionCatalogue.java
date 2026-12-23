package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.hardware.DiscoveryRules;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.sprocketgames.mainframe.hardware.MaterialCatalogue;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue;
import net.sprocketgames.mainframe.hardware.MiningCatalogue;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-validated production recipes for optional client recipe viewers. */
public final class ProductionCatalogue {
    public record Row(String machine,String stage,String input,int inputs,String output,int outputs,
                      String reagent,int reagents,int work,String recipeId,List<FabricationRecipes.Ingredient> ingredients,
                      List<String> attachments,String yield,
                      @com.google.gson.annotations.SerializedName("min_mips") int minMips,String hint) {
        public Row(String machine,String stage,String input,int inputs,String output,int outputs,String reagent,int reagents,int work,
                   String recipeId,List<FabricationRecipes.Ingredient> ingredients,List<String> attachments,String yield,int minMips){
            this(machine,stage,input,inputs,output,outputs,reagent,reagents,work,recipeId,ingredients,attachments,yield,minMips,"");
        }
        public Row {
            if(attachments==null)attachments=List.of();
            if(yield==null)yield="";
            if(attachments.size()>4)throw new IllegalArgumentException("Too many recipe attachments");
        }
        Row(String machine,String stage,String input,int inputs,String output,int outputs,String reagent,int reagents,int work,
            String recipeId,List<FabricationRecipes.Ingredient> ingredients,List<String> attachments,String yield){
            this(machine,stage,input,inputs,output,outputs,reagent,reagents,work,recipeId,ingredients,attachments,yield,0);
        }
        Row(String machine,String stage,String input,int inputs,String output,int outputs,String reagent,int reagents,int work,
            String recipeId,List<FabricationRecipes.Ingredient> ingredients){
            this(machine,stage,input,inputs,output,outputs,reagent,reagents,work,recipeId,ingredients,List.of(),"");
        }
        Row(String machine,String stage,String input,int inputs,String output,int outputs,String reagent,int reagents,int work){
            this(machine,stage,input,inputs,output,outputs,reagent,reagents,work,"",List.of());
        }
    }
    private static List<Row> definitions;
    private static final java.util.Map<java.util.UUID,List<Row>> lastSent=new java.util.HashMap<>();

    static void forget(java.util.UUID player){lastSent.remove(player);}
    static void reset(){definitions=null;lastSent.clear();}

    static List<Row> orderRecipes(ServerLevel world,java.util.UUID viewer){
        if(definitions==null)definitions=rows(world);
        if(viewer==null)return definitions;
        var visible=lastSent.get(viewer);
        return visible==null?previews(world,viewer):visible;
    }

    static List<Row> previews(ServerLevel world,java.util.UUID viewer){
        if(definitions==null)definitions=rows(world);
        var hidden=new java.util.HashSet<String>();
        for(var material:MaterialCatalogue.routesByFamily())
            if(MaterialCatalogue.concealed(world,viewer,material.output()))hidden.add(material.output());
        var result=new ArrayList<Row>();
        for(var row:definitions){
            var rules=row.recipeId().isEmpty()?RecoveryRecipes.rules(row.machine()+"/"+row.input()):FabricationRecipes.rules(row.recipeId());
            if(rules!=null && !rules.recipe().equals("always")){
                var discovery=rules.discovery().isEmpty()?MaterialCatalogue.routeForOutput(row.input())
                        :MaterialCatalogue.materials().get(rules.discovery());
                if(discovery==null && rules.discovery().isEmpty())discovery=MaterialCatalogue.routeForOutput(row.output());
                boolean known=discovery!=null && net.sprocketgames.mainframe.hardware.MaterialResearch.unlocked(world,viewer,discovery);
                var preview=rules.preview(known);
                if(preview==DiscoveryRules.Preview.OMIT)continue;
                if(preview==DiscoveryRules.Preview.MYSTERY){
                    result.add(new Row(row.machine(),"mystery","",0,"",0,"",0,0,"?"+result.size(),List.of(),List.of(),"",0,rules.hint()));
                    continue;
                }
            }
            if(hidden.contains(row.input()) || hidden.contains(row.output()) || hidden.contains(row.reagent())
                    || row.ingredients().stream().anyMatch(i->i.items().stream().anyMatch(hidden::contains)))continue;
            result.add(row);
        }
        return List.copyOf(result);
    }

    private static final int PAGE=16;
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    private static List<Row> visible=List.of();
    private static List<Row> incoming;
    public static String multiplier(String machine,String stage){
        if(!machine.equals("induction_furnace") && !machine.equals("mineral_extractor"))return "";
        return switch(stage){
            case "standard" -> "1x";
            case "precision" -> machine.equals("induction_furnace")?"2x / 3x":"3x";
            case "assisted" -> machine.equals("induction_furnace")?"3x / 5x":"5x";
            default -> "";
        };
    }
    private static Consumer<List<Row>> listener=rows->{};
    private ProductionCatalogue() {}

    public static List<Row> visibleRows(){return visible;}

    // Reagents belong to a separate attachment, never to the machine's item faces.
    private static java.util.stream.Stream<String> filterItems(List<Row> rows,String machine,MachineEntity.Mode mode){
        boolean input=mode==MachineEntity.Mode.INPUT || mode==MachineEntity.Mode.BOTH;
        boolean output=mode==MachineEntity.Mode.OUTPUT || mode==MachineEntity.Mode.BOTH;
        return rows.stream().mapMulti((row,items)->{
            if(!row.machine().equals(machine) || row.output().isBlank())return;
            if(input){
                if(!row.input().isBlank())items.accept(row.input());
                for(var ingredient:row.ingredients())ingredient.items().forEach(items);
            }
            if(output)items.accept(row.output());
        });
    }
    public static java.util.Set<String> filterItems(String machine,String mode){
        return filterItems(visible,machine,MachineEntity.Mode.valueOf(mode)).collect(java.util.stream.Collectors.toSet());
    }
    public static java.util.Set<String> biologicalFilters(List<BiologicalCatalogue.Display> rows,String mode){
        var items=new java.util.HashSet<String>();
        for(var row:rows){
            if(!row.known())continue;
            var recipe=row.recipe();
            if((mode.equals("INPUT") || mode.equals("BOTH")) && !recipe.input().isBlank())items.add(recipe.input());
            if(mode.equals("OUTPUT") || mode.equals("BOTH"))items.add(recipe.product().item());
        }
        return items;
    }
    static boolean acceptsFilter(java.util.UUID viewer,String machine,MachineEntity.Mode mode,String item){
        return filterItems(lastSent.getOrDefault(viewer,List.of()),machine,mode).anyMatch(item::equals);
    }

    public static void listen(Consumer<List<Row>> next){
        listener=next;
        listener.accept(visible);
    }

    public static void clearClient(){
        incoming=null;
        visible=List.of();
        listener.accept(visible);
    }

    public static ItemStack stack(String id,int count){return NativeMachine.itemStack(id).copyWithCount(count);}

    public static void install(IEventBus bus){
        MaterialRouteSync.install();
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1")
                .playToClient(Page.TYPE,Page.CODEC,(packet,context)->receive(packet.first,packet.last,packet.json))
                .playToClient(MaterialRouteSync.Page.TYPE,MaterialRouteSync.Page.CODEC,(packet,context)->MaterialRouteSync.receive(packet)));
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent event)->{
            var world=event.getPlayerList().getServer().overworld();
            if(event.getPlayer()==null)MiningCatalogue.refresh(event.getPlayerList().getServer());
            if(event.getPlayer()==null)reset();
            event.getRelevantPlayers().forEach(MaterialRouteSync::resend);
        });
    }

    static void sync(net.minecraft.server.level.ServerPlayer player,ServerLevel world){
        var rows=previews(world,player.getUUID());
        if(rows.equals(lastSent.put(player.getUUID(),rows)))return;
        for(int i=0;i==0 || i<rows.size();){
            int end=Math.min(i+PAGE,rows.size());
            String json=JSON.toJson(rows.subList(i,end));
            while(json.length()>32767 && end>i+1)json=JSON.toJson(rows.subList(i,--end));
            PacketDistributor.sendToPlayer(player,new Page(i==0,end==rows.size(),json));
            if(end==0)break;
            i=end;
        }
    }

    static void receive(boolean first,boolean last,String json){
        if(first)incoming=new ArrayList<>();
        if(incoming==null)return;
        Row[] rows;
        try{rows=JSON.fromJson(json,Row[].class);}
        catch(com.google.gson.JsonParseException error){clearClient();return;}
        if(rows==null || rows.length>PAGE || incoming.size()+rows.length>8192
                || java.util.Arrays.stream(rows).anyMatch(java.util.Objects::isNull)){clearClient();return;}
        incoming.addAll(List.of(rows));
        if(last){
            visible=List.copyOf(incoming);
            incoming=null;
            listener.accept(visible);
        }
    }

    private static List<Row> rows(ServerLevel world){
        var rows=new java.util.LinkedHashSet<Row>();
        for(var recipe:FabricationRecipes.all(world).values()){
            var row=new Row(recipe.machine(),recipe.machine().equals("industrial_press")?"pressing":"fabrication","",0,
                    recipe.output(),recipe.count(),"",0,recipe.work(),recipe.id(),recipe.ingredients(),List.of(),"",recipe.minMips());
            if(JSON.toJson(row).length()<32760)rows.add(row);
            else com.mojang.logging.LogUtils.getLogger().warn("Fabrication recipe {} exceeds the viewer packet limit",recipe.id());
        }
        for(boolean extract:new boolean[]{false,true}){
            String machine=extract?"mineral_extractor":"induction_furnace";
            var index=FurnaceRecipes.at(world,extract);
            // Build the cycling previews during recipe sync, before a machine window requests them.
            for(String mode:List.of("standard","precision","assisted"))index.acceptedInputs(world,mode);
            for(var variants:index.outputs().values())for(var recipe:variants)for(var input:recipe.inputs()){
                if(input.length()>256 || recipe.output().length()>256)continue;
                var item=stack(input,1);
                if(index.match(world,recipe.output(),item)!=recipe)continue;
                if(extract){
                    var definition=recipe.extraction();
                    int baseIn=definition.base().inputs(),baseOut=definition.base().outputs();
                    add(rows,machine,"standard",input,recipe.output(),"",definition.base(),"1");
                    add(rows,machine,"precision",input,recipe.output(),"",definition.precision(),
                            yieldLabel(definition.precision(),baseIn,baseOut,3,2,"1.5"));
                    if(definition.assisted()!=null)
                        add(rows,machine,"assisted",input,recipe.output(),definition.reagent(),definition.assisted(),
                                yieldLabel(definition.assisted(),baseIn,baseOut,2,1,"2"));
                }else{
                    var ordinary=NativeMachine.result(world,recipe.recipe(),item);
                    var definition=RecoveryRecipes.metal(world,item,recipe.output());
                    if(definition!=null && definition.base()!=null)
                        add(rows,machine,"standard",input,recipe.output(),"",definition.base(),"1");
                    else if(!ordinary.isEmpty())rows.add(new Row(machine,"standard",input,1,recipe.output(),
                            ordinary.getCount(),"",0,NativeMachine.steps(recipe.recipe()),"",List.of(),List.of(),
                            definition==null?"":"1"));
                    if(definition==null)continue;
                    int baseIn=definition.base()==null?1:definition.base().inputs();
                    int baseOut=definition.base()==null?ordinary.getCount():definition.base().outputs();
                    add(rows,machine,"precision",input,recipe.output(),"",definition.precision(),
                            yieldLabel(definition.precision(),baseIn,baseOut,3,2,"1.5"));
                    add(rows,machine,"assisted",input,recipe.output(),definition.reagent(),definition.assisted(),
                            yieldLabel(definition.assisted(),baseIn,baseOut,2,1,"2"));
                }
            }
        }
        return rows.stream().limit(8192).toList();
    }


    static void add(java.util.Set<Row> rows,String machine,String stage,String input,String output,
                            String reagent,RecoveryRecipes.Batch batch,String multiplier){
        if(batch==null)return;
        boolean furnace=machine.equals("induction_furnace");
        String precision=furnace?"mainframe:thermal_regulator":"mainframe:resonance_controller";
        List<String> attachments=switch(stage){
            case "precision" -> List.of(precision);
            case "assisted" -> List.of(precision,"mainframe:reagent_injector","mainframe:attachment_connector");
            default -> List.of();
        };
        if(reagent.length()<=256)rows.add(new Row(machine,stage,input,batch.inputs(),output,batch.outputs(),
                reagent,batch.reagent(),batch.work(),"",List.of(),attachments,multiplier));
    }
    static String yieldLabel(RecoveryRecipes.Batch batch,int baseIn,int baseOut,int numerator,int denominator,String label){
        int out=batch.outputs()*baseIn,base=baseOut*batch.inputs();
        return out*denominator==base*numerator?label:base>0 && out%base==0?Integer.toString(out/base):"";
    }

    record Page(boolean first,boolean last,String json) implements CustomPacketPayload {
        static final Type<Page> TYPE=NativeMachine.productionCatalogueType();
        static final StreamCodec<RegistryFriendlyByteBuf,Page> CODEC=StreamCodec.of((buf,page)->{
            buf.writeBoolean(page.first);buf.writeBoolean(page.last);buf.writeUtf(page.json,32767);
        },buf->new Page(buf.readBoolean(),buf.readBoolean(),buf.readUtf(32767)));
        @Override public Type<Page> type(){return TYPE;}
    }
}
