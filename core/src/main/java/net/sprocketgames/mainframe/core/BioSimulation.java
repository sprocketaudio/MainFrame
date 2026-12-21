package net.sprocketgames.mainframe.core;

import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.sprocketgames.mainframe.core.MaterialDataStorage.Signature;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** One server-thread visit per chamber. The caller supplies authorised biological platters only. */
public final class BioSimulation {
    private BioSimulation() {}

    public record Family(String id, int side, int height, int ramMb, int work, int fluidMb,
                         int sizeMb, int bonusStep, int bonusCap) {
        public Family {
            if (side<1 || side>20 || height<1 || height>12 || ramMb<1 || work<1 || fluidMb<1
                    || sizeMb<1 || sizeMb>SignaturePlatter.CAPACITY || bonusStep<0 || bonusCap<0
                    || bonusCap>100 || id==null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.length()>200)
                throw new IllegalArgumentException("Invalid simulation family " + id);
        }

        public int capacity(int width,int depth,int clearHeight) {
            if (width<1 || depth<1 || clearHeight<height) return 0;
            return Math.multiplyExact(width/side,depth/side);
        }

        public int bonus(int members) {
            return (int)Math.min(bonusCap,Math.max(0L,members-1L)*bonusStep);
        }

        public Signature signature() {
            return new Signature(MaterialDataStorage.Kind.FAMILY,id);
        }
    }

    public record Product(Family family,String organism,String item,int quantity,int cost,Set<Kind> attachments) {
        public Product {
            attachments=Set.copyOf(attachments);
            if (quantity<1 || cost<1 || attachments.contains(Kind.HOST) || attachments.contains(Kind.CONNECTOR))
                throw new IllegalArgumentException("Invalid synthesis recipe " + item);
        }

        public boolean consume(List<SignaturePlatter> disks,Set<String> discoveries,Set<Kind> enabled,int room) {
            return room>=quantity && discoveries.contains(organism) && enabled.equals(attachments)
                    && disks.stream().allMatch(SignaturePlatter::biological)
                    && !SignaturePlatter.consume(disks,family.signature(),cost).isEmpty();
        }
    }

    public enum Limit { NONE, STOPPED, DISCOVERY, SPACE, STOCK, FLUID, STORAGE, RAM, CPU }
    public record Result(int active,int paid,int completed,Limit limit) {}

    public static final class Chamber {
        private final Family family;
        private int fluid;
        // Hundredths of a work unit preserve fractional research bonuses.
        private long progress;

        public Chamber(Family family,int fluid,long progress) {
            if (fluid<0 || progress<0 || progress>=100L*family.work())
                throw new IllegalArgumentException("Invalid chamber state");
            this.family=family;
            this.fluid=fluid;
            this.progress=progress;
        }

        public int fluid() { return fluid; }
        public long progress() { return progress; }

        public Result run(int capacity,int requested,int members,int target,WorkloadScheduler.MemoryBudget ram,
                          List<SignaturePlatter> disks,IntUnaryOperator draw) {
            if (requested<=0) return new Result(0,0,0,Limit.STOPPED);
            if (members<=0) return new Result(0,0,0,Limit.DISCOVERY);
            var signature=family.signature();
            long stock=0, free=0;
            for (var disk:disks) {
                if (!disk.biological()) continue;
                stock+=disk.count(signature);
                if (!disk.reserved()) free+=disk.free()/family.sizeMb();
            }
            int active=requested;
            Limit limit=Limit.NONE;
            if (capacity<active) { active=Math.max(0,capacity); limit=Limit.SPACE; }
            if (target>0 && target-stock<active) { active=(int)Math.max(0,target-stock); limit=Limit.STOCK; }
            if (fluid/family.fluidMb()<active) { active=fluid/family.fluidMb(); limit=Limit.FLUID; }
            if (free<active) { active=(int)free; limit=Limit.STORAGE; }
            if (ram.remaining()/family.ramMb()<active) { active=ram.remaining()/family.ramMb(); limit=Limit.RAM; }
            if (active==0) return new Result(0,0,0,limit);
            long cycle=100L*family.work();
            int rate=100+family.bonus(members);
            int demand=(int)Math.min(4L*active,(Math.multiplyExact((long)active,cycle)-progress+rate-1)/rate);
            int paid=draw.applyAsInt(demand);
            if (paid<0 || paid>demand) throw new IllegalStateException("Invalid CPU grant");
            if (paid==0) return new Result(0,0,0,Limit.CPU);
            ram.reserve(WorkloadScheduler.Service.SIMULATION,active*family.ramMb());
            progress+=(long)paid*rate;
            int completed=(int)Math.min(active,progress/cycle);
            int pending=completed;
            for (var disk:disks) {
                if (pending==0) break;
                if (!disk.biological() || disk.reserved()) continue;
                int count=Math.min(pending,disk.free()/family.sizeMb());
                if (count>0 && disk.addBatch(signature,family.sizeMb(),count)) pending-=count;
            }
            if (pending!=0) throw new IllegalStateException("Changed biological drive pool during CPU grant");
            fluid-=completed*family.fluidMb();
            progress-=completed*cycle;
            return new Result(active,paid,completed,paid<demand?Limit.CPU:limit);
        }
    }
}
