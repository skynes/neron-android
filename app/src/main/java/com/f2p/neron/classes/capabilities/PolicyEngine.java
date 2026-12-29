package com.f2p.neron.classes.capabilities;

import java.util.Objects;
import java.util.UUID;

/** Native callers build these values. A web message is never deserialized into a Step. */
public final class PolicyEngine {
    private PolicyEngine() {}

    public enum Source { BUTTON, TEXT, VOICE, TRUSTED_WEB, SERVER }
    public enum Operation { READ, PREVIEW, TORCH, MEDIA_KEY, OPEN_LINK, LAUNCH_APP, MOVIE_SEARCH, SET_ALARM, REMOVE_ALARM, SHARE_BATTERY }
    public enum Decision { ALLOW, CONFIRM, DENY }

    /** Local Android user, device and foreground session. No hardware identifiers are collected. */
    public record Scope(int userUid, int deviceId, UUID session) {
        public Scope { Objects.requireNonNull(session); }
    }

    public record Step(Scope scope, Source source, UUID task, int number, UUID call,
                       Operation operation, String target, String arguments) {
        public Step {
            Objects.requireNonNull(scope);
            Objects.requireNonNull(source);
            Objects.requireNonNull(task);
            Objects.requireNonNull(call);
            Objects.requireNonNull(operation);
            Objects.requireNonNull(arguments);
            if (number < 1 || target.isEmpty()) throw new IllegalArgumentException("Invalid step");
        }
    }

    /** The binding identifies one pairing, even when a phone is linked to another account later. */
    public static Step batteryShare(Scope scope, UUID action, UUID binding, UUID call) {
        return new Step(scope, Source.SERVER, action, 1, call, Operation.SHARE_BATTERY,
                "neron.one/" + binding, "levelPercent,charging");
    }

    public static Decision decide(Step step) {
        if (step.source == Source.SERVER) {
            return step.operation == Operation.SHARE_BATTERY && step.number == 1
                    && step.target.matches("neron\\.one/[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")
                    && step.arguments.equals("levelPercent,charging") ? Decision.CONFIRM : Decision.DENY;
        }
        if (step.source == Source.TRUSTED_WEB) {
            // The chat can propose exactly this operation. It cannot choose a target or arguments.
            return step.number == 1 && step.operation == Operation.TORCH
                    && step.target.equals("torch.set") && step.arguments.equals("enabled=true")
                    ? Decision.CONFIRM : Decision.DENY;
        }
        return switch (step.operation) {
            case READ, PREVIEW -> Decision.ALLOW;
            case TORCH, MEDIA_KEY -> step.source == Source.BUTTON && step.number == 1
                    ? Decision.ALLOW : Decision.CONFIRM;
            case OPEN_LINK, LAUNCH_APP, MOVIE_SEARCH, SET_ALARM, REMOVE_ALARM -> Decision.CONFIRM;
            case SHARE_BATTERY -> Decision.DENY;
        };
    }
}
