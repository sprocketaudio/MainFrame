package net.sprocketgames.mainframe.hardware;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import java.util.Optional;

final class MiningPlatform {
    static ResourceLocation id(String key){return ResourceLocation.parse(key);}
    static Optional<Item> item(String key){return BuiltInRegistries.ITEM.getOptional(id(key));}
}
