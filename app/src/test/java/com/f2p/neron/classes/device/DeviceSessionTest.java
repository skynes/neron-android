package com.f2p.neron.classes.device;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Rule;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

import static com.f2p.neron.classes.device.DeviceSession.*;
import static org.junit.Assert.*;

public class DeviceSessionTest {
    private static final String APP_VERSION = "2.15.3-dev06";
    private static final String CODE = "0123456789ABCDEFGHIJKL";
    private static final Battery READING = new Battery(73, true);
    private final MemoryStore store = new MemoryStore();
    private final Gateway server = new Gateway();
    private final DeviceSession phone = client(store, server);
    private final AtomicInteger reads = new AtomicInteger();
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static DeviceSession client(Store store, Transport gateway) {
        return new DeviceSession(APP_VERSION, store, gateway);
    }

    private Battery read() {
        reads.incrementAndGet();
        return READING;
    }

    private static void failure(String code, ThrowingRunnable operation) {
        Failure failure = assertThrows(Failure.class, operation);
        assertEquals(code, failure.code());
        assertNull(failure.getCause());
    }

    @Test public void enrollmentUsesOneCapabilityAndNoExistingCredentials() throws Exception {
        assertFalse(phone.status().linked());
        failure(UNAUTHORIZED, phone::heartbeat);
        failure(INVALID_PAIRING, () -> phone.register("not a code"));
        assertTrue(server.calls.isEmpty());
        Status status = phone.register(CODE);
        assertTrue(status.linked());
        assertEquals(server.deviceId, status.deviceId());
        assertEquals(server.bindingId, status.bindingId());
        assertFalse(status.pending());
        assertFalse(status.toString().contains(server.token));
        assertFalse(store.data.contains(CODE));
        failure(ALREADY_LINKED, () -> phone.register(CODE));
        assertEquals(status, phone.heartbeat());
        String old = server.token;
        assertEquals(status, phone.rotate());
        assertNotEquals(old, server.token);
        assertFalse(store.data.contains(old));
        assertEquals(status, client(store, server).heartbeat());
        phone.revoke();
        assertFalse(phone.status().linked());
        failure(UNAUTHORIZED, phone::offers);
        assertEquals(List.of("register", "heartbeat", "rotate", "heartbeat", "revoke"), server.calls);
    }

    @Test public void expiredAndRevokedCredentialsStopAllFurtherRequests() throws Exception {
        server.reject = 401;
        failure(INVALID_PAIRING, () -> phone.register(CODE));
        phone.register(CODE);
        server.reject = 401;
        failure(UNAUTHORIZED, phone::heartbeat);
        assertNull(store.data);
        failure(UNAUTHORIZED, phone::rotate);
        phone.register(CODE);
        JsonObject expired = json(store.data);
        expired.addProperty("expiresAt", Instant.EPOCH.toString());
        store.data = expired.toString();
        failure(UNAUTHORIZED, phone::offers);
        assertFalse(phone.status().linked());
        assertEquals(List.of("register", "register", "heartbeat", "register"), server.calls);
    }

    @Test public void malformedRegistrationAndForeignHeartbeatAreNeverInstalled() throws Exception {
        for (Consumer<JsonObject> mutation : List.<Consumer<JsonObject>>of(
                reply -> reply.addProperty("version", "1"),
                reply -> reply.addProperty("version", 2),
                reply -> reply.addProperty("bindingId", "x"),
                reply -> reply.addProperty("deviceToken", "chat-cookie"),
                reply -> reply.addProperty("deviceId", "android-v1:" + UUID.randomUUID()),
                reply -> reply.addProperty("expiresAt", Instant.EPOCH.toString()),
                reply -> reply.getAsJsonArray("capabilities").add("desktop.screenshot"))) {
            server.mutate = mutation;
            failure(INVALID_RESPONSE, () -> phone.register(CODE));
            assertNull(store.data);
        }
        phone.register(CODE);
        String saved = store.data;
        server.mutate = reply -> reply.addProperty("bindingId", UUID.randomUUID().toString());
        failure(INVALID_RESPONSE, phone::heartbeat);
        assertEquals(saved, store.data);
    }

    @Test public void strictJsonRejectsDuplicatesExtraValuesAndCoercion() {
        for (String raw : List.of("{\"version\":1,\"version\":1}", "{\"version\":1} {}",
                "{'version':1}", "{\"version\":1.0}", "{\"version\":1,\"x\":[[[[[[1]]]]]]}",
                "{\"version\":1,\"result\":{\"charging\":true,\"charging\":false}}")) {
            failure(INVALID_RESPONSE, () -> MobileProtocol.versioned(raw));
        }
    }

