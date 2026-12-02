package net.sprocketgames.basecontrol.hardware.power;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;

/** Persistent FE or water held by one physical component. External ports only accept deposits. */
public abstract class PowerNode extends BlockEntity {
    static final int DELIVERY = 64;
    protected int amount;
    protected UUID owner;
    protected boolean supported = true;
    private long deliveryTick = Long.MIN_VALUE;
    private int delivered;

    protected PowerNode(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    Part role() { return ((SupplyBlock)getBlockState().getBlock()).role; }

    public int capacity() {
        return switch (role()) {
            case POWER_CONTROLLER -> 256;
            case BACKUP_BATTERY -> 64_000;
            case WATER_COOLER -> 4_000;
            default -> 0;
        };
    }
    public int stored() { return amount; }
    public boolean canReadBackupCharge(UUID actor) { return role() == Part.BACKUP_BATTERY && permits(actor); }
    public void place(UUID placer) {
        owner=placer; amount=0; delivered=0; deliveryTick=Long.MIN_VALUE; supported=true; setChanged();
    }

    boolean live() {
        return supported && !isRemoved() && level instanceof ServerLevel world && world.getServer().isSameThread()
                && net.sprocketgames.basecontrol.runtime.LoadedWorld.blockEntity(world,worldPosition) == this;
    }
    boolean acceptsExternal() {
        return live() && AccessPolicy.allowed((ServerLevel)level, worldPosition, owner);
    }
    boolean permits(UUID actor) {
        return live() && AccessPolicy.teammate(owner, actor)
                && AccessPolicy.allowed((ServerLevel)level, worldPosition, actor);
    }
    int add(int request) {
        int accepted = Math.min(Math.max(request, 0), capacity() - amount);
        if (accepted > 0) { amount += accepted; setChanged(); }
        return accepted;
    }
    int drain(int request) {
        int used = Math.min(amount, Math.max(0, request));
        if (used > 0) { amount -= used; setChanged(); }
        return used;
    }
    int deliverable(long tick) {
        if (tick != deliveryTick) { deliveryTick = tick; delivered = 0; }
        return DELIVERY - delivered;
    }
    int remainingPrevious(long tick) { return deliveryTick == tick ? DELIVERY - delivered : 0; }
    void deliver(int spent) { delivered += spent; }
}
