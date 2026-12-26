package tech.stpnk.wclock.render;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Before;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PhotoImageViewRendererTest {
    @Before
    public void advanceAnimationFramesExplicitly() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16L));
    }

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void frameDisplayWaitsUntilPanCanFinish() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        Bitmap bitmap = Bitmap.createBitmap(1200, 600, Bitmap.Config.RGB_565);

        long duration = renderer.frameDisplayDurationMillisForTest(bitmap, 5000L, 8);

        assertTrue("Wide frame should stay long enough for full pan", duration >= 70000L);
    }

    @Test
    public void repeatedFadeOutDoesNotRetireSamePhotoTwice() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565), 0, 0);

        renderer.fadeOutOldestViewForTest();
        renderer.fadeOutOldestViewForTest();

        assertEquals(0, renderer.activePhotoCountForTest());
        assertEquals(1, renderer.retiringPhotoCountForTest());
        assertEquals(1, renderer.getChildCount());
    }

    @Test
    public void expandedPhotoFrameFitsInsideViewWithoutStretching() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 400);
        Bitmap bitmap = Bitmap.createBitmap(100, 200, Bitmap.Config.RGB_565);

        RectF frame = renderer.expandedFrameForTest(bitmap);

        assertEquals(200.0f, frame.left, 0.01f);
        assertEquals(0.0f, frame.top, 0.01f);
        assertEquals(200.0f, frame.width(), 0.01f);
        assertEquals(400.0f, frame.height(), 0.01f);
    }

    @Test
    public void tappingPhotoWallPhotoEntersFocusedMode() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        ImageView view = (ImageView) renderer.getChildAt(0);
        view.setTranslationX(0.0f);
        view.setAlpha(1.0f);

        boolean handled = renderer.handlePhotoWallTap(view.getX() + view.getWidth() * 0.5f, view.getY() + view.getHeight() * 0.5f);

        assertTrue(handled);
        assertTrue(renderer.focusedForTest());
    }

    @Test
    public void focusListenerTracksExpansionAndCollapse() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        ImageView view = (ImageView) renderer.getChildAt(0);
        view.setTranslationX(0.0f);
        final List<Float> progress = new ArrayList<Float>();
        renderer.setFocusTransitionListener(new PhotoImageViewRenderer.FocusTransitionListener() {
            @Override
            public void onFocusProgress(float value) {
                progress.add(Float.valueOf(value));
            }
        });

        renderer.handlePhotoWallTap(view.getX() + view.getWidth() * 0.5f, view.getY() + view.getHeight() * 0.5f);
        advanceAnimations(300L);

        assertEquals(1.0f, progress.get(progress.size() - 1).floatValue(), 0.001f);

        renderer.handlePhotoWallTap(0.0f, 0.0f);
        advanceAnimations(250L);

        assertEquals(0.0f, progress.get(progress.size() - 1).floatValue(), 0.001f);
    }

    @Test
    public void focusedPhotoAutoCollapsesAfterConfiguredTimeout() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.setDisplaySettings(true, "photowall", "random", 18, 5, 1, 20);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        ImageView view = (ImageView) renderer.getChildAt(0);
        view.setTranslationX(0.0f);
        view.setAlpha(1.0f);

        renderer.handlePhotoWallTap(view.getX() + view.getWidth() * 0.5f, view.getY() + view.getHeight() * 0.5f);
        advanceAnimations(300L);

        assertTrue(renderer.focusedForTest());

        advanceAnimations(500L);
        renderer.setDisplaySettings(true, "photowall", "random", 18, 5, 1, 20);
        advanceAnimations(500L);

        assertFalse(renderer.focusedForTest());
    }

    @Test
    public void focusedPhotoTimeoutZeroWaitsForExplicitTap() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.setDisplaySettings(true, "photowall", "random", 18, 5, 0, 20);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        ImageView view = (ImageView) renderer.getChildAt(0);
        view.setTranslationX(0.0f);
        view.setAlpha(1.0f);

        renderer.handlePhotoWallTap(view.getX() + view.getWidth() * 0.5f, view.getY() + view.getHeight() * 0.5f);
        advanceAnimations(2000L);

        assertTrue(renderer.focusedForTest());

        renderer.handlePhotoWallTap(0.0f, 0.0f);

        assertFalse(renderer.focusedForTest());
    }

    @Test
    public void wallCardsEnterAtFullOpacity() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);

        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);

        assertEquals(1.0f, renderer.getChildAt(0).getAlpha(), 0.001f);
    }

    @Test
    public void renderFrameAtCapacityDoesNotRetireBeforeReplacementIsReady() throws Exception {
        File folder = temporaryFolder.newFolder("corrupt-photos");
        createCorruptImageFile(folder, "broken.jpg");
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        renderer.setDisplaySettings(true, "photowall", "random", 2, 5, 60, 20);
        renderer.setPhotoSource(folder.getAbsolutePath(), "");
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 1, 1);
        renderer.markFrameDueForTest();

        renderer.renderFrame();

        assertEquals("The old card must stay until the replacement bitmap is decoded",
                2, renderer.activePhotoCountForTest());
    }

    @Test
    @Config(sdk = {19, 28})
    public void displayedBitmapIsNotRecycledAfterDetaching() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 600);
        Bitmap bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565);
        renderer.showWallBitmapForTest(bitmap, 0, 0);

        renderer.recycle();
        advanceAnimations(500L);

        assertFalse("A display list may still use the bitmap after its view is detached",
                bitmap.isRecycled());
    }

    @Test
    @Config(sdk = {19, 28})
    public void repeatedWallReplacementsReuseBoundedSlotsWithoutBlankVisibleCards() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 400);
        renderer.setDisplaySettings(true, "photowall", "sequential", 2, 5, 60, 20);
        Set<View> slots = new HashSet<View>();

        for (int replacement = 0; replacement < 42; replacement++) {
            Bitmap bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565);
            renderer.showWallBitmapForTest(bitmap, replacement, replacement);
            advanceAnimations(3000L);

            assertEquals(Math.min(replacement + 1, 2), renderer.activePhotoCountForTest());
            assertEquals(0, renderer.retiringPhotoCountForTest());
            assertTrue("Only visible cards and one spare slot may remain", renderer.getChildCount() <= 3);
            for (int child = 0; child < renderer.getChildCount(); child++) {
                ImageView card = (ImageView) renderer.getChildAt(child);
                slots.add(card);
                if (card.getVisibility() == View.VISIBLE) {
                    assertNotNull("Every visible slot needs a photo", card.getDrawable());
                } else {
                    assertNull("The hidden spare must release its drawable", card.getDrawable());
                }
            }
            assertFalse(bitmap.isRecycled());
        }

        assertEquals("Steady state must stop creating new ImageViews", 3, slots.size());
        renderer.recycle();
        assertEquals(0, renderer.getChildCount());
        assertEquals(0L, renderer.attachedPhotoBytesForTest());
    }

    @Test
    public void memoryAccountingIncludesOutgoingPhotos() {
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());
        renderer.layout(0, 0, 600, 400);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 80, Bitmap.Config.RGB_565), 0, 0);
        renderer.fadeOutOldestViewForTest();
        renderer.showWallBitmapForTest(Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888), 1, 1);

        assertEquals(2L * 120L * 80L * 4L, renderer.attachedPhotoBytesForTest());
        assertEquals(1, renderer.activePhotoCountForTest());
        assertEquals(1, renderer.retiringPhotoCountForTest());
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void wallDecodeFitsRemainingBudgetWithoutRemovingCurrentPhoto() throws Exception {
        File folder = temporaryFolder.newFolder("bounded-photos");
        createImageFile(folder, "source.png");
        long budget = 8192L;
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext(), budget, false);
        renderer.layout(0, 0, 600, 400);
        renderer.setDisplaySettings(true, "photowall", "sequential", 1, 1, 60, 20);
        renderer.setPhotoSource(folder.getAbsolutePath(), "");
        Bitmap current = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        renderer.showWallBitmapForTest(current, 0, 0);
        renderer.markFrameDueForTest();

        renderer.renderFrame();
        awaitPhotoCount(renderer, 2);

        assertTrue(renderer.attachedPhotoBytesForTest() <= budget);
        assertEquals("Old photo must remain until the incoming animation ends", 0, renderer.retiringPhotoCountForTest());
        assertNotNull(((ImageView) renderer.getChildAt(0)).getDrawable());
        assertFalse(current.isRecycled());

        renderer.markFrameDueForTest();
        renderer.renderFrame();
        assertEquals("An incoming replacement must not start another decode", 2, renderer.activePhotoCountForTest());
        renderer.recycle();
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void focusedPhotoLoadsMoreDetailAndRestoresThumbnailOnCollapse() throws Exception {
        File folder = temporaryFolder.newFolder("focus-photos");
        Bitmap original = Bitmap.createBitmap(1200, 900, Bitmap.Config.RGB_565);
        original.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(new File(folder, "source.png"))) {
            original.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        original.recycle();
        long budget = 4L * 1024L * 1024L;
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext(), budget, false);
        renderer.layout(0, 0, 600, 400);
        renderer.setPhotoSource(folder.getAbsolutePath(), "");
        Bitmap thumbnail = Bitmap.createBitmap(120, 90, Bitmap.Config.RGB_565);
        renderer.showWallBitmapForTest(Bitmap.createBitmap(120, 90, Bitmap.Config.RGB_565), 0, 0);
        ImageView card = (ImageView) renderer.getChildAt(0);
        renderer.fadeOutOldestViewForTest();
        advanceAnimations(1600L);
        renderer.showWallBitmapForTest(thumbnail, 1, 0);
        assertSame("Focus must also work on a reused slot", card, renderer.getChildAt(0));
        card.setTranslationX(0.0f);
        renderer.handlePhotoWallTap(card.getX(), card.getY());
        advanceAnimations(300L);
        Bitmap focused = thumbnail;
        for (int i = 0; i < 200 && focused == thumbnail; i++) {
            Thread.sleep(10L);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            focused = ((android.graphics.drawable.BitmapDrawable) card.getDrawable()).getBitmap();
        }

        assertTrue("Focus should upgrade the wall thumbnail", focused.getWidth() > thumbnail.getWidth());
        assertTrue(renderer.attachedPhotoBytesForTest() <= budget);
        assertFalse(thumbnail.isRecycled());

        renderer.handlePhotoWallTap(0.0f, 0.0f);
        advanceAnimations(250L);

        assertSame(thumbnail, ((android.graphics.drawable.BitmapDrawable) card.getDrawable()).getBitmap());
        assertEquals(120L * 90L * 4L, renderer.attachedPhotoBytesForTest());
        assertFalse("The displayed detail bitmap must also be left to Android", focused.isRecycled());
        renderer.recycle();
    }

    private void awaitPhotoCount(PhotoImageViewRenderer renderer, int count) throws Exception {
        for (int i = 0; i < 200 && renderer.activePhotoCountForTest() != count; i++) {
            Thread.sleep(10L);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(count, renderer.activePhotoCountForTest());
    }

    private static void advanceAnimations(long millis) {
        while (millis > 0L) {
            long step = Math.min(16L, millis);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(step, TimeUnit.MILLISECONDS);
            millis -= step;
        }
    }

    @Test
    public void recycleAllowsSameSourceToBeLoadedAgain() throws Exception {
        File folder = temporaryFolder.newFolder("photos");
        createImageFile(folder, "source.png");
        PhotoImageViewRenderer renderer = new PhotoImageViewRenderer(ApplicationProvider.getApplicationContext());

        renderer.setPhotoSource(folder.getAbsolutePath(), "");
        assertEquals(1, renderer.sourcePhotoCountForTest());

        renderer.recycle();
        assertEquals(0, renderer.sourcePhotoCountForTest());

        renderer.setPhotoSource(folder.getAbsolutePath(), "");
        assertEquals(1, renderer.sourcePhotoCountForTest());
    }

    private void createCorruptImageFile(File folder, String name) throws Exception {
        FileOutputStream output = new FileOutputStream(new File(folder, name));
        try {
            output.write("not an image".getBytes("US-ASCII"));
        } finally {
            output.close();
        }
    }

    private void createImageFile(File folder, String name) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.rgb(230, 40, 40));
        FileOutputStream output = new FileOutputStream(new File(folder, name));
        try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        } finally {
            output.close();
            bitmap.recycle();
        }
    }
}
