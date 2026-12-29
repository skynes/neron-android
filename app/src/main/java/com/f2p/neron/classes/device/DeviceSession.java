package com.f2p.neron.classes.device;

import android.content.Context;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static com.f2p.neron.classes.device.MobileProtocol.*;

/**
 * Native Android enrollment and foreground-only battery reports. All operations except
 * cancelOffers block and belong on an IO executor. Never expose this client to JavaScript.
 */
public final class DeviceSession {
    public static final String KEY_LOST = "key_lost";
    public static final String UNAUTHORIZED = "unauthorized";
    public static final String NETWORK = "network";
    public static final String STORAGE = "storage";
    public static final String INVALID_RESPONSE = "invalid_response";
    public static final String INVALID_PAIRING = "invalid_pairing";
    public static final String STALE_OFFER = "stale_offer";
    public static final String BATTERY_UNAVAILABLE = "battery_unavailable";
    public static final String REPORT_PENDING = "report_pending";
    public static final String ALREADY_LINKED = "already_linked";

    public static final class Failure extends Exception {
        Failure(String code) { super(code); }
        public String code() { return getMessage(); }
    }

    public record Status(String deviceId, String bindingId, Instant expiresAt, boolean pending) {
        public boolean linked() { return deviceId != null; }
    }

    public record Offer(String actionId, String bindingId, Instant expiresAt) {}
    public record Battery(int levelPercent, boolean charging) {
        public Battery {
            if (levelPercent < 0 || levelPercent > 100) throw new IllegalArgumentException();
        }
    }

    @FunctionalInterface
    public interface BatteryReader {
        Battery read() throws Exception;
    }

    interface Store {
        String read() throws Exception;
        void write(String json) throws Exception;
        void clear() throws Exception;
    }

    interface Transport {
        Response post(String path, String token, String json) throws IOException;
        default void cancel() {}
    }

    record Response(int statusCode, String body) {
        @Override public String toString() { return "Response(" + statusCode + ")"; }
    }

    // A recreated Activity may overlap an earlier IO job. Always reload the one app-private
    // binding inside this lock before using its token, replacing it or sending a saved report.
    private static final Object LOCK = new Object();
    private final Store store;
    private final Transport transport;
    private final String appVersion;
    private final AtomicLong generation = new AtomicLong();
    private long displayGeneration;
    private List<Proposal> displayed = Collections.emptyList();

    public DeviceSession(Context context, String appVersion) {
        this(appVersion, new EncryptedDeviceStore(context), new DeviceHttps());
    }

    DeviceSession(String appVersion, Store store, Transport transport) {
        this.appVersion = appVersion;
        this.store = store;
        this.transport = transport;
    }

    public Status status() throws Failure {
        synchronized (LOCK) {
            Session session = load();
            return session == null ? new Status(null, null, null, false) : session.status();
        }
    }

    public Status register(String pairingCode) throws Failure {
        synchronized (LOCK) {
            if (load() != null) throw new Failure(ALREADY_LINKED);
            if (pairingCode == null || !pairingCode.matches("[A-Za-z0-9_-]{22}")) {
                throw new Failure(INVALID_PAIRING);
            }
            String deviceId = "android-v1:" + UUID.randomUUID();
            JsonObject body = request();
            body.addProperty("pairingCode", pairingCode);
            body.addProperty("deviceId", deviceId);
            body.addProperty("appVersion", appVersion);
            body.add("capabilities", capabilities());
            JsonObject reply = post("register", null, body);
            return install(enrollment(reply, deviceId, null, true));
        }
    }

    public Status heartbeat() throws Failure {
        synchronized (LOCK) {
            Session current = linked();
            JsonObject reply = post("heartbeat", current.token(), request());
            Session updated = enrollment(reply, current.deviceId(), current, false);
            if (!current.expiresAt().equals(updated.expiresAt())) save(updated);
            return updated.status();
        }
    }

    // Called only by the native OS client. The battery bearer never leaves this class.
    JsonObject exchangeAiCode(String code) throws Failure {
        synchronized (LOCK) {
            Session current = linked();
            JsonObject body = request();
            body.addProperty("code", code);
            JsonObject reply = post("ai-grants/exchange", current.token(), body);
            if (!new com.google.gson.JsonPrimitive(current.bindingId()).equals(reply.get("bindingId"))) {
                throw new Failure(INVALID_RESPONSE);
            }
            return reply;
        }
    }

    public Status rotate() throws Failure {
        synchronized (LOCK) {
            Session current = linked();
            JsonObject reply = post("rotate", current.token(), request());
            return install(enrollment(reply, current.deviceId(), current, true));
        }
    }

    /** Clear locally even when the server cannot confirm revocation. */
    public void revoke() throws Failure {
        cancelOffers();
        synchronized (LOCK) {
            Session current = load();
            if (current == null) return;
            forget();
            revoked(post("revoke", current.token(), request()));
        }
    }

