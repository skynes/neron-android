package com.f2p.neron;

import com.f2p.neron.classes.capabilities.ApprovalStore;

import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static com.f2p.neron.classes.capabilities.PolicyEngine.*;
import static org.junit.Assert.*;

public final class PolicyEngineTest {
    private long now;
    private final Scope scope = new Scope(10123, 0, UUID.randomUUID());
    private final UUID task = UUID.randomUUID(), call = UUID.randomUUID();
    private final ApprovalStore approval = new ApprovalStore(() -> now);

    private Step torch(Source source, int number, boolean enabled) {
        return new Step(scope, source, task, number, call, Operation.TORCH, "torch.set", "enabled=" + enabled);
    }

    @Test public void changedIdentityStepOrArgumentsCannotUseAnExistingChoice() {
        Step shown = torch(Source.TEXT, 2, true);
        approval.present(List.of(shown));
        for (Scope other : List.of(new Scope(10124, 0, scope.session()), new Scope(10123, 1, scope.session()),
                new Scope(10123, 0, UUID.randomUUID()))) {
            assertFalse(approval.consume(new Step(other, shown.source(), task, 2, call,
                    shown.operation(), shown.target(), shown.arguments())));
        }
        for (Step other : List.of(torch(Source.VOICE, 2, true), torch(Source.TEXT, 1, true),
                torch(Source.TEXT, 2, false),
                new Step(scope, shown.source(), UUID.randomUUID(), 2, call, shown.operation(), shown.target(), shown.arguments()),
                new Step(scope, shown.source(), task, 2, UUID.randomUUID(), shown.operation(), shown.target(), shown.arguments()),
                new Step(scope, shown.source(), task, 2, call, Operation.OPEN_LINK, shown.target(), shown.arguments()),
                new Step(scope, shown.source(), task, 2, call, shown.operation(), "other", shown.arguments()))) {
            assertFalse(approval.consume(other));
        }
        assertTrue(approval.consume(torch(Source.TEXT, 2, true)));
        assertFalse(approval.consume(shown));
    }

    @Test public void onlyOneChoiceAndNoExpiredOrRevokedConsent() {
        Step on = torch(Source.VOICE, 1, true);
        Step off = torch(Source.VOICE, 1, false);
        approval.present(List.of(on, off));
        now += 29_999;
        assertTrue(approval.consume(off));
        assertFalse(approval.consume(on));
        approval.present(List.of(on));
        now += 30_000;
        assertFalse(approval.consume(on));
        approval.present(List.of(on));
        approval.revoke();
        assertFalse(approval.consume(on));
        assertFalse(new ApprovalStore(() -> now).consume(on));
    }

    @Test public void serverConsentIsForOneBatteryReportToOneBinding() {
        UUID binding = UUID.randomUUID();
        Step report = batteryShare(scope, task, binding, call);
        assertEquals(Decision.CONFIRM, decide(report));
        approval.present(List.of(report));
        assertFalse(approval.consume(batteryShare(scope, task, UUID.randomUUID(), call)));
        assertFalse(approval.consume(batteryShare(scope, UUID.randomUUID(), binding, call)));
        assertFalse(approval.consume(batteryShare(scope, task, binding, UUID.randomUUID())));
        assertTrue(approval.consume(report));
        assertFalse(approval.consume(report));
        for (Source source : Source.values()) {
            if (source == Source.SERVER) continue;
            assertEquals(Decision.DENY, decide(new Step(scope, source, task, 1, call,
                    report.operation(), report.target(), report.arguments())));
        }
        assertEquals(Decision.DENY, decide(new Step(scope, Source.SERVER, task, 1, call,
                report.operation(), report.target(), "levelPercent,charging,temperature")));
        assertEquals(Decision.DENY, decide(new Step(scope, Source.SERVER, task, 1, call,
                report.operation(), "example.org/" + binding, report.arguments())));
    }

    @Test public void authorityComesFromTheNativeSourceAndOnlyForTheAllowedStep() {
        assertEquals(Decision.ALLOW, decide(torch(Source.BUTTON, 1, true)));
        assertEquals(Decision.CONFIRM, decide(torch(Source.BUTTON, 2, true)));
        assertEquals(Decision.CONFIRM, decide(torch(Source.TEXT, 1, true)));
        assertEquals(Decision.CONFIRM, decide(torch(Source.TRUSTED_WEB, 1, true)));
        assertEquals(Decision.DENY, decide(torch(Source.TRUSTED_WEB, 1, false)));
        assertEquals(Decision.DENY, decide(torch(Source.TRUSTED_WEB, 2, true)));
        assertEquals(Decision.DENY, decide(torch(Source.SERVER, 1, true)));
        assertThrows(IllegalArgumentException.class, () -> approval.present(List.of(torch(Source.SERVER, 1, true))));
        assertThrows(IllegalArgumentException.class, () -> approval.present(
                List.of(torch(Source.TEXT, 1, true), torch(Source.VOICE, 1, false))));
        assertFalse(approval.pending());
    }
}
