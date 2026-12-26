package tech.stpnk.wclock.render;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.widget.ImageView;

import androidx.test.core.app.ApplicationProvider;

import tech.stpnk.wclock.settings.SettingsRepository;
import tech.stpnk.wclock.weather.WeatherRepository;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Checks view and bitmap continuity. PhotoWallPixelTest also checks software-drawn pixels;
 * hardware texture failures still need verification on a device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PhotoWallContinuityTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private String currentSource = "";

    @Test
    public void wallKeepsShowingPhotosWhileItRuns() throws Exception {
        PhotoImageViewRenderer renderer = renderer(photoFolder(12), 12, 5);
        tick(renderer);
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(1500L));
        layoutChildren(renderer);

        int framesWithoutPhoto = 0;
        int framesWithWhiteCard = 0;
        for (int i = 0; i < 20; i++) {
            tick(renderer);
            Snapshot snapshot = snapshot(renderer);
            if (snapshot.visibleCards == 0) {
                framesWithoutPhoto++;
            }
            if (snapshot.cardsWithoutBitmap > 0) {
                framesWithWhiteCard++;
            }
        }

        assertEquals("The wall must not show an empty photo layer while photos exist",
                0, framesWithoutPhoto);
        assertEquals("No card may stay on screen after its bitmap was released",
                0, framesWithWhiteCard);
    }

    @Test
    public void pausingTheControllerKeepsThePhotoLayerVisible() throws Exception {
        PhotoImageViewRenderer renderer = renderer(photoFolder(12), 12, 5);
        for (int i = 0; i < 6; i++) {
            tick(renderer);
        }
        int visibleBeforePause = snapshot(renderer).visibleCards;
        assertTrue("Steady state must show cards before the pause", visibleBeforePause > 0);

        RenderController controller = new RenderController(
                new ClockWeatherCollageView(ApplicationProvider.getApplicationContext()),
                renderer,
                new SettingsRepository(ApplicationProvider.getApplicationContext()),
                WeatherRepository.create(SettingsRepository.Settings.defaults()));

        controller.stop();

        assertEquals("Pausing the controller must not empty the photo layer",
                visibleBeforePause, snapshot(renderer).visibleCards);
        assertEquals("Pausing the controller must not release card bitmaps",
                0, snapshot(renderer).recycledDrawables);
    }

    @Test
    public void cardEntersWithVisibleContentInsteadOfAFullyTransparentFrame() throws Exception {
        PhotoImageViewRenderer renderer = renderer(photoFolder(12), 12, 5);

        step(renderer);

        View card = renderer.getChildAt(0);
        assertTrue("A card must be attached once the first bitmap is decoded", card != null);
        assertTrue("A card must not start fully invisible, which reads as a black wall frame",
                card.getAlpha() > 0.2f);
        assertTrue("A card must start with its bitmap already set",
                card instanceof ImageView && ((ImageView) card).getDrawable() instanceof BitmapDrawable);
    }

    @Test
    public void retiredCardsDoNotExposeClearedBitmaps() throws Exception {
        PhotoImageViewRenderer renderer = renderer(photoFolder(12), 1, 5);

        step(renderer);
        int attachedBefore = renderer.getChildCount();
        assertTrue("A card must be attached before it can be retired", attachedBefore > 0);

        renderer.markFrameDueForTest();
        step(renderer);
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(3000L));

        assertEquals("No card may keep a released bitmap attached",
                0, snapshot(renderer).recycledDrawables);
    }

    private PhotoImageViewRenderer renderer(File folder, int maxVisible, int changeSeconds) {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.setDisplaySettings(true, "photowall", "random", maxVisible, changeSeconds, 60, 20);
        currentSource = folder.getAbsolutePath();
        renderer.setPhotoSource(currentSource, "");
        return renderer;
    }

    private void tick(PhotoImageViewRenderer renderer) throws Exception {
        step(renderer);
        step(renderer);
    }

    /**
     * Mirrors one frame of the production loop: the controller re-applies the photo source
     * every frame, then asks the renderer for a frame.
     */
    private void step(PhotoImageViewRenderer renderer) throws Exception {
        renderer.setPhotoSource(currentSource, "");
        renderer.renderFrame();
        for (int attempt = 0; attempt < 200 && renderer.getChildCount() == 0; attempt++) {
            Thread.sleep(10L);
            ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(10L));
        }
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(120L));
        layoutChildren(renderer);
    }

    private void layoutChildren(PhotoImageViewRenderer renderer) {
        int width = renderer.getWidth();
        int height = renderer.getHeight();
        renderer.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        renderer.layout(0, 0, width, height);
        for (int i = 0; i < renderer.getChildCount(); i++) {
            View child = renderer.getChildAt(i);
            child.measure(
                    View.MeasureSpec.makeMeasureSpec(child.getLayoutParams().width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(child.getLayoutParams().height, View.MeasureSpec.EXACTLY));
            child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
        }
    }

    private Snapshot snapshot(PhotoImageViewRenderer renderer) {
        Snapshot snapshot = new Snapshot();
        for (int i = 0; i < renderer.getChildCount(); i++) {
            View child = renderer.getChildAt(i);
            if (!(child instanceof ImageView)) {
                continue;
            }
            ImageView image = (ImageView) child;
            Bitmap bitmap = image.getDrawable() instanceof BitmapDrawable
                    ? ((BitmapDrawable) image.getDrawable()).getBitmap()
                    : null;
            RectF bounds = new RectF(0, 0, image.getWidth(), image.getHeight());
            image.getMatrix().mapRect(bounds);
            bounds.offset(image.getLeft(), image.getTop());
            boolean onScreen = image.getVisibility() == View.VISIBLE && image.getAlpha() > 0.05f
                    && RectF.intersects(bounds, new RectF(0, 0, renderer.getWidth(), renderer.getHeight()));
            if (bitmap != null && bitmap.isRecycled()) {
                snapshot.recycledDrawables++;
            }
            if (!onScreen) {
                continue;
            }
            if (bitmap == null || bitmap.isRecycled()) {
                snapshot.cardsWithoutBitmap++;
            } else {
                snapshot.visibleCards++;
            }
        }
        return snapshot;
    }

    private File photoFolder(int count) throws Exception {
        File folder = temporaryFolder.newFolder("wall-photos");
        for (int i = 0; i < count; i++) {
            File image = new File(folder, "photo-" + (i < 10 ? "0" : "") + i + ".png");
            Bitmap bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawColor(Color.rgb(40 + i * 8, 90, 200));
            FileOutputStream output = new FileOutputStream(image);
            try {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            } finally {
                output.close();
                bitmap.recycle();
            }
        }
        return folder;
    }

    private static final class Snapshot {
        int visibleCards;
        int cardsWithoutBitmap;
        int recycledDrawables;
    }
}
