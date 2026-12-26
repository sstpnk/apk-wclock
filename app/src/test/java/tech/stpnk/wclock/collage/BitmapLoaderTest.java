package tech.stpnk.wclock.collage;

import android.graphics.Bitmap;
import android.media.ExifInterface;
import android.graphics.Color;
import android.graphics.RectF;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BitmapLoaderTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void wallDecodeBoundsPixelsAndKeepsOriginalGeometry() throws Exception {
        File file = temporaryFolder.newFile("photo.jpg");
        Bitmap source = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888);
        source.eraseColor(Color.RED);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            source.compress(Bitmap.CompressFormat.JPEG, 90, stream);
        }
        source.recycle();
        BitmapLoader loader = new BitmapLoader();
        long byteLimit = 64L * 1024L;

        BitmapLoader.DecodedPhoto photo = loader.decodeWallPhoto(new PhotoItem(file, 0),
                ApplicationProvider.getApplicationContext().getContentResolver(), 600, 400, byteLimit, byteLimit * 5L);

        assertNotNull(photo);
        assertEquals(1200, photo.sourceWidth);
        assertEquals(900, photo.sourceHeight);
        assertTrue("Thumbnail must respect its reserved texture bytes",
                (long) photo.bitmap.getWidth() * photo.bitmap.getHeight() * 4L <= byteLimit);

        ExifInterface exif = new ExifInterface(file.getAbsolutePath());
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, Integer.toString(ExifInterface.ORIENTATION_ROTATE_90));
        exif.saveAttributes();
        BitmapLoader.DecodedPhoto rotated = loader.decodeWallPhoto(new PhotoItem(file, 0),
                ApplicationProvider.getApplicationContext().getContentResolver(), 600, 400, byteLimit, byteLimit * 5L);

        assertNotNull(rotated);
        assertEquals(900, rotated.sourceWidth);
        assertEquals(1200, rotated.sourceHeight);
        assertTrue(rotated.bitmap.getHeight() > rotated.bitmap.getWidth());
    }

    @Test
    public void oddDimensionsRespectPixelBudgetWithoutOverflow() {
        BitmapLoader loader = new BitmapLoader();

        assertEquals(4, loader.sampleSize(1001, 751, 1000, 1000, 1, 1, 188000));
        assertEquals(2, loader.sampleSize(Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE, 1, 1, Long.MAX_VALUE / 4L));
    }

    @Test
    public void wallDecodeMatchesCardSizeButFocusKeepsMoreDetail() throws Exception {
        File file = temporaryFolder.newFile("large-wall-photo.jpg");
        Bitmap source = Bitmap.createBitmap(3200, 1800, Bitmap.Config.RGB_565);
        source.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            source.compress(Bitmap.CompressFormat.JPEG, 90, stream);
        }
        source.recycle();
        BitmapLoader loader = new BitmapLoader();
        PhotoItem item = new PhotoItem(file, 0);
        android.content.ContentResolver resolver = ApplicationProvider.getApplicationContext().getContentResolver();

        BitmapLoader.DecodedPhoto wall = loader.decodeWallPhoto(item, resolver, 1920, 1200,
                8L * 1024L * 1024L, 40L * 1024L * 1024L);
        Bitmap focus = loader.decode(item, resolver, 1920, 1200, 1, 1, 8L * 1024L * 1024L);

        assertNotNull(wall);
        assertNotNull(focus);
        assertEquals(3200, wall.sourceWidth);
        assertEquals(1800, wall.sourceHeight);
        assertMatchesCard(wall, 1920, 1200);
        assertTrue(focus.getWidth() > wall.bitmap.getWidth());
        assertTrue(focus.getHeight() > wall.bitmap.getHeight());
    }

    @Test
    public void wallAvoidsPowerOfTwoUndersamplingForTabletCards() throws Exception {
        File file = temporaryFolder.newFile("tablet-card.jpg");
        Bitmap source = Bitmap.createBitmap(4000, 3000, Bitmap.Config.RGB_565);
        source.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            source.compress(Bitmap.CompressFormat.JPEG, 90, stream);
        }
        source.recycle();
        BitmapLoader loader = new BitmapLoader();
        PhotoItem item = new PhotoItem(file, 0);
        android.content.ContentResolver resolver = ApplicationProvider.getApplicationContext().getContentResolver();
        long textureBytes = 16L * 1024L * 1024L / 10L;
        long workingBytes = 6L * 1024L * 1024L;

        BitmapLoader.DecodedPhoto landscape = loader.decodeWallPhoto(item, resolver, 1280, 800, textureBytes, workingBytes);
        assertNotNull(landscape);
        assertMatchesCard(landscape, 1280, 800);
        assertTrue(landscape.bitmap.getWidth() >= 584);
        assertTrue(landscape.bitmap.getWidth() <= 615);
        assertTrue((long) landscape.bitmap.getWidth() * landscape.bitmap.getHeight() * 4L <= textureBytes);

        ExifInterface exif = new ExifInterface(file.getAbsolutePath());
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, Integer.toString(ExifInterface.ORIENTATION_ROTATE_90));
        exif.saveAttributes();
        BitmapLoader.DecodedPhoto portrait = loader.decodeWallPhoto(item, resolver, 1280, 800, textureBytes, workingBytes);
        assertNotNull(portrait);
        assertEquals(3000, portrait.sourceWidth);
        assertEquals(4000, portrait.sourceHeight);
        assertMatchesCard(portrait, 1280, 800);
    }

    @Test
    public void wallWorkingBudgetCanLimitResolutionWithoutUpscalingDecodedPixels() throws Exception {
        File file = temporaryFolder.newFile("limited-workspace.jpg");
        Bitmap source = Bitmap.createBitmap(1200, 900, Bitmap.Config.RGB_565);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            source.compress(Bitmap.CompressFormat.JPEG, 90, stream);
        }
        source.recycle();
        long workingBytes = 64L * 1024L;
        BitmapLoader.DecodedPhoto photo = new BitmapLoader().decodeWallPhoto(new PhotoItem(file, 0),
                ApplicationProvider.getApplicationContext().getContentResolver(), 1280, 800,
                2L * 1024L * 1024L, workingBytes);
        assertNotNull(photo);
        assertTrue((long) photo.bitmap.getWidth() * photo.bitmap.getHeight() * 20L <= workingBytes);
    }

    private void assertMatchesCard(BitmapLoader.DecodedPhoto photo, int width, int height) {
        RectF frame = new CollageLayout().frameForIndex(0, width, height, photo.sourceWidth, photo.sourceHeight);
        assertTrue("Wall bitmap must cover the card without pixel enlargement", photo.bitmap.getWidth() >= Math.ceil(frame.width()));
        assertTrue("Wall bitmap must cover the card without pixel enlargement", photo.bitmap.getHeight() >= Math.ceil(frame.height()));
        assertTrue("Only a small sampling margin is needed", photo.bitmap.getWidth() <= Math.ceil(frame.width() * 1.06));
        assertTrue("Only a small sampling margin is needed", photo.bitmap.getHeight() <= Math.ceil(frame.height() * 1.06));
    }

    @Test
    public void rotateForOrientationSwapsDimensionsForExifRotate90() {
        Bitmap source = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888);
        Bitmap rotated = new BitmapLoader().rotateForOrientation(source, ExifInterface.ORIENTATION_ROTATE_90);

        assertEquals(80, rotated.getWidth());
        assertEquals(120, rotated.getHeight());
    }

    @Test
    public void sampleSizeKeepsDecodedBitmapCloseToWallTarget() {
        BitmapLoader loader = new BitmapLoader();

        // The wall uses a 3/2 bound: 3264x2448 becomes sample 4 (816x612), not sample 2.
        assertEquals(4, loader.sampleSize(3264, 2448, 960, 720, 3, 2));
        assertEquals(4, loader.sampleSize(4000, 3000, 960, 720, 3, 2));
        assertEquals(2, loader.sampleSize(2000, 1500, 960, 720, 3, 2));
        assertEquals(1, loader.sampleSize(800, 600, 960, 720, 3, 2));

        // Frame mode keeps the historical 2/1 bound so a full-screen photo stays sharp.
        assertEquals(2, loader.sampleSize(3264, 2448, 960, 720, 2, 1));
    }
}