    @Test public void onlyTheDisplayedOfferCanBeConfirmedOnce() throws Exception {
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        Offer copy = new Offer(offer.actionId(), offer.bindingId(), offer.expiresAt());
        failure(STALE_OFFER, () -> phone.confirm(copy, this::read));
        failure(STALE_OFFER, () -> client(store, server).confirm(offer, this::read));
        assertEquals(0, reads.get());
        phone.confirm(offer, this::read);
        failure(STALE_OFFER, () -> phone.confirm(offer, this::read));
        failure(STALE_OFFER, phone::retry);
        assertEquals(1, reads.get());
        assertEquals(1, server.reports.size());
        assertEquals(json("{\"levelPercent\":73,\"charging\":true}"), json(server.reports.get(0)).get("result"));
        assertFalse(phone.status().pending());
    }

    @Test public void anotherProfileCannotReuseAnEarlierOffer() throws Exception {
        Status first = phone.register(CODE);
        Offer offer = phone.offers().get(0);
        client(store, server).revoke();
        Gateway otherAccount = new Gateway();
        DeviceSession second = client(store, otherAccount);
        Status next = second.register(CODE);
        assertNotEquals(first.deviceId(), next.deviceId());
        assertNotEquals(first.bindingId(), next.bindingId());
        failure(STALE_OFFER, () -> phone.confirm(offer, this::read));
        assertEquals(0, reads.get());
        assertEquals(List.of("register"), otherAccount.calls);
        assertEquals(next, second.heartbeat());
    }

    @Test public void invalidOffersAndClaimSubstitutionsCannotTriggerBatteryRead() throws Exception {
        phone.register(CODE);
        for (Consumer<JsonObject> mutation : List.<Consumer<JsonObject>>of(
                action -> action.addProperty("type", "desktop.screenshot"),
                action -> action.addProperty("bindingId", UUID.randomUUID().toString()),
                action -> action.addProperty("deviceId", "android-v1:" + UUID.randomUUID()),
                action -> action.addProperty("schemaVersion", 2),
                action -> action.addProperty("actionId", "../../revoke"),
                action -> action.addProperty("status", "expired"),
                action -> action.add("arguments", new JsonObject()))) {
            server.mutate = reply -> mutation.accept(reply.getAsJsonArray("actions").get(0).getAsJsonObject());
            failure(INVALID_RESPONSE, phone::offers);
            Offer offer = phone.offers().get(0);
            server.mutate = reply -> mutation.accept(reply.getAsJsonObject("action"));
            failure(INVALID_RESPONSE, () -> phone.confirm(offer, this::read));
        }
        for (String field : List.of("requestId", "actionId", "attemptId", "expiresAt")) {
            Offer offer = phone.offers().get(0);
            server.mutate = reply -> reply.getAsJsonObject("action").addProperty(field, switch (field) {
                case "attemptId" -> "foreign";
                case "expiresAt" -> Instant.now().plusSeconds(200).toString();
                default -> UUID.randomUUID().toString();
            });
            failure(INVALID_RESPONSE, () -> phone.confirm(offer, this::read));
        }
        assertEquals(0, reads.get());
        assertTrue(server.reports.isEmpty());
    }

    @Test public void backgroundingInvalidatesOffersAndSuppressesInFlightRead() throws Exception {
        phone.register(CODE);
        server.mutate = reply -> phone.cancelOffers();
        failure(STALE_OFFER, phone::offers);
        Offer old = phone.offers().get(0);
        phone.cancelOffers();
        failure(STALE_OFFER, () -> phone.confirm(old, this::read));
        Offer visible = phone.offers().get(0);
        server.mutate = reply -> phone.cancelOffers();
        failure(BATTERY_UNAVAILABLE, () -> phone.confirm(visible, this::read));
        assertEquals(0, reads.get());
        assertEquals(1, server.reports.size());
        assertEquals(BATTERY_UNAVAILABLE, json(server.reports.get(0)).get("error").getAsString());
        assertFalse(phone.status().pending());
    }

