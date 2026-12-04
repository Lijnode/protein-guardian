package com.lorrey.proteinguardian;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import androidx.room.Room;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;

final class EncryptedStore {
    private final GuardianDb db;
    private final AtomicFile draftFile;
    private final SecretKey encryption;
    private final SecretKey dateIndex;

    EncryptedStore(Context context) throws Exception {
        draftFile = new AtomicFile(new File(context.getNoBackupFilesDir(), "timer.draft"));
        db = Room.databaseBuilder(context, GuardianDb.class, "protein_guardian.db").build();
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        encryption = key(keys, "guardian.records", KeyProperties.KEY_ALGORITHM_AES,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT);
        dateIndex = key(keys, "guardian.date-index", KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
                KeyProperties.PURPOSE_SIGN);
    }

    private SecretKey key(KeyStore keys, String alias, String algorithm, int purposes)
            throws Exception {
        SecretKey existing = (SecretKey) keys.getKey(alias, null);
        if (existing != null) return existing;
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(alias, purposes);
        if (algorithm.equals(KeyProperties.KEY_ALGORITHM_AES)) {
            spec.setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE);
        } else {
            spec.setDigests(KeyProperties.DIGEST_SHA256);
        }
        KeyGenerator generator = KeyGenerator.getInstance(algorithm, "AndroidKeyStore");
        generator.init(spec.build());
        return generator.generateKey();
    }

    List<LogRecord> records() throws Exception {
        List<LogRecord> records = new ArrayList<>();
        for (GuardianDb.Entry entry : db.records().all()) {
            records.add(LogRecord.decode(decrypt(entry.payload, entry.id)));
        }
        records.sort(Comparator.comparing(LogRecord::date)
                .thenComparingLong(LogRecord::created).reversed());
        return records;
    }

    void save(LogRecord record) throws Exception {
        db.records().save(entry(record));
    }

    int importRecords(List<LogRecord> incoming) throws Exception {
        List<LogRecord> additions = WorkbookImport.additions(incoming, records());
        List<GuardianDb.Entry> entries = new ArrayList<>();
        for (LogRecord record : additions) entries.add(entry(record));
        if (!entries.isEmpty()) db.records().insertAll(entries);
        return entries.size();
    }

    private GuardianDb.Entry entry(LogRecord record) throws Exception {
        GuardianDb.Entry entry = new GuardianDb.Entry();
        entry.id = record.id();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(dateIndex);
        entry.recordDateKey = Base64.encodeToString(mac.doFinal(bytes(record.date())), Base64.NO_WRAP);
        entry.payload = encrypt(record.encode(), record.id());
        return entry;
    }

    void delete(String id) { db.records().delete(id); }

    boolean hasRecord(String id) {
        return db.records().exists(id);
    }

    SessionTimer loadTimer() throws Exception {
        SessionTimer timer = new SessionTimer();
        byte[] draft;
        try {
            draft = draftFile.readFully();
        } catch (java.io.FileNotFoundException missing) {
            if (draftFile.getBaseFile().exists()) throw missing;
            return timer;
        }
        JSONArray a = new JSONArray(decrypt(draft, "draft"));
        timer.state = SessionTimer.State.valueOf(a.getString(0));
        timer.date = a.getString(1);
        timer.id = a.getString(2);
        timer.total = a.getLong(3);
        timer.longest = a.getLong(4);
        timer.pauses = a.getInt(5);
        timer.lastSegment = a.optLong(7);
        timer.interrupted = a.getBoolean(6) || timer.state == SessionTimer.State.RUNNING;
        if (hasRecord(timer.id)) {
            saveDraft(null);
            return new SessionTimer();
        }
        if (timer.state == SessionTimer.State.RUNNING) timer.state = SessionTimer.State.PAUSED;
        if (timer.state == SessionTimer.State.REVIEW && timer.longest < SessionTimer.MIN_SEGMENT_MILLIS) {
            timer.state = SessionTimer.State.PAUSED;
        }
        return timer;
    }

    static String snapshot(SessionTimer timer, long now) {
        if (timer.state == SessionTimer.State.IDLE) return null;
        // Save elapsed time for process-death recovery without settling the running segment.
        long segment = timer.segment(now);
        return new JSONArray().put(timer.state.name()).put(timer.date).put(timer.id)
                .put(timer.total + segment).put(Math.max(timer.longest, segment))
                .put(timer.pauses).put(timer.interrupted)
                .put(timer.state == SessionTimer.State.RUNNING ? segment : timer.lastSegment).toString();
    }

    void saveDraft(String draft) throws Exception {
        if (draft == null) {
            draftFile.delete();
            if (draftFile.getBaseFile().exists()) throw new IOException("Draft deletion failed");
            return;
        }
        byte[] encrypted = encrypt(draft, "draft");
        FileOutputStream output = draftFile.startWrite();
        try {
            output.write(encrypted);
            draftFile.finishWrite(output);
        } catch (IOException failure) {
            draftFile.failWrite(output);
            throw failure;
        }
    }

    private byte[] encrypt(String value, String id) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, encryption);
        cipher.updateAAD(bytes(id));
        byte[] data = cipher.doFinal(bytes(value));
        byte[] iv = cipher.getIV();
        return ByteBuffer.allocate(iv.length + data.length).put(iv).put(data).array();
    }

    private String decrypt(byte[] value, String id) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, encryption, new GCMParameterSpec(128, value, 0, 12));
        cipher.updateAAD(bytes(id));
        return new String(cipher.doFinal(value, 12, value.length - 12), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
}
