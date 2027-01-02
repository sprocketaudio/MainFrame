package net.sprocketgames.mainframe.terminal;

import com.mojang.serialization.Codec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.hardware.AssemblyIdentity;
import net.sprocketgames.mainframe.hardware.ComputerConfiguration;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.runtime.StarterController;

public final class ConfigurationFloppy {
    private static final String SOURCE="floppy_source", FORMAT="floppy_format";
    private static final String COMPUTER="computer", AUTOMATIONS="automations";
    private static final DeferredRegister<DataComponentType<?>> TYPES=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"mainframe");
    private static final Supplier<DataComponentType<ByteBuffer>> ARCHIVE=TYPES.register("configuration_archive",
            ()->DataComponentType.<ByteBuffer>builder().persistent(Codec.BYTE_BUFFER)
                    .networkSynchronized(ByteBufCodecs.byteArray(ComputerConfiguration.MAX_BYTES+65536)
                            .map(bytes->ByteBuffer.wrap(bytes).asReadOnlyBuffer(),ConfigurationFloppy::bytes)).build());

    private ConfigurationFloppy(){}
    static void install(IEventBus bus){TYPES.register(bus);}

    public static boolean isFloppy(ItemStack stack){return stack.is(StationPlatform.DISK.get());}
    public static ItemStack held(Player player){
        for(var hand:InteractionHand.values())if(isFloppy(player.getItemInHand(hand)))return player.getItemInHand(hand);
        return ItemStack.EMPTY;
    }
    public static boolean occupied(ItemStack stack){return isFloppy(stack) && !StationPlatform.text(stack,FORMAT).isEmpty();}
    public static boolean isBackup(ItemStack stack){return isFloppy(stack) && COMPUTER.equals(StationPlatform.text(stack,FORMAT));}
    public static String source(ItemStack stack){return StationPlatform.text(stack,SOURCE);}
    public static Component description(ItemStack stack){
        if(!occupied(stack))return Component.translatable("mainframe.floppy.empty");
        return Component.translatable(isBackup(stack)?"mainframe.floppy.computer":"mainframe.floppy.automations",source(stack));
    }
    /** Custom window packets only display the disk. Vanilla inventory sync retains the complete physical item. */
    static ItemStack preview(ItemStack stack){
        if(!isFloppy(stack))return stack;
        var copy=stack.copy();
        copy.remove(ARCHIVE.get());
        return copy;
    }
    private static byte[] bytes(ByteBuffer stored){
        var view=stored.asReadOnlyBuffer();
        byte[] result=new byte[view.remaining()];
        view.get(result);
        return result;
    }
    private static void write(ItemStack stack,String format,String source,byte[] data){
        if(!isFloppy(stack) || stack.getCount()!=1)throw new IllegalArgumentException("Expected one Configuration Floppy");
        byte[] packed;
        try(var output=new ByteArrayOutputStream()){
            try(var gzip=new GZIPOutputStream(output)){gzip.write(data);}
            packed=output.toByteArray();
        }catch(IOException invalid){throw new IllegalArgumentException("Could not write configuration",invalid);}
        stack.set(ARCHIVE.get(),ByteBuffer.wrap(packed).asReadOnlyBuffer());
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{tag.putString(FORMAT,format);tag.putString(SOURCE,source);});
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true);
    }
    private static byte[] read(ItemStack stack,String format,int limit){
        var archive=stack.get(ARCHIVE.get());
        if(!isFloppy(stack) || archive==null || !format.equals(StationPlatform.text(stack,FORMAT)))
            throw new IllegalArgumentException("Wrong floppy format");
        try(var in=new GZIPInputStream(new ByteArrayInputStream(bytes(archive)))){
            byte[] data=in.readNBytes(limit+1);
            if(data.length>limit)throw new IOException("Configuration exceeds capacity");
            return data;
        }catch(IOException invalid){throw new IllegalArgumentException("Unreadable Configuration Floppy",invalid);}
    }
    public static void save(ItemStack stack,CpuEntity cpu){
        write(stack,COMPUTER,computerName(cpu),ComputerConfiguration.capture(cpu));
    }
    public static void restore(ItemStack stack,CpuEntity cpu){
        restore(stack,cpu,cpu.ownerId());
    }
    public static void restore(ItemStack stack,CpuEntity cpu,UUID actor){
        ComputerConfiguration.restore(cpu,read(stack,COMPUTER,ComputerConfiguration.MAX_BYTES),actor);
    }
    public static String computerName(CpuEntity cpu){
        var name=cpu.programs().name(cpu.computerId());
        if(!name.isBlank())return name;
        name=cpu.programs().name(AssemblyIdentity.id(cpu,"cpu",cpu.getBlockPos()));
        return name.isBlank()?Component.translatable("itemGroup.mainframe").getString():name;
    }
    static void exportPrograms(ItemStack stack,CpuEntity cpu){
        savePrograms(stack,cpu.programs(),computerName(cpu));
    }
    private static void savePrograms(ItemStack stack,ProgramBook book,String source){
        if(occupied(stack))throw new IllegalArgumentException("Portable automations require an empty floppy");
        write(stack,AUTOMATIONS,source,book.bytes(true));
    }
    public static void saveBasic(ItemStack stack,StarterController controller){
        var rule=controller.settings;
        var nodes=List.of(new LogicProgram.Node(0,LogicProgram.Kind.SENSOR,4,8,List.of(),null,rule.input(),rule.comparison(),0,0),
                new LogicProgram.Node(1,LogicProgram.Kind.THRESHOLD,82,8,List.of(0),null,rule.input(),rule.comparison(),rule.threshold(),rule.hysteresis()),
                new LogicProgram.Node(2,LogicProgram.Kind.ACTION,160,8,List.of(1),null,rule.input(),rule.comparison(),0,0));
        String name=Component.translatable("block.mainframe.basic_computer").getString();
        var book=new ProgramBook();
        if(!book.save(new LogicProgram(UUID.randomUUID(),name,"",0,false,nodes),0))throw new IllegalArgumentException("Invalid Basic Computer rule");
        savePrograms(stack,book,name);
    }
    public static ProgramBook.EditResult importPrograms(ItemStack stack,ProgramBook book){
        return book.importResult(ProgramBook.decode(read(stack,AUTOMATIONS,ProgramBook.MAX_BYTES),true));
    }
}