    /** Invalidate even a request still in flight. Safe to call on the UI thread. */
    public void cancelOffers() {
        generation.incrementAndGet();
    }

    public List<Offer> offers() throws Failure {
        synchronized (LOCK) {
            long ticket = generation.incrementAndGet();
            Session current = ready();
            List<Proposal> proposals = proposals(post("actions", current.token(), request()), current);
            if (ticket != generation.get()) throw new Failure(STALE_OFFER);
            displayed = proposals;
            displayGeneration = ticket;
            List<Offer> offers = new ArrayList<>();
            for (Proposal proposal : proposals) offers.add(proposal.offer());
            return Collections.unmodifiableList(offers);
        }
    }

    /** Accept the exact in-memory object shown by this screen once. No persisted consent. */
    public void confirm(Offer offer, BatteryReader reader) throws Failure {
        synchronized (LOCK) {
            Session current = ready();
            Proposal selected = null;
            for (Proposal proposal : displayed) {
                if (proposal.offer() == offer) selected = proposal;
            }
            if (selected == null || !current.bindingId().equals(offer.bindingId())
                    || displayGeneration != generation.get() || !offer.expiresAt().isAfter(Instant.now())) {
                throw new Failure(STALE_OFFER);
            }
            displayed = Collections.emptyList();
            JsonObject reply = post("actions/" + offer.actionId() + "/claim", current.token(), request());
            String attemptId = claimed(reply, current, selected);
            Battery battery = null;
            if (displayGeneration == generation.get() && offer.expiresAt().isAfter(Instant.now())
                    && !Thread.currentThread().isInterrupted()) {
                try {
                    battery = reader.read();
                } catch (Exception unavailable) {
                    // Neither an exception message nor raw Android data belongs in the report.
                }
            }
            Session pending = current.withPending(new Pending(selected, attemptId, battery));
            save(pending);
            complete(pending);
        }
    }

    /** A lost reply must never cause another claim or another read. */
    public void retry() throws Failure {
        synchronized (LOCK) {
            Session current = linked();
            if (current.pending() == null) throw new Failure(STALE_OFFER);
            complete(current);
        }
    }

    private void complete(Session current) throws Failure {
        Pending pending = current.pending();
        String path = "actions/" + pending.proposal().offer().actionId() + "/complete";
        try {
            completed(post(path, current.token(), pending.report()), current, pending);
        } catch (Failure failure) {
            // Only an explicit terminal rejection makes retrying this attempt pointless.
            if (STALE_OFFER.equals(failure.code())) save(current.withPending(null));
            throw failure;
        }
        save(current.withPending(null));
        if (pending.battery() == null) throw new Failure(BATTERY_UNAVAILABLE);
    }

    private JsonObject post(String path, String token, JsonObject body) throws Failure {
        Response response;
        try {
            response = transport.post(path, token, body.toString());
        } catch (IOException | RuntimeException e) {
            throw new Failure(NETWORK);
        }
        int status = response.statusCode();
        if (status == 401) {
            if (token == null) throw new Failure(INVALID_PAIRING);
            forget();
            throw new Failure(UNAUTHORIZED);
        }
        if (status == 408 || status == 429 || status >= 500) throw new Failure(NETWORK);
        if (status >= 200 && status < 300) return versioned(response.body());
        if ((status == 404 || status == 409) && terminalActionError(response.body())) {
            throw new Failure(STALE_OFFER);
        }
        throw new Failure(INVALID_RESPONSE);
    }

    private Session ready() throws Failure {
        Session current = linked();
        if (current.pending() != null) throw new Failure(REPORT_PENDING);
        return current;
    }

    private Session linked() throws Failure {
        Session session = load();
        if (session == null) throw new Failure(UNAUTHORIZED);
        return session;
    }

    private Session load() throws Failure {
        Session current;
        try {
            String json = store.read();
            if (json == null) return null;
            current = restored(json);
        } catch (IOException e) {
            throw new Failure(STORAGE);
        } catch (Exception e) {
            forget();
            throw new Failure(KEY_LOST);
        }
        if (current.expiresAt().isAfter(Instant.now())) return current;
        forget();
        return null;
    }

    private Status install(Session issued) throws Failure {
        try {
            save(issued);
            return issued.status();
        } catch (Failure failedWrite) {
            // Registration and rotation have already issued a new credential on the server.
            try {
                post("revoke", issued.token(), request());
            } catch (Failure ignored) {
                // Best effort if connectivity was also lost.
            }
            forget();
            throw failedWrite;
        }
    }

    private void save(Session session) throws Failure {
        try {
            store.write(session.encode());
        } catch (Exception e) {
            throw new Failure(STORAGE);
        }
    }

    private void forget() throws Failure {
        cancelOffers();
        displayed = Collections.emptyList();
        try {
            store.clear();
        } catch (Exception e) {
            throw new Failure(STORAGE);
        }
    }
}
