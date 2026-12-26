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
     * Frame mode keeps a 2/1 bound; wall thumbnails also have an area and memory bound.
     */
    public Bitmap decode(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        return decode(item, resolver, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator, Long.MAX_VALUE);
    }

    public Bitmap decode(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator, long maxBytes) {
        DecodedPhoto photo = decodePhoto(item, resolver, maxWidth, maxHeight,
                maxScaleNumerator, maxScaleDenominator, maxBytes / 4L, false, Long.MAX_VALUE);
        return photo == null ? null : photo.bitmap;
    }

    public DecodedPhoto decodeWallPhoto(PhotoItem item, ContentResolver resolver, int width, int height,
            long maxBytes, long maxWorkingBytes) {
        long maxPixels = Math.min(maxBytes / 4L, maxWorkingBytes / 20L);
        return decodePhoto(item, resolver, width, height, 1, 1, maxPixels, true, maxWorkingBytes);
    }

    private DecodedPhoto decodePhoto(PhotoItem item, ContentResolver resolver, int maxWidth, int maxHeight,
            int numerator, int denominator, long maxPixels, boolean wallMode, long maxWorkingBytes) {
        if (item == null) {
            return null;
        }
        if (maxPixels < 1L || (item.uri == null && item.file == null)) {
            return null;
        }
        InputStream boundsStream = null;
        InputStream bitmapStream = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            boundsStream = open(item, resolver);
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            closeQuietly(boundsStream);
            boundsStream = null;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            int targetWidth = 0;
            int targetHeight = 0;
            if (wallMode) {
                double scale = Math.min(1.0, CollageLayout.photoScale(maxWidth, maxHeight, bounds.outWidth, bounds.outHeight) * 1.05);
                scale = Math.min(scale, Math.sqrt(maxPixels / ((double) bounds.outWidth * bounds.outHeight)));
                targetWidth = Math.max(1, (int) (bounds.outWidth * scale));
                targetHeight = Math.max(1, (int) (bounds.outHeight * scale));
                if ((long) targetWidth * targetHeight > maxPixels) {
                    if (targetWidth >= targetHeight) {
                        targetWidth = (int) Math.max(1L, maxPixels / targetHeight);
                    } else {
                        targetHeight = (int) Math.max(1L, maxPixels / targetWidth);
                    }
                }
                long decodePixels = Math.max(1L, maxWorkingBytes / 4L - 2L * targetWidth * targetHeight);
                options.inSampleSize = wallSampleSize(bounds.outWidth, bounds.outHeight, targetWidth, targetHeight, decodePixels);
            } else {
                options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight, numerator, denominator, maxPixels);
            }
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            options.inScaled = false;
            bitmapStream = open(item, resolver);
            Bitmap bitmap = BitmapFactory.decodeStream(bitmapStream, null, options);
            if (wallMode && bitmap != null) {
                float scale = Math.min(1.0f, Math.min(targetWidth / (float) bitmap.getWidth(), targetHeight / (float) bitmap.getHeight()));
                int scaledWidth = Math.min(targetWidth, Math.max(1, Math.round(bitmap.getWidth() * scale)));
                int scaledHeight = Math.min(targetHeight, Math.max(1, Math.round(bitmap.getHeight() * scale)));
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true);
                if (scaled != bitmap) {
                    bitmap.recycle();
                    bitmap = scaled;
                }
            }
            int orientation = item.uri == null ? readFileOrientation(item.file) : readUriOrientation(item, resolver);
            bitmap = rotateForOrientation(bitmap, orientation);
            if (bitmap == null) {
                return null;
            }
            boolean rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 || orientation == ExifInterface.ORIENTATION_ROTATE_270;
            return new DecodedPhoto(bitmap, rotated ? bounds.outHeight : bounds.outWidth,
                    rotated ? bounds.outWidth : bounds.outHeight);
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(boundsStream);
            closeQuietly(bitmapStream);
        }
    }

    private InputStream open(PhotoItem item, ContentResolver resolver) throws java.io.IOException {
        return item.uri == null ? new FileInputStream(item.file) : resolver.openInputStream(item.uri);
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

    private int wallSampleSize(int sourceWidth, int sourceHeight, int targetWidth, int targetHeight, long maxDecodePixels) {
        int sample = 1;
        // Decode above the display size, then filter down exactly. Rounding the sample
        // upward first can leave only half the pixels needed in each dimension.
        while (sample < (1 << 30)) {
            long next = sample * 2L;
            if (sourceWidth / next < targetWidth || sourceHeight / next < targetHeight) {
                break;
            }
            sample *= 2;
        }
        while (sample < (1 << 30)
                && ((sourceWidth + (long) sample - 1L) / sample)
                * ((sourceHeight + (long) sample - 1L) / sample) > maxDecodePixels) {
            sample *= 2;
        }
        return sample;
    }

    int sampleSize(int sourceWidth, int sourceHeight, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator) {
        return sampleSize(sourceWidth, sourceHeight, maxWidth, maxHeight, maxScaleNumerator, maxScaleDenominator, Long.MAX_VALUE);
    }

    int sampleSize(int sourceWidth, int sourceHeight, int maxWidth, int maxHeight, int maxScaleNumerator, int maxScaleDenominator, long maxPixels) {
        int sample = 1;
        // Use ceiling dimensions so odd-sized images cannot round past the byte bound.
        long maxDecodedWidth = Math.max(1L, (long) maxWidth * maxScaleNumerator / maxScaleDenominator);
        long maxDecodedHeight = Math.max(1L, (long) maxHeight * maxScaleNumerator / maxScaleDenominator);
        while (true) {
            long decodedWidth = (sourceWidth + (long) sample - 1L) / sample;
            long decodedHeight = (sourceHeight + (long) sample - 1L) / sample;
            if ((decodedWidth <= maxDecodedWidth && decodedHeight <= maxDecodedHeight
                    && decodedWidth * decodedHeight <= Math.max(1L, maxPixels)) || sample == (1 << 30)) {
                return sample;
            }
            sample *= 2;
        }
    }

    public static final class DecodedPhoto {
        public final Bitmap bitmap;
        public final int sourceWidth;
        public final int sourceHeight;

        DecodedPhoto(Bitmap bitmap, int sourceWidth, int sourceHeight) {
            this.bitmap = bitmap;
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
        }
    }
}
