package net.sprocketgames.mainframe.hardware;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue.Display;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;

final class BioJei {
    private BioJei() {}
    static List<String> attachments(Display row){
        return net.sprocketgames.mainframe.client.AttachmentIcons.required("bio_synthesiser",
                row.recipe().product().attachments().stream().map(kind->kind.id).toList());
    }
    static MaterialJeiRows.Lookup<Display> lookup(){
        return new MaterialJeiRows.Lookup<>(()->MaterialRouteSync.view().biology(),
                (row,focus)->focus.getItemStack().filter(stack->
                        MaterialJeiRows.matches(stack,"mainframe:optical_visor")
                        || !row.recipe().input().isEmpty() && MaterialJeiRows.matches(stack,row.recipe().input())
                        || attachments(row).stream().anyMatch(id->MaterialJeiRows.matches(stack,"mainframe:"+id))).isPresent(),
                (row,focus)->focus.getItemStack().filter(stack->MaterialJeiRows.matches(stack,row.recipe().product().item())).isPresent());
    }

    static List<Component> lines(Display row){
        var recipe=row.recipe();
        var family=recipe.product().family();
        var name=Component.translatable("mainframe.family."+family.id().replace(':','.').replace('/','.'));
        var target=Component.translatable(row.target().replaceFirst("/",".").replace(':','.').replace('/','.'));
        return List.of(Component.translatable(row.known()?"mainframe.bio.scanned":"mainframe.bio.scan",target),
                Component.translatable("mainframe.bio.interior",family.side(),family.height()),
                Component.translatable("mainframe.bio.cost",recipe.product().cost(),name),
                Component.translatable("mainframe.bio.work",recipe.work()));
    }
}