    @Test public void lostAcknowledgementSurvivesRestartAndCredentialRotation() throws Exception {
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        server.dropReportReply = true;
        failure(NETWORK, () -> phone.confirm(offer, this::read));
        DeviceSession restarted = client(store, server);
        assertTrue(restarted.status().pending());
        failure(REPORT_PENDING, restarted::offers);
        failure(REPORT_PENDING, () -> phone.confirm(offer, this::read));
        assertTrue(restarted.heartbeat().pending());
        assertTrue(restarted.rotate().pending());
        restarted.retry();
        assertFalse(phone.status().pending());
        assertEquals(1, reads.get());
        assertEquals(2, server.reports.size());
        assertEquals(server.reports.get(0), server.reports.get(1));
    }

    @Test public void readerFailureDoesNotRevealExceptionAndCanBeRetried() throws Exception {
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        server.dropReportReply = true;
        failure(NETWORK, () -> phone.confirm(offer, () -> { throw new Exception("private details"); }));
        assertFalse(store.data.contains("private details"));
        failure(BATTERY_UNAVAILABLE, client(store, server)::retry);
        assertEquals(server.reports.get(0), server.reports.get(1));
        assertFalse(phone.status().pending());
    }

    @Test public void mismatchedAcknowledgementKeepsReportUntilDefinitiveRejection() throws Exception {
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        failure(INVALID_RESPONSE, () -> phone.confirm(offer, () -> {
            server.mutate = reply -> reply.getAsJsonObject("action").getAsJsonObject("result")
                    .addProperty("levelPercent", 5);
            return read();
        }));
        assertTrue(phone.status().pending());
        server.reject = 503;
        failure(NETWORK, phone::retry);
        assertTrue(phone.status().pending());
        server.reject = 409;
        failure(STALE_OFFER, phone::retry);
        assertFalse(phone.status().pending());
        assertEquals(1, reads.get());
    }

    @Test public void offlineLogoutStillDiscardsCredentialAndPendingReport() throws Exception {
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        server.dropReportReply = true;
        failure(NETWORK, () -> phone.confirm(offer, this::read));
        server.reject = 503;
        failure(NETWORK, phone::revoke);
        assertNull(store.data);
        failure(UNAUTHORIZED, phone::retry);
        assertEquals("revoke", server.calls.get(server.calls.size() - 1));
    }

    @Test public void failedPersistenceDoesNotSendOrRepeatAnUnsavedResult() throws Exception {
        store.failWrites = true;
        failure(STORAGE, () -> phone.register(CODE));
        assertEquals(List.of("register", "revoke"), server.calls);
        store.failWrites = false;
        phone.register(CODE);
        Offer offer = phone.offers().get(0);
        store.failWrites = true;
        failure(STORAGE, () -> phone.confirm(offer, this::read));
        failure(STALE_OFFER, () -> phone.confirm(offer, this::read));
        assertEquals(1, reads.get());
        assertTrue(server.reports.isEmpty());
    }

    @Test public void realGcmFileRejectsKeyLossAndTampering() throws Exception {
        TestKeys keys = new TestKeys();
        EncryptedDeviceStore encrypted = new EncryptedDeviceStore(temporary::getRoot, keys);
        DeviceSession session = client(encrypted, server);
        session.register(CODE);
        Path file = temporary.getRoot().listFiles()[0].toPath();
        byte[] original = Files.readAllBytes(file);
        assertFalse(new String(original, StandardCharsets.ISO_8859_1).contains(server.token));
        encrypted.write(encrypted.read());
        assertFalse(Arrays.equals(original, Files.readAllBytes(file)));
        assertTrue(client(encrypted, server).status().linked());
        keys.clear();
        failure(KEY_LOST, session::heartbeat);
        assertFalse(Files.exists(file));
        assertFalse(session.status().linked());
        session.register(CODE);
        byte[] modified = Files.readAllBytes(file);
        modified[modified.length - 1] ^= 1;
        Files.write(file, modified);
        failure(KEY_LOST, session::status);
        assertNull(keys.key);
        assertFalse(Files.exists(file));
        assertEquals(List.of("register", "register"), server.calls);
    }

    private static final class TestKeys implements EncryptedDeviceStore.Keys {
        SecretKey key;
        @Override public SecretKey key(boolean create) throws Exception {
            if (key == null && create) key = KeyGenerator.getInstance("AES").generateKey();
            if (key == null) throw new GeneralSecurityException();
            return key;
        }
        @Override public void clear() { key = null; }
    }

