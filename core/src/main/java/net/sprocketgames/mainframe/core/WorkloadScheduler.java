package net.sprocketgames.mainframe.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.function.LongConsumer;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/** One ledger per assembled computer. All access is on the server thread. */
public final class WorkloadScheduler {
    public enum Service { SYSTEM, AUTOMATION, POLLING, RECORDING, RECORDING_POOL, HISTORY, DELIVERY, DASHBOARD, MINING, MANUFACTURING, SIMULATION }
    public enum Wait { NONE, TURN, CPU, THERMAL, POWER, RAM, STORAGE, INPUT, DISABLED }
    public record Job(Service service, Object id) {}
    public record Usage(Job job, long cpuUnits, long workFeQuarters, int ramMb, Wait waiting, long lastWork) {}
    public record Allocation(int automationCount, int recordingCount, int memoryMb) {}
    public static final class MemoryBudget {
        private int remaining;
        private final Map<Service,Integer> allocations = new java.util.EnumMap<>(Service.class);
        public MemoryBudget(int capacityMb) { remaining = Math.max(0, capacityMb); }
        public boolean reserve(int mb) {
            if (mb < 0) throw new IllegalArgumentException("Negative memory request");
            if (mb > remaining) return false;
            remaining -= mb;
            return true;
        }
        public boolean reserve(Service service,int mb) {
            allocations.putIfAbsent(service,0);
            if (!reserve(mb)) return false;
            allocations.merge(service,mb,Integer::sum);
            return true;
        }
        public Map<Service,Integer> allocations() { return Map.copyOf(allocations); }
        public int remaining() { return remaining; }
    }
    private static final class Account {
        long units, gpuEnergyQuarters, lastWork = -1;
        int ram, credit;
        Wait waiting = Wait.TURN;
    }
    private final Map<Job,Account> accounts = new LinkedHashMap<>(16,.75f,true);
    private static final class Task {
        final int interval;
        final LongConsumer work;
        long due = Long.MIN_VALUE;
        Task(int interval,LongConsumer work) { this.interval=interval; this.work=work; }
    }
    private final List<Task> tasks = new ArrayList<>();
    private int first;
    public void register(int interval,LongConsumer work) {
        if (interval < 1 || tasks.size() >= 16) throw new IllegalArgumentException("Invalid service schedule");
        tasks.add(new Task(interval,work));
    }
    /** Each due service gets at most one visit. Rotate the first claim on a contested budget. */
    public void visit(long now) {
        int serviced = 0, nextFirst = first;
        for (int i=0;i<tasks.size();i++) {
            int index = (first+i)%tasks.size();
            var task = tasks.get(index);
            if (now < task.due) continue;
            if (serviced++ == 0) nextFirst=(index+1)%tasks.size();
            task.due = now + task.interval;
            task.work.accept(now);
        }
        if (serviced > 1) first=nextFirst;
    }
    private Account account(Job job) {
        var account = accounts.get(job);
        if (account != null) return account;
        if (accounts.size() >= 4608) {
            var it = accounts.keySet().iterator();
            while (it.hasNext()) {
                var service = it.next().service();
                if (service != Service.AUTOMATION && service != Service.RECORDING && service != Service.RECORDING_POOL) { it.remove(); break; }
            }
        }
        account = new Account();
        accounts.put(job, account);
        return account;
    }
    public void retain(Service service, Set<?> ids) {
        accounts.keySet().removeIf(job -> job.service == service && !ids.contains(job.id));
    }
    public void reserve(Job job, int ramMb, Wait reason) {
        var a = account(job);
        a.ram = ramMb;
        if (reason != Wait.NONE) { a.credit = 0; a.waiting = reason; }
        else if (a.waiting == Wait.DISABLED || a.waiting == Wait.RAM || a.waiting == Wait.STORAGE) a.waiting = Wait.TURN;
    }
    /** Large jobs accrue bounded work across visits. A denied unit never draws power. */
    public boolean fund(Job job, int cost, long tick, IntUnaryOperator draw, Supplier<Wait> shortage) {
        var a = account(job);
        int remaining = Math.max(0, cost - a.credit);
        if (remaining > 0) {
            int paid = draw.applyAsInt(remaining);
            if (paid > 0) { a.units += paid; a.credit += paid; a.lastWork = tick; }
        }
        if (a.credit < cost) { a.waiting = shortage.get(); return false; }
        return true;
    }
    public void production(Job job,int paid,long tick,Wait reason){
        var account=account(job);
        if(paid>0){account.units+=paid;account.lastWork=tick;}
        account.waiting=reason;
    }
    public void gpuWork(Job job,int energyQuarters,long tick){
        if(energyQuarters<=0)return;
        var account=account(job);
        account.gpuEnergyQuarters+=energyQuarters;account.lastWork=tick;account.waiting=Wait.NONE;
    }
    public void forget(Job job) { accounts.remove(job); }
    public void complete(Job job) { var a = account(job); a.credit = 0; a.waiting = Wait.NONE; }
    public void waiting(Job job, Wait reason) { account(job).waiting = reason; }
    public void invalidate(Service service) {
        accounts.forEach((job,a) -> { if (job.service == service) { a.credit = 0; a.waiting = Wait.TURN; } });
    }
    public Wait waitReason(Job job) {
        var account=accounts.get(job);
        return account==null?Wait.TURN:account.waiting;
    }
    public List<Usage> usage() {
        return accounts.entrySet().stream().map(e -> {
            var a = e.getValue();
            return new Usage(e.getKey(), a.units, a.units*WorkEnergy.MODULAR_COST+a.gpuEnergyQuarters, a.ram, a.waiting, a.lastWork);
        }).toList();
    }
    public int limited(Service service) {
        int count = 0;
        for (var e : accounts.entrySet()) {
            var a = e.getValue();
            if (e.getKey().service == service &&
                    (a.waiting == Wait.TURN || a.waiting == Wait.CPU || a.waiting == Wait.THERMAL || a.waiting == Wait.POWER || a.waiting == Wait.INPUT)) count++;
        }
        return count;
    }
}
