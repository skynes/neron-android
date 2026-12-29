package com.f2p.neron.classes.device;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.function.Supplier;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One authenticated file for both the device credential and its outstanding report. */
final class EncryptedDeviceStore implements DeviceSession.Store {
    private static final String FILE = "neron-mobile-v1.bin";
    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int MAX_BYTES = 4096;

    interface Keys {
        SecretKey key(boolean create) throws Exception;
        void clear() throws Exception;
    }

    private final Supplier<File> directory;
    private final Keys keys;

    EncryptedDeviceStore(Context context) {
        this(context.getApplicationContext()::getNoBackupFilesDir, new AndroidKeys());
    }

    EncryptedDeviceStore(Supplier<File> directory, Keys keys) {
        this.directory = directory;
        this.keys = keys;
    }

    private Path file() throws IOException {
        File parent = directory.get();
        if (parent == null) throw new IOException();
        return parent.toPath().resolve(FILE);
    }

    @Override public String read() throws Exception {
        Path file = file();
        if (Files.notExists(file)) return null;
        long length = Files.size(file);
        if (length <= IV_BYTES + TAG_BITS / 8 || length > MAX_BYTES) throw new GeneralSecurityException();
        byte[] sealed = Files.readAllBytes(file);
        Cipher cipher = Cipher.getInstance(AES_GCM);
        cipher.init(Cipher.DECRYPT_MODE, keys.key(false), new GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES));
        return new String(cipher.doFinal(sealed, IV_BYTES, sealed.length - IV_BYTES), StandardCharsets.UTF_8);
    }

    @Override public void write(String json) throws Exception {
        Path file = file();
        Cipher cipher = Cipher.getInstance(AES_GCM);
        cipher.init(Cipher.ENCRYPT_MODE, keys.key(Files.notExists(file)));
        byte[] iv = cipher.getIV();
        byte[] sealed = cipher.doFinal(json.getBytes(StandardCharsets.UTF_8));
        if (iv.length != IV_BYTES || sealed.length + iv.length > MAX_BYTES) throw new IOException();
        Path next = file.resolveSibling(FILE + ".new");
        try {
            try (FileOutputStream output = new FileOutputStream(next.toFile())) {
                output.write(iv);
                output.write(sealed);
                output.getFD().sync();
            }
            Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(next);
        }
    }

    @Override public void clear() throws Exception {
        try {
            Path file = file();
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.resolveSibling(FILE + ".new"));
        } finally {
            keys.clear();
        }
    }

    private static final class AndroidKeys implements Keys {
        private static final String PROVIDER = "AndroidKeyStore";
        private static final String ALIAS = "neron.mobile.session.v1";

        private KeyStore keyStore() throws Exception {
            KeyStore store = KeyStore.getInstance(PROVIDER);
            store.load(null);
            return store;
        }

        @Override public SecretKey key(boolean create) throws Exception {
            KeyStore store = keyStore();
            if (store.getKey(ALIAS, null) instanceof SecretKey key) return key;
            // An existing ciphertext must never silently acquire an unrelated new key.
            if (!create) throw new GeneralSecurityException();
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return generator.generateKey();
        }

        @Override public void clear() throws Exception {
            KeyStore store = keyStore();
            if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
        }
    }
}
