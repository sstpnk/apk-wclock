package tech.stpnk.wclock.render;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.util.concurrent.TimeUnit;
import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Software pixel checks; these cannot emulate a device's GPU or display-list lifetime. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhotoWallPixelTest {
    @Test
    public void replacementKeepsPhotoPixelsThroughEntranceAndRetirement() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16L));
        try (ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup()) {
            PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(activity.get(), 1024L * 1024L, true);
            renderer.setDisplaySettings(true, "photowall", "sequential", 1, 1, 60, 20);
            activity.get().setContentView(renderer);
            layout(renderer);
            Bitmap red = solidBitmap(Color.RED);
            renderer.showWallBitmapForTest(red, 0, 0);
            advance(renderer, 1600L);
            Bitmap blue = solidBitmap(Color.BLUE);
            renderer.showWallBitmapForTest(blue, 1, 1);
            layout(renderer);

            Bitmap frame = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888);
            int[] pixels = new int[600 * 400];
            for (int step = 0; step < 200; step++) {
                advance(renderer, 16L);
                renderer.draw(new Canvas(frame));
                frame.getPixels(pixels, 0, 600, 0, 0, 600, 400);
                int photoPixels = 0;
                for (int pixel : pixels) {
                    if (pixel == Color.RED || pixel == Color.BLUE) {
                        photoPixels++;
                    }
                }
                assertTrue("Photo content must remain visible at frame " + step, photoPixels > 0);
                assertTrue(renderer.getChildCount() <= 2);
                assertTrue(renderer.attachedPhotoBytesForTest() <= 1024L * 1024L);
                for (int i = 0; i < renderer.getChildCount(); i++) {
                    ImageView card = (ImageView) renderer.getChildAt(i);
                    if (card.getVisibility() != View.VISIBLE) {
                        continue;
                    }
                    Bitmap cardPixels = Bitmap.createBitmap(card.getWidth(), card.getHeight(), Bitmap.Config.ARGB_8888);
                    card.draw(new Canvas(cardPixels));
                    int center = cardPixels.getPixel(card.getWidth() / 2, card.getHeight() / 2);
                    assertTrue("A card's interior must contain its photo", center == Color.RED || center == Color.BLUE);
                    cardPixels.recycle();
                }
                if (step < 40) {
                    assertEquals("Old card stays while the replacement enters at frame " + step, 2, renderer.activePhotoCountForTest());
                }
            }

            assertEquals(2, renderer.getChildCount());
            assertEquals(1, renderer.activePhotoCountForTest());
            assertEquals(0, renderer.retiringPhotoCountForTest());
            assertFalse(red.isRecycled());
            assertFalse(blue.isRecycled());
            frame.recycle();
        }
    }

    private static Bitmap solidBitmap(int color) {
        Bitmap bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.RGB_565);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static void advance(PhotoImageViewRenderer renderer, long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
        layout(renderer);
    }

    private static void layout(PhotoImageViewRenderer renderer) {
        renderer.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        renderer.layout(0, 0, 600, 400);
    }
}
