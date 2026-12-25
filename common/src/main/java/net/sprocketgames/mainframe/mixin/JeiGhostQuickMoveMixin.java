package net.sprocketgames.mainframe.mixin;

import java.util.Optional;
import net.sprocketgames.mainframe.terminal.StationClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="mezz.jei.gui.ghost.GhostIngredientQuickMoveManager",remap=false)
abstract class JeiGhostQuickMoveMixin {
    @Inject(method="prepareQuickMove",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void mainframe$preferCheatStack(CallbackInfoReturnable<Optional<?>> callback){
        if(StationClient.preferJeiCheatStack())callback.setReturnValue(Optional.empty());
    }
}
