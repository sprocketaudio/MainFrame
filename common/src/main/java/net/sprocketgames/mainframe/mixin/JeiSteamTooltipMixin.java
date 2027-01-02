package net.sprocketgames.mainframe.mixin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.sprocketgames.mainframe.hardware.power.SteamFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="mezz.jei.library.render.FluidTankRenderer", remap=false)
abstract class JeiSteamTooltipMixin {
    @Inject(method="getTooltip(Ljava/lang/Object;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;",
            at=@At("RETURN"), cancellable=true, require=0, remap=false)
    private void mainframe$steamHint(Object ingredient, Item.TooltipContext context, Player player, TooltipFlag flag,
                                     CallbackInfoReturnable<List<Component>> callback) {
        if (!(ingredient instanceof FluidStack stack) || stack.getFluid() != SteamFluid.STEAM.get()) return;
        var lines = new ArrayList<>(callback.getReturnValue());
        lines.add(Component.translatable("mainframe.jei.steam_hint").withStyle(ChatFormatting.GRAY));
        callback.setReturnValue(lines);
    }
}
