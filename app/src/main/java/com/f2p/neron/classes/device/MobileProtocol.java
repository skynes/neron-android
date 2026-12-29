package com.f2p.neron.classes.device;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.f2p.neron.classes.device.DeviceSession.*;

/** Exact, versioned mobile wire format and encrypted local session payload. */
final class MobileProtocol {
    private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final String TYPE = "device.battery";
    static final int MAX_BYTES = 64 * 1024;

    record Session(String deviceId, String bindingId, Instant expiresAt, String token, Pending pending) {
        Status status() { return new Status(deviceId, bindingId, expiresAt, pending != null); }
        Session withPending(Pending value) { return new Session(deviceId, bindingId, expiresAt, token, value); }
        @Override public String toString() { return status().toString(); }

        String encode() {
            JsonObject data = request();
            data.addProperty("deviceId", deviceId);
            data.addProperty("bindingId", bindingId);
            data.addProperty("expiresAt", expiresAt.toString());
            data.addProperty("deviceToken", token);
            if (pending != null) {
                Offer offer = pending.proposal().offer();
                JsonObject saved = pending.report();
                saved.addProperty("actionId", offer.actionId());
                saved.addProperty("requestId", pending.proposal().requestId());
                saved.addProperty("bindingId", offer.bindingId());
                saved.addProperty("expiresAt", offer.expiresAt().toString());
                data.add("pending", saved);
            }
            return data.toString();
        }
    }

    record Proposal(Offer offer, String requestId) {}

    record Pending(Proposal proposal, String attemptId, Battery battery) {
        JsonObject report() {
            JsonObject report = request();
            report.addProperty("attemptId", attemptId);
            if (battery == null) {
                report.addProperty("error", BATTERY_UNAVAILABLE);
            } else {
                JsonObject result = new JsonObject();
                result.addProperty("levelPercent", battery.levelPercent());
                result.addProperty("charging", battery.charging());
                report.add("result", result);
            }
            return report;
        }
    }

    static Session restored(String json) throws Failure {
        JsonObject data = versioned(json);
        String deviceId = string(data, "deviceId");
        String bindingId = id(data, "bindingId");
        require(deviceId.matches("android-v1:" + UUID));
        Pending pending = null;
        if (data.has("pending")) {
            JsonObject saved = object(data.get("pending"));
            require(saved.size() == 7 && number(saved, "version") == 1);
            require(bindingId.equals(string(saved, "bindingId")));
            Offer offer = new Offer(id(saved, "actionId"), bindingId, time(saved, "expiresAt"));
            Battery battery = null;
            if (saved.has("result")) {
                JsonObject result = object(saved.get("result"));
                int level = number(result, "levelPercent");
                require(result.size() == 2 && level >= 0 && level <= 100);
                battery = new Battery(level, bool(result, "charging"));
            } else {
                require(BATTERY_UNAVAILABLE.equals(string(saved, "error")));
            }
            pending = new Pending(new Proposal(offer, id(saved, "requestId")), id(saved, "attemptId"), battery);
        }
        require(data.size() == (pending == null ? 5 : 6));
        return new Session(deviceId, bindingId, time(data, "expiresAt"), token(data), pending);
    }

    static JsonObject request() {
        JsonObject request = new JsonObject();
        request.addProperty("version", 1);
        return request;
    }

    static JsonArray capabilities() {
        JsonArray array = new JsonArray();
        array.add(TYPE);
        return array;
    }

    static Session enrollment(JsonObject data, String deviceId, Session previous, boolean issued) throws Failure {
        require(data.size() == (issued ? 6 : 5) && deviceId.equals(string(data, "deviceId"))
                && capabilities().equals(data.get("capabilities")));
        String bindingId = id(data, "bindingId");
        Instant expiresAt = time(data, "expiresAt");
        String token = issued ? token(data) : previous.token();
        require(expiresAt.isAfter(Instant.now()));
        if (previous != null) {
            require(bindingId.equals(previous.bindingId()) && (!issued || !token.equals(previous.token())));
        }
        return new Session(deviceId, bindingId, expiresAt, token, previous == null ? null : previous.pending());
    }

    static void revoked(JsonObject data) throws Failure {
        require(data.size() == 2 && bool(data, "revoked"));
    }

