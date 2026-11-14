package com.freecat.myrecipe.util;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

public class ImageStorageHelper {
    private static final int MAX_IMAGE_SIDE = 1080;
    private static final int JPEG_QUALITY = 80;

    private final ContentResolver contentResolver;
    private final File imagesDir;

    public ImageStorageHelper(Context context) {
        contentResolver = context.getApplicationContext().getContentResolver();
        imagesDir = new File(context.getApplicationContext().getFilesDir(), "images");
    }

    public StoredImage store(Uri uri) throws IOException {
        Bitmap source = null;
        Bitmap rotated = null;
        Bitmap scaled = null;
        File temporaryFile = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            decode(uri, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IOException("无法读取图片");
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight);
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            source = decode(uri, options);
            if (source == null) {
                throw new IOException("无法解析图片");
            }

            rotated = rotate(source, readRotation(uri));
            scaled = scaleDown(rotated);
            if (!imagesDir.exists() && !imagesDir.mkdirs()) {
                throw new IOException("无法创建图片目录");
            }

            String fileName = UUID.randomUUID().toString() + ".jpg";
            File outputFile = new File(imagesDir, fileName);
            temporaryFile = new File(imagesDir, UUID.randomUUID().toString() + ".tmp");
            try (FileOutputStream output = new FileOutputStream(temporaryFile)) {
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    throw new IOException("无法压缩图片");
                }
            }
            if (!temporaryFile.renameTo(outputFile)) {
                throw new IOException("无法保存图片");
            }
            temporaryFile = null;
            return new StoredImage(fileName, "/images/" + fileName);
        } finally {
            if (temporaryFile != null) {
                temporaryFile.delete();
            }
            recycleIfDistinct(scaled, rotated, source);
        }
    }

    private Bitmap decode(Uri uri, BitmapFactory.Options options) throws IOException {
        try (InputStream input = contentResolver.openInputStream(uri)) {
            if (input == null) {
                throw new IOException("无法打开图片");
            }
            return BitmapFactory.decodeStream(input, null, options);
        }
    }

    private int readRotation(Uri uri) {
        try (InputStream input = contentResolver.openInputStream(uri)) {
            if (input == null) {
                return 0;
            }
            int orientation = new ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
                return 90;
            }
            if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
                return 180;
            }
            if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
                return 270;
            }
        } catch (IOException ignored) {
            // EXIF 读取失败时按原始方向保存。
        }
        return 0;
    }

    private int calculateInSampleSize(int width, int height) {
        int sampleSize = 1;
        while (width / sampleSize > MAX_IMAGE_SIDE * 2 || height / sampleSize > MAX_IMAGE_SIDE * 2) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private Bitmap rotate(Bitmap source, int rotation) {
        if (rotation == 0) {
            return source;
        }
        Matrix matrix = new Matrix();
        matrix.postRotate(rotation);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    private Bitmap scaleDown(Bitmap source) {
        int largestSide = Math.max(source.getWidth(), source.getHeight());
        if (largestSide <= MAX_IMAGE_SIDE) {
            return source;
        }
        float scale = (float) MAX_IMAGE_SIDE / largestSide;
        int width = Math.round(source.getWidth() * scale);
        int height = Math.round(source.getHeight() * scale);
        return Bitmap.createScaledBitmap(source, width, height, true);
    }

    private void recycleIfDistinct(Bitmap scaled, Bitmap rotated, Bitmap source) {
        if (scaled != null && scaled != rotated && scaled != source) {
            scaled.recycle();
        }
        if (rotated != null && rotated != source) {
            rotated.recycle();
        }
        if (source != null) {
            source.recycle();
        }
    }

    public static class StoredImage {
        public String fileName;
        public String url;

        public StoredImage(String fileName, String url) {
            this.fileName = fileName;
            this.url = url;
        }
    }
}
