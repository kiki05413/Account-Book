package com.example.localledger;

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

public final class SummaryImageProvider extends ContentProvider {
    private static final String DIRECTORY = "summary-shares";

    static Uri uriFor(Context context, File imageFile) {
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + ".summary-images")
                .appendPath(imageFile.getName())
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        try {
            resolveImageFile(uri);
            return "image/png";
        } catch (FileNotFoundException exception) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                        String sortOrder) {
        File imageFile;
        try {
            imageFile = resolveImageFile(uri);
        } catch (FileNotFoundException exception) {
            throw new IllegalArgumentException("Image does not exist", exception);
        }
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        Object[] values = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) values[i] = imageFile.getName();
            else if (OpenableColumns.SIZE.equals(columns[i])) values[i] = imageFile.length();
        }
        cursor.addRow(values);
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Insert is not supported");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Delete is not supported");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Update is not supported");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only access");
        return ParcelFileDescriptor.open(resolveImageFile(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolveImageFile(Uri uri) throws FileNotFoundException {
        if (!"content".equals(uri.getScheme()) || uri.getPathSegments().size() != 1) {
            throw new FileNotFoundException("Invalid image URI");
        }
        Context context = getContext();
        if (context == null) throw new FileNotFoundException("Provider is unavailable");
        try {
            File directory = new File(context.getCacheDir(), DIRECTORY).getCanonicalFile();
            File imageFile = new File(directory, uri.getLastPathSegment()).getCanonicalFile();
            if (!directory.equals(imageFile.getParentFile())
                    || !imageFile.getName().matches("[a-f0-9-]+\\.png")
                    || !imageFile.isFile()) {
                throw new FileNotFoundException("Image does not exist");
            }
            return imageFile;
        } catch (IOException exception) {
            FileNotFoundException failure = new FileNotFoundException("Unable to open image");
            failure.initCause(exception);
            throw failure;
        }
    }
}