    static List<Proposal> proposals(JsonObject data, Session current) throws Failure {
        require(data.size() == 2 && data.get("actions") instanceof JsonArray);
        JsonArray actions = data.getAsJsonArray("actions");
        require(actions.size() <= 50);
        List<Proposal> proposals = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement value : actions) {
            Proposal proposal = action(object(value), current, "approved");
            require(seen.add(proposal.offer().actionId()));
            if (proposal.offer().expiresAt().isAfter(Instant.now())) proposals.add(proposal);
        }
        return proposals;
    }

    static String claimed(JsonObject data, Session current, Proposal expected) throws Failure {
        JsonObject action = object(data.get("action"));
        require(data.size() == 2 && expected.equals(action(action, current, "running")));
        require(time(action, "resultExpiresAt").isAfter(Instant.now()));
        return id(action, "attemptId");
    }

    static void completed(JsonObject data, Session current, Pending pending) throws Failure {
        JsonObject action = object(data.get("action"));
        String status = pending.battery() == null ? "failed" : "completed";
        require(data.size() == 2 && pending.proposal().equals(action(action, current, status)));
        JsonObject sent = pending.report();
        for (String field : new String[]{"result", "error"}) {
            JsonElement expected = sent.has(field) ? sent.get(field) : JsonNull.INSTANCE;
            require(expected.equals(action.get(field)));
        }
    }

    private static Proposal action(JsonObject data, Session current, String status) throws Failure {
        require(data.size() == ("running".equals(status) ? 15 : 14)
                && number(data, "schemaVersion") == 1 && TYPE.equals(string(data, "type"))
                && status.equals(string(data, "status")) && current.deviceId().equals(string(data, "deviceId"))
                && current.bindingId().equals(id(data, "bindingId")));
        Instant expiresAt = time(data, "expiresAt");
        require(time(data, "createdAt").isBefore(expiresAt));
        if ("approved".equals(status)) {
            require(isNull(data, "startedAt") && isNull(data, "resultExpiresAt"));
        } else {
            Instant start = time(data, "startedAt");
            require(start.isBefore(expiresAt) && start.isBefore(time(data, "resultExpiresAt")));
        }
        if ("approved".equals(status) || "running".equals(status)) {
            require(isNull(data, "completedAt") && isNull(data, "error") && isNull(data, "result"));
        } else {
            time(data, "completedAt");
        }
        Offer offer = new Offer(id(data, "actionId"), current.bindingId(), expiresAt);
        return new Proposal(offer, id(data, "requestId"));
    }

    static boolean terminalActionError(String json) throws Failure {
        return switch (string(parse(json), "code")) {
            case "MOBILE_ACTION_ATTEMPT_INVALID", "MOBILE_ACTION_NOT_FOUND", "MOBILE_ACTION_STATE_INVALID" -> true;
            default -> false;
        };
    }

    static JsonObject versioned(String json) throws Failure {
        JsonObject data = parse(json);
        require(number(data, "version") == 1);
        return data;
    }

    private static JsonObject parse(String json) throws Failure {
        return parse(json, false);
    }

    static JsonObject parse(String json, boolean allowCost) throws Failure {
        require(json != null && json.length() <= MAX_BYTES);
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            JsonObject data = object(value(reader, 0, allowCost));
            require(reader.peek() == JsonToken.END_DOCUMENT);
            return data;
        } catch (IOException | RuntimeException malformed) {
            throw new Failure(INVALID_RESPONSE);
        }
    }

    // A plain Gson tree parser would silently replace duplicate fields and coerce numbers.
    private static JsonElement value(JsonReader reader, int depth, boolean allowCost) throws IOException, Failure {
        require(depth <= 6);
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject obj = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    require(!obj.has(key));
                    if (allowCost && "costUsd".equals(key) && reader.peek() == JsonToken.NUMBER) {
                        String price = reader.nextString();
                        require(price.length() <= 32);
                        obj.addProperty(key, new java.math.BigDecimal(price));
                    } else {
                        obj.add(key, value(reader, depth + 1, allowCost));
                    }
                }
                reader.endObject();
                yield obj;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(value(reader, depth + 1, allowCost));
                reader.endArray();
                yield array;
            }
            case NUMBER -> new JsonPrimitive(Integer.valueOf(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case STRING -> new JsonPrimitive(reader.nextString());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new Failure(INVALID_RESPONSE);
        };
    }

    private static JsonObject object(JsonElement value) throws Failure {
        require(value instanceof JsonObject);
        return value.getAsJsonObject();
    }

    private static String string(JsonObject data, String key) throws Failure {
        require(data.get(key) instanceof JsonPrimitive p && p.isString());
        return data.get(key).getAsString();
    }

    private static int number(JsonObject data, String key) throws Failure {
        require(data.get(key) instanceof JsonPrimitive p && p.isNumber());
        return data.get(key).getAsInt();
    }

    private static boolean bool(JsonObject data, String key) throws Failure {
        require(data.get(key) instanceof JsonPrimitive p && p.isBoolean());
        return data.get(key).getAsBoolean();
    }

    private static boolean isNull(JsonObject data, String key) {
        return JsonNull.INSTANCE.equals(data.get(key));
    }

    private static String id(JsonObject data, String key) throws Failure {
        String value = string(data, key);
        require(value.matches(UUID));
        return value;
    }

    private static String token(JsonObject data) throws Failure {
        String value = string(data, "deviceToken");
        require(value.matches("neron-mobile-v1[.][A-Za-z0-9_-]{43}"));
        return value;
    }

    private static Instant time(JsonObject data, String key) throws Failure {
        try {
            return Instant.parse(string(data, key));
        } catch (DateTimeParseException malformed) {
            throw new Failure(INVALID_RESPONSE);
        }
    }

    private static void require(boolean ok) throws Failure {
        if (!ok) throw new Failure(INVALID_RESPONSE);
    }
}
