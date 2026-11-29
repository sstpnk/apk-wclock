package tech.stpnk.wclock.collage;

import android.content.ContentResolver;
import android.os.Build;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

public final class BitmapLoader implements BitmapDecoder {
    @Override
    public Bitmap decode(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight) {
        return decode(item, resolver, maxWidth, maxHeight, 2, 1);
    }

    /**
     * Decodes a photo with a bounded oversampling factor.
     *
     * The wall renders small cards and can use a tighter bound (3/2); the full-screen frame
     * keeps the historical 2/1 so the photo is not upscaled on a large display.
     */
    public Bitmap decode(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        if (item == null) {
            return null;
        }
        if (item.uri != null) {
            return decodeUri(item, resolver, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator);
        }
        return decodeFile(item.file, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator);
    }

    private Bitmap decodeFile(File file, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        if (file == null) {
            return null;
        }
        InputStream boundsStream = null;
        InputStream bitmapStream = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            boundsStream = new FileInputStream(file);
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            closeQuietly(boundsStream);
            boundsStream = null;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator);
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            bitmapStream = new FileInputStream(file);
            Bitmap bitmap = BitmapFactory.decodeStream(bitmapStream, null, options);
            return rotateForOrientation(bitmap, readFileOrientation(file));
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(boundsStream);
            closeQuietly(bitmapStream);
        }
    }

    private Bitmap decodeUri(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        InputStream boundsStream = null;
        InputStream bitmapStream = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            boundsStream = resolver.openInputStream(item.uri);
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            closeQuietly(boundsStream);
            boundsStream = null;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator);
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            bitmapStream = resolver.openInputStream(item.uri);
            Bitmap bitmap = BitmapFactory.decodeStream(bitmapStream, null, options);
            return rotateForOrientation(bitmap, readUriOrientation(item, resolver));
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(boundsStream);
            closeQuietly(bitmapStream);
        }
    }

    private void closeQuietly(InputStream stream) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (Exception ignored) {
        }
    }

    private int readFileOrientation(File file) {
        try {
            return new ExifInterface(file.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private int readUriOrientation(PhotoItem item, ContentResolver resolver) {
        if (Build.VERSION.SDK_INT < 24 || item == null || item.uri == null) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
        InputStream stream = null;
        try {
            stream = resolver.openInputStream(item.uri);
            return new ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            return ExifInterface.ORIENTATION_NORMAL;
        } finally {
            closeQuietly(stream);
        }
    }

    Bitmap rotateForOrientation(Bitmap bitmap, int orientation) {
        if (bitmap == null || orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            return bitmap;
        }
        Matrix matrix = new Matrix();
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
            matrix.postRotate(90.0f);
        } else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
            matrix.postRotate(180.0f);
        } else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
            matrix.postRotate(270.0f);
        } else {
            return bitmap;
        }
        Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (rotated != bitmap) {
            bitmap.recycle();
        }
        return rotated;
    }

    int sampleSize(int sourceWidth, int sourceHeight, int maxWidth, int maxHeight) {
        return sampleSize(sourceWidth, sourceHeight, maxWidth, maxHeight, 2, 1);
    }

    int sampleSize(int sourceWidth, int sourceHeight, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        int sample = 1;
        // Keep at most maxScale times the requested size for quality. The wall uses 3/2:
        // a 3264x2448 photo then decodes to 816x612 (sample 4) instead of 1632x1224 (sample 2),
        // which costs a quarter of the texture memory and no longer makes legacy GPUs evict
        // photo textures. Frame mode keeps 2/1 so a full-screen photo is not upscaled.
        int maxDecodedWidth = maxWidth * maxScaleNumerator / maxScaleDenominator;
        int maxDecodedHeight = maxHeight * maxScaleNumerator / maxScaleDenominator;
        while ((sourceWidth / sample) > maxDecodedWidth || (sourceHeight / sample) > maxDecodedHeight) {
            sample *= 2;
        }
        return sample;
    }
}
