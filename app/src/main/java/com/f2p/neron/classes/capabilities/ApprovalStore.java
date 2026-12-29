package com.f2p.neron.classes.capabilities;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.LongSupplier;

import static com.f2p.neron.classes.capabilities.PolicyEngine.*;

/** One visible card. All choices expire together and a tap consumes the entire card. */
public final class ApprovalStore {
    public static final long TTL_MS = 30_000;
    private final LongSupplier elapsed;
    private Set<Step> choices = Set.of();
    private long shown;

    public ApprovalStore(LongSupplier elapsed) { this.elapsed = elapsed; }

    public synchronized long present(Collection<Step> options) {
        revoke();
        Set<Step> copy = new HashSet<>(options);
        if (copy.isEmpty()) throw new IllegalArgumentException("No choices");
        Step first = copy.iterator().next();
        for (Step step : copy) {
            if (PolicyEngine.decide(step) != Decision.CONFIRM || !first.scope().equals(step.scope())
                    || first.source() != step.source() || !first.task().equals(step.task())
                    || first.number() != step.number() || !first.call().equals(step.call())) {
                throw new IllegalArgumentException("Invalid confirmation choices");
            }
        }
        choices = copy;
        shown = elapsed.getAsLong();
        return shown;
    }

    public synchronized boolean pending() { return !choices.isEmpty(); }

    public synchronized boolean expired() {
        long age = elapsed.getAsLong() - shown;
        return pending() && (age < 0 || age >= TTL_MS);
    }

    /** Also used from a database transaction racing a foreground Stop. No UI or I/O here. */
    public synchronized boolean consume(Step step) {
        if (!choices.contains(step) || expired()) return false;
        revoke();
        return true;
    }

    public synchronized void revoke() { choices = Set.of(); }
}
