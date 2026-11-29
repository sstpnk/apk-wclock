package tech.stpnk.wclock.collage;

import android.graphics.Bitmap;
import android.media.ExifInterface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BitmapLoaderTest {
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
