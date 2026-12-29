package com.f2p.neron.classes.netbird;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Keystore-backed storage for native worker enrollment state.
 *
 * <p>The class has no WebView-facing API. The device token can only be written
 * by a future native enrollment client and is stored encrypted at rest. A
 * setup key is retained only for a possible future overlay integration; worker
 * status results never include either secret.</p>
 */
public final class NetBirdWorkerSecrets {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "neron.netbird.worker.key.v1";
    private static final String PREFS = "neron_netbird_worker_secrets";
    private static final String SETUP_KEY = "setup_key";
    private static final String DEVICE_TOKEN = "device_token";
    private static final String MANAGEMENT_URL = "management_url";
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final int MAX_SECRET_LENGTH = 4096;

    private final SharedPreferences preferences;
    private final SecureRandom random = new SecureRandom();

    public NetBirdWorkerSecrets(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context is required");
        }
        preferences = context.getApplicationContext().getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);
    }

    /** Native-only enrollment hook; never call this with WebView input. */
    public synchronized void storeSetupKey(String setupKey) {
        store(SETUP_KEY, setupKey);
    }

    /** Native-only registration hook; never call this with WebView input. */
    public synchronized void storeDeviceToken(String deviceToken) {
        store(DEVICE_TOKEN, deviceToken);
    }

    /** Native-only enrollment hook; the URL is still never exposed to WebView. */
    public synchronized void storeManagementUrl(String managementUrl) {
        store(MANAGEMENT_URL, managementUrl);
    }

    public synchronized String readSetupKey() {
        return read(SETUP_KEY);
    }

    public synchronized String readDeviceToken() {
        return read(DEVICE_TOKEN);
    }

    public synchronized String readManagementUrl() {
        return read(MANAGEMENT_URL);
    }

    public synchronized boolean hasEnrollmentState() {
        return preferences.contains(SETUP_KEY) || preferences.contains(DEVICE_TOKEN);
    }

    /** Clears enrollment secrets when the worker is disabled/revoked. */
    public synchronized void clear() {
        preferences.edit().clear().apply();
        try {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception ignored) {
            // The encrypted values remain unreadable without the Keystore key.
        }
    }

    /** Clears only the one-use setup key after successful native enrollment. */
    public synchronized void clearSetupKey() {
        preferences.edit().remove(SETUP_KEY).apply();
    }

    private void store(String name, String value) {
        if (value == null || value.trim().isEmpty() || value.length() > MAX_SECRET_LENGTH) {
            throw new IllegalArgumentException("secret is empty or too large");
        }
        preferences.edit().putString(name, encrypt(value)).apply();
    }

    private String read(String name) {
        String encrypted = preferences.getString(name, null);
        if (encrypted == null || encrypted.isEmpty()) {
            return null;
        }
        try {
            return decrypt(encrypted);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String encrypt(String plainText) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(iv, Base64.NO_WRAP)
                    + ":" + Base64.encodeToString(ciphertext, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException("could not encrypt NetBird secret", e);
        }
    }

    private String decrypt(String encrypted) throws Exception {
        String[] parts = encrypted.split(":", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("invalid encrypted secret");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(
                GCM_TAG_BITS, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
                StandardCharsets.UTF_8);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
            keyStore.deleteEntry(KEY_ALIAS);
        }

        KeyGenerator generator = KeyGenerator.getInstance("AES", KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}
