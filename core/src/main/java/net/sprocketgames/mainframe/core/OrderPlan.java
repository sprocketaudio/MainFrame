package net.sprocketgames.mainframe.core;

import java.util.*;

/** A bounded bill of materials. Each node represents all batches of one product. */
public final class OrderPlan {
    public record Input(String item, int count, List<String> choices, boolean reagent) {}
    public record Route(String id, String machine, int yield, List<Input> inputs) {}
    public interface Factory {
        Route select(String item);
    }
    public static final class Step {
        public final String item;
        public final Route route;
        public int requested, total;
        public final Set<String> dependencies = new LinkedHashSet<>();
        private Step(String item, Route route) {
            this.item = item;
            this.route = route;
        }
    }
    private final Map<String, Step> steps = new LinkedHashMap<>();
    private final Factory factory;
    private int visits;

    public static List<Step> plan(String product, int quantity, Factory factory) {
        if (quantity < 1) throw new IllegalArgumentException();
        OrderPlan plan = new OrderPlan(factory);
        plan.require(null, product, quantity, 0);
        List<Step> result = new ArrayList<>();
        plan.steps.values().forEach(step -> plan.append(result, step));
        return result;
    }

    private OrderPlan(Factory factory) {
        this.factory = factory;
    }

    private void append(List<Step> result, Step step) {
        if (result.contains(step)) return;
        for (String item : step.dependencies) append(result, steps.get(item));
        result.add(step);
    }

    private boolean reaches(Step step, Step target, Set<Step> seen) {
        if (step == target) return true;
        if (!seen.add(step)) return false;
        for (String id : step.dependencies)
            if (reaches(steps.get(id), target, seen)) return true;
        return false;
    }

    private void require(Step consumer, String item, int quantity, int depth) {
        if (++visits > 4096 || depth > 48) throw new ArithmeticException("Order graph too large");
        Step step = steps.get(item);
        if (step == null) {
            Route route = factory.select(item);
            if (route == null) return;
            if (steps.size() >= 128) throw new ArithmeticException("Order graph too large");
            step = new Step(item, route);
            steps.put(item, step);
        }
        if (consumer != null) {
            // A reversible conversion ends at a physical ingredient.
            if (reaches(step, consumer, new HashSet<>())) return;
            consumer.dependencies.add(item);
        }
        int previous = step.total;
        step.requested = Math.addExact(step.requested, quantity);
        step.total = Math.toIntExact(ProductionWork.batchTarget(step.requested, step.route.yield()));
        int batches = (step.total - previous) / step.route.yield();
        if (batches == 0) return;
        for (Input input : step.route.inputs()) {
            // A shared component can grow over several branches. Its full outstanding demand must also fit.
            Math.multiplyExact(input.count(), step.total / step.route.yield());
            int wanted = Math.multiplyExact(input.count(), batches);
            require(step, input.item(), wanted, depth + 1);
        }
    }
}
