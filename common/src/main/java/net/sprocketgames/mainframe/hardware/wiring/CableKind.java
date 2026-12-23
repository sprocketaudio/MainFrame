package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

public enum CableKind {
    NETWORK_PATCH(CableRoutes.Domain.NETWORK, 8, .015625, "patch_lead"),
    DISPLAY_PATCH(CableRoutes.Domain.DISPLAY, 8, .015625, "display_patch_lead"),
    NETWORK(CableRoutes.Domain.NETWORK, 128, .03125, "network_cable"),
    DISPLAY(CableRoutes.Domain.DISPLAY, 128, .03125, "display_cable"),
    FIBRE(CableRoutes.Domain.NETWORK, 1024, .03125, "fibre_cable"),
    // Retain the saved ordinal and reach for installed runs. Dismantling refunds Display Cable.
    LEGACY_FIBRE_DISPLAY(CableRoutes.Domain.DISPLAY, 1024, .03125, "display_cable"),
    POWER(CableRoutes.Domain.POWER, 128, .03125, "power_cable"),
    POWER_PATCH(CableRoutes.Domain.POWER, 8, .015625, "power_patch_lead");

    final CableRoutes.Domain domain;
    final int range;
    final double radius;
    final String itemId;

    CableKind(CableRoutes.Domain domain, int range, double radius, String name) {
        this.domain = domain;
        this.range = range;
        this.radius = radius;
        this.itemId = name;
    }
    public boolean patch() { return this == NETWORK_PATCH || this == DISPLAY_PATCH || this == POWER_PATCH; }
    public boolean display() { return domain == CableRoutes.Domain.DISPLAY; }
    public int reach() { return range; }
    int itemsFor(double routedLength) { return patch()?1:Math.max(1,(int)Math.ceil(routedLength)); }
    boolean fibre() { return this == FIBRE || this == LEGACY_FIBRE_DISPLAY; }
    public static CableKind of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("mainframe")) return null;
        return switch (id.getPath()) {
            case "patch_lead" -> NETWORK_PATCH;
            case "display_patch_lead" -> DISPLAY_PATCH;
            case "network_cable" -> NETWORK;
            case "display_cable" -> DISPLAY;
            case "fibre_cable" -> FIBRE;
            case "power_cable" -> POWER;
            case "power_patch_lead" -> POWER_PATCH;
            default -> null;
        };
    }
    ItemStack item() {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(WireRegistration.id(itemId)).orElseThrow());
    }
}
