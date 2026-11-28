package de.thonktank.autosecretary.agent;

import android.content.Context;
import android.util.AtomicFile;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.io.FileOutputStream;
import org.json.JSONObject;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores only encrypted gateway credentials outside Android's backup surface. */
public final class AndroidAgentConnectionStore implements AgentConnectionStore {
    private static final String KEY_ALIAS = "autosecretary-agent-gateway";
    private static final String ENDPOINT = "endpoint";
    private final AtomicFile credentials;

    public AndroidAgentConnectionStore(Context context) {
        Context app = context.getApplicationContext();
        credentials = new AtomicFile(new File(app.getNoBackupFilesDir(), "agent-gateway-connection"));
    }

    @Override public synchronized String endpoint() {
        try { return read().getString(ENDPOINT); }
        catch (Exception unavailable) { return ""; }
    }

    private JSONObject read() throws Exception {
        return new JSONObject(new String(credentials.readFully(), StandardCharsets.UTF_8));
    }

    @Override public synchronized Connection connection() {
        try {
            JSONObject data = read();
            String endpoint = data.getString(ENDPOINT);
            byte[] packed = Base64.decode(data.getString("token"), Base64.NO_WRAP);
            if (packed.length < 13) throw new IllegalStateException("Encrypted token is invalid");
            byte[] iv = java.util.Arrays.copyOfRange(packed, 0, 12);
            byte[] encrypted = java.util.Arrays.copyOfRange(packed, 12, packed.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            cipher.updateAAD(endpoint.getBytes(StandardCharsets.UTF_8));
            String token = new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
            return new Connection(endpoint, token);
        } catch (Exception failure) {
            throw new IllegalStateException("Gateway token could not be read", failure);
        }
    }

    @Override public synchronized void save(String endpoint, String token) {
        String normalized = AgentGatewayUrl.normalize(endpoint);
        if (token == null || token.trim().length() < 16)
            throw new IllegalArgumentException("Das Zugriffstoken ist zu kurz.");
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            cipher.updateAAD(normalized.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(token.trim().getBytes(StandardCharsets.UTF_8));
            byte[] packed = new byte[cipher.getIV().length + encrypted.length];
            System.arraycopy(cipher.getIV(), 0, packed, 0, cipher.getIV().length);
            System.arraycopy(encrypted, 0, packed, cipher.getIV().length, encrypted.length);
            byte[] data = new JSONObject().put(ENDPOINT, normalized)
                    .put("token", Base64.encodeToString(packed, Base64.NO_WRAP))
                    .toString().getBytes(StandardCharsets.UTF_8);
            FileOutputStream output = credentials.startWrite();
            try {
                output.write(data);
                credentials.finishWrite(output);
            } catch (Exception failure) {
                credentials.failWrite(output);
                throw failure;
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Gateway token could not be stored", failure);
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            generator.generateKey();
        }
        return ((KeyStore.SecretKeyEntry) store.getEntry(KEY_ALIAS, null)).getSecretKey();
    }
}