    private static final class MemoryStore implements Store {
        String data;
        boolean failWrites;
        @Override public String read() { return data; }
        @Override public void write(String json) throws IOException {
            if (failWrites) throw new IOException();
            data = json;
        }
        @Override public void clear() { data = null; }
    }

    private static JsonObject json(String value) {
        return JsonParser.parseString(value).getAsJsonObject();
    }

    private static final class Gateway implements Transport {
        final List<String> calls = new ArrayList<>();
        final List<String> reports = new ArrayList<>();
        final String bindingId = UUID.randomUUID().toString();
        final String actionId = UUID.randomUUID().toString();
        final String attempt = UUID.randomUUID().toString();
        final String requestId = UUID.randomUUID().toString();
        final Instant now = Instant.now();
        String deviceId;
        String token;
        int reject;
        boolean dropReportReply;
        Consumer<JsonObject> mutate;

        @Override public Response post(String path, String bearer, String payload) throws IOException {
            calls.add(path);
            JsonObject body = json(payload);
            assertEquals("1", body.get("version").toString());
            JsonObject reply = json("{\"version\":1}");
            if (path.equals("register")) {
                assertNull(bearer);
                assertEquals(5, body.size());
                assertEquals(CODE, body.get("pairingCode").getAsString());
                assertEquals(APP_VERSION, body.get("appVersion").getAsString());
                assertEquals("[\"device.battery\"]", body.get("capabilities").toString());
                deviceId = body.get("deviceId").getAsString();
                assertEquals("android-v1:" + UUID.fromString(deviceId.substring(11)), deviceId);
            } else {
                assertEquals(token, bearer);
                if (!path.endsWith("/complete")) assertEquals(1, body.size());
            }
            if (reject != 0) {
                int status = reject;
                reject = 0;
                return new Response(status, "{\"code\":\"MOBILE_ACTION_STATE_INVALID\"}");
            }
            switch (path) {
                case "register", "rotate", "heartbeat" -> {
                    if (!path.equals("heartbeat")) {
                        token = "neron-mobile-v1." + UUID.randomUUID() + "1234567";
                        reply.addProperty("deviceToken", token);
                    }
                    reply.addProperty("deviceId", deviceId);
                    reply.addProperty("bindingId", bindingId);
                    reply.addProperty("expiresAt", now.plusSeconds(3600).toString());
                    reply.add("capabilities", JsonParser.parseString("[\"device.battery\"]"));
                }
                case "revoke" -> reply.addProperty("revoked", true);
                case "actions" -> {
                    JsonArray list = new JsonArray();
                    list.add(action("approved"));
                    reply.add("actions", list);
                }
                default -> {
                    if (path.equals("actions/" + actionId + "/claim")) {
                        JsonObject claimed = action("running");
                        claimed.addProperty("attemptId", attempt);
                        reply.add("action", claimed);
                    } else {
                        assertEquals("actions/" + actionId + "/complete", path);
                        assertEquals(3, body.size());
                        assertEquals(attempt, body.get("attemptId").getAsString());
                        reports.add(payload);
                        if (dropReportReply) {
                            dropReportReply = false;
                            throw new IOException("lost reply after write");
                        }
                        JsonObject done = action(body.has("result") ? "completed" : "failed");
                        done.addProperty("completedAt", now.toString());
                        done.add("result", body.get("result"));
                        done.add("error", body.get("error"));
                        reply.add("action", done);
                    }
                }
            }
            if (mutate != null) {
                mutate.accept(reply);
                mutate = null;
            }
            return new Response(200, reply.toString());
        }

        JsonObject action(String status) {
            JsonObject action = new JsonObject();
            action.addProperty("deviceId", deviceId);
            action.addProperty("bindingId", bindingId);
            action.addProperty("actionId", actionId);
            action.addProperty("requestId", requestId);
            action.addProperty("schemaVersion", 1);
            action.addProperty("type", "device.battery");
            action.addProperty("status", status);
            action.addProperty("createdAt", now.minusSeconds(1).toString());
            action.addProperty("expiresAt", now.plusSeconds(59).toString());
            action.addProperty("startedAt", status.equals("approved") ? null : now.toString());
            action.addProperty("resultExpiresAt", status.equals("approved") ? null : now.plusSeconds(60).toString());
            action.add("completedAt", JsonNull.INSTANCE);
            action.add("result", JsonNull.INSTANCE);
            action.add("error", JsonNull.INSTANCE);
            return action;
        }
    }
}
