package com.lorrey.proteinguardian;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

public final class ExportProvider extends ContentProvider {
    private static final long LIFETIME = 900_000;
    private static final String NAME_PATTERN = ExportFiles.FILE_PREFIX + "[0-9]{8}\\.xlsx";

    static Uri create(Context context, ExportFiles.Request request, List<LogRecord> rows)
            throws IOException {
        File directory = new File(context.getCacheDir(), "shared-exports");
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("Share cache unavailable");
        purgeExpired(directory);
        String token = UUID.randomUUID().toString();
        String name = request.name();
        File file = new File(directory, token + "_" + name);
        try (var out = new FileOutputStream(file)) {
            ExportFiles.write(out, request, rows);
        } catch (IOException | RuntimeException failure) {
            file.delete();
            throw failure;
        }
        new Handler(Looper.getMainLooper()).postDelayed(file::delete, LIFETIME);
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".exports")
                .appendPath(token).appendPath(name).build();
    }

    static void purgeExpired(Context context) {
        purgeExpired(new File(context.getCacheDir(), "shared-exports"));
    }

    private static void purgeExpired(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - LIFETIME;
        for (File file : files) {
            if (file.lastModified() < cutoff) file.delete();
        }
    }

    private File resolve(Uri uri) {
        Context context = getContext();
        List<String> parts = uri.getPathSegments();
        if (context == null || parts.size() != 2 || !parts.get(1).matches(NAME_PATTERN)) return null;
        try {
            if (!UUID.fromString(parts.get(0)).toString().equals(parts.get(0))) return null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        File file = new File(new File(context.getCacheDir(), "shared-exports"),
                parts.get(0) + "_" + parts.get(1));
        if (!file.isFile()) return null;
        if (file.lastModified() < System.currentTimeMillis() - LIFETIME) {
            file.delete();
            return null;
        }
        return file;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        return resolve(uri) == null ? null : ExportFiles.MIME;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor result = new MatrixCursor(columns);
        File file = resolve(uri);
        if (file != null) {
            Object[] values = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) values[i] = uri.getLastPathSegment();
                if (OpenableColumns.SIZE.equals(columns[i])) values[i] = file.length();
            }
            result.addRow(values);
        }
        return result;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (file == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
