package in.vaanikey.ime;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Minimal, secure, zero-dependency ContentProvider exposing ONLY exported
 * diagnostic log files inside <filesDir>/exports/ so Share Log sends a full
 * untruncated text file without hitting Binder TransactionTooLargeException.
 */
public final class LogExportProvider extends ContentProvider {

    public static final String AUTHORITY = "in.vaanikey.ime.logprovider";
    private static final String LOG_MIME = "text/plain";

    public static Uri getUriForLog(File logFile) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(logFile.getName())
                .build();
    }

    private File resolveSafeLogFile(Uri uri) throws FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || uri == null) {
            throw new FileNotFoundException("Provider context unavailable");
        }
        String fileName = uri.getLastPathSegment();
        if (fileName == null || fileName.isEmpty()
                || !(fileName.endsWith(".txt") || fileName.endsWith(".log"))
                || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new FileNotFoundException("Invalid log filename");
        }
        File baseDir = VaaniLogger.getExportsDir(ctx);
        File target = new File(baseDir, fileName);
        try {
            String baseCanonical = baseDir.getCanonicalPath() + File.separator;
            String targetCanonical = target.getCanonicalPath();
            if (!targetCanonical.startsWith(baseCanonical)) {
                throw new FileNotFoundException("Path traversal blocked");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Cannot resolve export path");
        }
        if (!target.exists() || !target.isFile()) {
            throw new FileNotFoundException("Log file not found: " + fileName);
        }
        return target;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new SecurityException("Read-only provider");
        }
        File file = resolveSafeLogFile(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return LOG_MIME;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File file = resolveSafeLogFile(uri);
            String[] cols = (projection != null && projection.length > 0)
                    ? projection
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            MatrixCursor cursor = new MatrixCursor(cols, 1);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                    row[i] = file.getName();
                } else if (OpenableColumns.SIZE.equals(cols[i])) {
                    row[i] = file.length();
                }
            }
            cursor.addRow(row);
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only");
    }
}
