package net.sprocketgames.mainframe.hardware;

import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import java.util.Optional;

final class MiningPlatform {
    static Identifier id(String key){return Identifier.parse(key);}
    static Optional<Item> item(String key){return BuiltInRegistries.ITEM.getOptional(id(key));}
}
