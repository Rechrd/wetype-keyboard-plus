package dev.rechrd.wetypekeyboardplus;

import android.content.ClipDescription;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

final class CandidateNoticeImage {
    private final Uri source;
    private final String mimeType;
    final Bitmap preview;

    private CandidateNoticeImage(Uri source, String mimeType, Bitmap preview) {
        this.source = source;
        this.mimeType = mimeType;
        this.preview = preview;
    }

    static CandidateNoticeImage load(Context context, String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        Uri source = Uri.parse(path);
        if (source.getScheme() == null && new File(path).isAbsolute()) {
            source = Uri.fromFile(new File(path));
        }
        if (!"file".equals(source.getScheme()) && !"content".equals(source.getScheme())) {
            return null;
        }
        ContentResolver resolver = context.getContentResolver();
        try {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            try (InputStream stream = resolver.openInputStream(source)) {
                BitmapFactory.decodeStream(stream, null, size);
            }
            if (size.outMimeType == null || !size.outMimeType.startsWith("image/")) {
                return null;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (Math.max(size.outWidth, size.outHeight) / options.inSampleSize > 900) {
                options.inSampleSize *= 2;
            }
            try (InputStream stream = resolver.openInputStream(source)) {
                Bitmap preview = BitmapFactory.decodeStream(stream, null, options);
                return preview == null ? null : new CandidateNoticeImage(source, size.outMimeType, preview);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    boolean commit(Context context, EditorInfo editor, InputConnection connection, ClassLoader loader)
            throws ReflectiveOperationException {
        ClipDescription description = new ClipDescription("Clipboard image", new String[]{mimeType});
        if (editor == null || editor.contentMimeTypes == null) {
            return false;
        }
        boolean supported = false;
        for (String mime : editor.contentMimeTypes) {
            supported |= description.hasMimeType(mime);
        }
        if (!supported) {
            return false;
        }
        Uri uri = source;
        if ("file".equals(source.getScheme())) {
            Class<?> provider = Class.forName("androidx.core.content.FileProvider", false, loader);
            uri = (Uri) provider.getMethod("getUriForFile", Context.class, String.class, File.class)
                    .invoke(null, context, context.getPackageName() + ".external.fileprovider",
                            new File(source.getPath()));
        }
        return connection.commitContent(new InputContentInfo(uri, description, null),
                InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
    }

    boolean save(Context context) {
        if (Build.VERSION.SDK_INT < 29) {
            return false;
        }
        ContentResolver resolver = context.getContentResolver();
        String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,
                "Clipboard-" + UUID.randomUUID() + (ext == null ? "" : "." + ext));
        values.put(MediaStore.Images.Media.MIME_TYPE, mimeType);
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri target = null;
        boolean saved = false;
        try {
            target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (target == null) {
                return false;
            }
            try (InputStream input = resolver.openInputStream(source);
                    OutputStream output = resolver.openOutputStream(target)) {
                if (input == null || output == null) {
                    return false;
                }
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            saved = resolver.update(target, values, null, null) > 0;
            return saved;
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            if (!saved && target != null) {
                try {
                    resolver.delete(target, null, null);
                } catch (RuntimeException ignored) {
                    // The item remains pending and is never published as a saved picture.
                }
            }
        }
    }
}
