package tech.stpnk.wclock.render;

import android.content.Context;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import tech.stpnk.wclock.BuildConfig;
import tech.stpnk.wclock.collage.BitmapLoader;
import tech.stpnk.wclock.collage.CollageEngine;
import tech.stpnk.wclock.collage.CollageLayout;
import tech.stpnk.wclock.collage.PhotoItem;
import tech.stpnk.wclock.collage.PhotoScanner;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public final class PhotoImageViewRenderer extends FrameLayout implements PhotoRenderer {
    private static final long FRAME_CROSSFADE_MS = 1800L;
    private static final long WALL_ENTRANCE_MS = 1400L;
    private static final long DECODE_RETRY_COOLDOWN_MS = 1000L;
    private static final long MIB = 1024L * 1024L;

    private final PhotoScanner scanner = new PhotoScanner();
    private final BitmapLoader loader = new BitmapLoader();
    private final CollageLayout layout = new CollageLayout();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<PhotoItem> photos = new ArrayList<PhotoItem>();
    private final List<ImageView> activeViews = new ArrayList<ImageView>();
    private final List<ImageView> retiringViews = new ArrayList<ImageView>();
    private final List<Integer> activeSourceIndexes = new ArrayList<Integer>();
    private final long photoMemoryBudgetBytes;
    private final Random random = new Random();
    private ExecutorService decodeExecutor;
    private ImageView spareWallView;
    private long createdCards;
    private long reusedCards;
    private long lastMemoryLogMillis = -60000L;
    private String loadedPath = "";
    private String loadedUri = "";
    private boolean catalogScanned;
    private boolean collageEnabled = true;
    private String photoDisplayMode = CollageEngine.MODE_PHOTOWALL;
    private String photoOrderMode = CollageEngine.ORDER_RANDOM;
    private int maxVisiblePhotos = 18;
    private int photoChangeSeconds = 5;
    private int focusedPhotoTimeoutSeconds = 60;
    private int framePanSpeedPxPerSecond = 20;
    private FocusTransitionListener focusTransitionListener;
    private boolean loading;
    private int generation;
    private int nextPhotoIndex;
    private int nextLayoutIndex;
    private long lastAddMillis;
    private long lastDecodeRequestMillis;
    private long currentFrameDisplayMillis;
    private FocusState focusState;
    private ValueAnimator focusAnimator;
    private boolean focusTransitionRunning;
    private final Runnable focusedPhotoTimeout = new Runnable() {
        @Override
        public void run() {
            if (focusState != null && !focusTransitionRunning) {
                collapseFocusedPhoto();
            }
        }
    };

    public PhotoImageViewRenderer(Context context) {
        this(context, Math.max(2L * MIB, Math.min(Runtime.getRuntime().maxMemory() / 3L,
                Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP ? 16L * MIB : 32L * MIB)), BuildConfig.SOFTWARE_PHOTOS);
    }

    PhotoImageViewRenderer(Context context, long photoMemoryBudgetBytes, boolean softwarePhotos) {
        super(context);
        this.photoMemoryBudgetBytes = photoMemoryBudgetBytes;
        setBackgroundColor(Color.rgb(12, 14, 16));
        setClipChildren(false);
        if (softwarePhotos) {
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }
    }

    public void setFocusTransitionListener(FocusTransitionListener listener) {
        focusTransitionListener = listener;
        dispatchFocusProgress(focusState == null ? 0.0f : 1.0f);
    }

    @Override
    public void setPhotoSource(String path, String uri) {
        String safePath = path == null ? "" : path;
        String safeUri = uri == null ? "" : uri;
        if (safePath.equals(loadedPath) && safeUri.equals(loadedUri) && catalogScanned) {
            return;
        }
        clearPhotos();
        loadedPath = safePath;
        loadedUri = safeUri;
        if (safeUri.length() > 0) {
            photos.addAll(scanner.scanTree(getContext().getContentResolver(), Uri.parse(safeUri)));
        } else if (safePath.length() > 0) {
            photos.addAll(scanner.scan(new File(safePath)));
        }
        catalogScanned = true;
    }

    @Override
    public void setDisplaySettings(boolean collageEnabled, String photoDisplayMode, String photoOrderMode, int maxVisiblePhotos, int photoChangeSeconds, int focusedPhotoTimeoutSeconds, int framePanSpeedPxPerSecond) {
        int previousMaxVisiblePhotos = this.maxVisiblePhotos;
        int safeFocusedPhotoTimeoutSeconds = Math.max(0, Math.min(3600, focusedPhotoTimeoutSeconds));
        boolean focusedPhotoTimeoutChanged = this.focusedPhotoTimeoutSeconds != safeFocusedPhotoTimeoutSeconds;
        this.collageEnabled = collageEnabled;
        this.photoDisplayMode = CollageEngine.MODE_FRAME.equals(photoDisplayMode) ? CollageEngine.MODE_FRAME : CollageEngine.MODE_PHOTOWALL;
        this.photoOrderMode = CollageEngine.ORDER_SEQUENTIAL.equals(photoOrderMode) ? CollageEngine.ORDER_SEQUENTIAL : CollageEngine.ORDER_RANDOM;
        this.maxVisiblePhotos = Math.max(1, Math.min(50, maxVisiblePhotos));
        this.photoChangeSeconds = Math.max(1, photoChangeSeconds);
        this.focusedPhotoTimeoutSeconds = safeFocusedPhotoTimeoutSeconds;
        this.framePanSpeedPxPerSecond = Math.max(4, Math.min(48, framePanSpeedPxPerSecond));
        if (focusState != null && focusedPhotoTimeoutChanged) {
            scheduleFocusedPhotoTimeout();
        }
        if (this.maxVisiblePhotos < previousMaxVisiblePhotos && CollageEngine.MODE_PHOTOWALL.equals(this.photoDisplayMode)) {
            retireExcessPhotos();
        }
    }

    @Override
    public void renderFrame() {
        if (!collageEnabled || photos.size() == 0 || getWidth() <= 0 || getHeight() <= 0 || loading || focusState != null || focusTransitionRunning) {
            return;
        }
        if (CollageEngine.MODE_FRAME.equals(photoDisplayMode)) {
            renderFrameMode();
            return;
        }
        renderPhotoWall();
    }

    @Override
    public void recycle() {
        clearPhotos();
        stopDecodeExecutor();
    }

    @Override
    protected void onDetachedFromWindow() {
        // The render loop no longer releases photos on pause, so this is where the photo
        // layer hands its bitmaps back while the screen is being torn down.
        clearPhotos();
        stopDecodeExecutor();
        super.onDetachedFromWindow();
    }

    private void executeDecode(Runnable task) {
        if (decodeExecutor == null) {
            decodeExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "wclock-photo-decode");
                    thread.setDaemon(true);
                    return thread;
                }
            });
        }
        decodeExecutor.execute(task);
    }

    private void stopDecodeExecutor() {
        if (decodeExecutor != null) {
            decodeExecutor.shutdownNow();
            decodeExecutor = null;
        }
    }

    private void renderFrameMode() {
        if (activeViews.size() == 0) {
            requestNextBitmap(true);
            return;
        }
        long displayMillis = Math.max(Math.max(1, photoChangeSeconds) * 1000L, currentFrameDisplayMillis);
        if (SystemClock.uptimeMillis() - lastAddMillis >= displayMillis && activeViews.size() == 1) {
            requestNextBitmap(true);
        }
    }

    private void renderPhotoWall() {
        // Include the incoming card and wait for the outgoing animation to finish before
        // allocating another texture, even when the change interval is shorter than it.
        if (activeViews.size() > maxVisiblePhotos || !retiringViews.isEmpty()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (lastAddMillis != 0 && now - lastAddMillis < Math.max(1, photoChangeSeconds) * 1000L) {
            return;
        }
        requestNextBitmap(false);
    }

    private void requestNextBitmap(final boolean frameMode) {
        if (loading) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (lastDecodeRequestMillis != 0L && now - lastDecodeRequestMillis < DECODE_RETRY_COOLDOWN_MS) {
            return;
        }
        final long remainingBytes = photoMemoryBudgetBytes - attachedPhotoBytes();
        // Wall decoding also reserves its temporary sampled, scaled and rotated pixels.
        final long decodeBytes = frameMode ? remainingBytes / 2L
                : Math.min(remainingBytes / 5L, photoMemoryBudgetBytes / (maxVisiblePhotos + 2L));
        if (decodeBytes < 4L) {
            return;
        }
        lastDecodeRequestMillis = now;
        loading = true;
        final int requestGeneration = generation;
        final int sourceIndex = nextPhotoIndex();
        if (CollageEngine.ORDER_SEQUENTIAL.equals(photoOrderMode)) {
            nextPhotoIndex = (sourceIndex + 1) % photos.size();
        }
        final PhotoItem item = photos.get(sourceIndex);
        final int layoutIndex = nextLayoutIndex++;
        final int maxWidth = Math.max(320, Math.min(getWidth(), 960));
        final int maxHeight = Math.max(320, Math.min(getHeight(), 720));
        final int width = getWidth();
        final int height = getHeight();
        executeDecode(new Runnable() {
            @Override
            public void run() {
                final BitmapLoader.DecodedPhoto photo = frameMode ? null
                        : loader.decodeWallPhoto(item, getContext().getContentResolver(), width, height, decodeBytes, remainingBytes);
                final Bitmap bitmap = frameMode
                        ? loader.decode(item, getContext().getContentResolver(), maxWidth, maxHeight, 2, 1, decodeBytes)
                        : photo == null ? null : photo.bitmap;
                if (bitmap != null) {
                    bitmap.prepareToDraw();
                }
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (requestGeneration != generation) {
                            recycleBitmap(bitmap);
                            return;
                        }
                        loading = false;
                        if (bitmap == null) {
                            if (focusState != null) {
                                requestFocusedBitmap(focusState);
                            }
                            return;
                        }
                        if (focusState != null || focusTransitionRunning
                                || frameMode != CollageEngine.MODE_FRAME.equals(photoDisplayMode)
                                || !collageEnabled || attachedPhotoBytes() + bitmapBytes(bitmap) > photoMemoryBudgetBytes) {
                            recycleBitmap(bitmap);
                            if (focusState != null) {
                                requestFocusedBitmap(focusState);
                            }
                            return;
                        }
                        if (frameMode) {
                            showFrameBitmap(bitmap, sourceIndex);
                        } else {
                            RectF frame = layout.frameForIndex(layoutIndex, width, height, photo.sourceWidth, photo.sourceHeight);
                            showWallBitmap(bitmap, frame, layoutIndex, sourceIndex);
                        }
                    }
                });
            }
        });
    }

    private void showFrameBitmap(Bitmap bitmap, int sourceIndex) {
        final ImageView view = imageView(bitmap, false);
        FrameLayout.LayoutParams params = frameLayoutParams(bitmap);
        view.setAlpha(0.0f);
        addView(view, params);
        activeViews.add(view);
        activeSourceIndexes.add(Integer.valueOf(sourceIndex));
        currentFrameDisplayMillis = frameDisplayDurationMillis(bitmap, Math.max(1, photoChangeSeconds) * 1000L, framePanSpeedPxPerSecond);
        animateFramePan(view, bitmap, currentFrameDisplayMillis);
        view.animate().alpha(1.0f).setDuration(FRAME_CROSSFADE_MS).start();
        while (activeViews.size() > 2) {
            removeOldestView();
        }
        if (activeViews.size() == 2) {
            final ImageView old = activeViews.get(0);
            old.animate().alpha(0.0f).setDuration(FRAME_CROSSFADE_MS).withEndAction(new Runnable() {
                @Override
                public void run() {
                    removePhotoView(old);
                }
            }).start();
        }
        lastAddMillis = SystemClock.uptimeMillis();
    }

    private void animateFramePan(ImageView view, Bitmap bitmap, long duration) {
        float scale = Math.max(getWidth() / (float) Math.max(1, bitmap.getWidth()), getHeight() / (float) Math.max(1, bitmap.getHeight()));
        float drawWidth = bitmap.getWidth() * scale;
        float drawHeight = bitmap.getHeight() * scale;
        float maxX = Math.max(0.0f, drawWidth - getWidth());
        float maxY = Math.max(0.0f, drawHeight - getHeight());
        if (maxX >= maxY && maxX > 0.0f) {
            view.setTranslationX(0.0f);
            view.setTranslationY(-maxY * 0.5f);
            view.animate().translationX(-maxX).setDuration(duration).setInterpolator(new LinearInterpolator()).start();
        } else if (maxY > 0.0f) {
            view.setTranslationX(-maxX * 0.5f);
            view.setTranslationY(0.0f);
            view.animate().translationY(-maxY).setDuration(duration).setInterpolator(new LinearInterpolator()).start();
        } else {
            view.setTranslationX(0.0f);
            view.setTranslationY(0.0f);
        }
    }

    private void showWallBitmap(Bitmap bitmap, int layoutIndex, int sourceIndex) {
        RectF frame = layout.frameForIndex(layoutIndex, getWidth(), getHeight(), bitmap.getWidth(), bitmap.getHeight());
        showWallBitmap(bitmap, frame, layoutIndex, sourceIndex);
    }

    private void showWallBitmap(Bitmap bitmap, RectF frame, int layoutIndex, int sourceIndex) {
        ImageView view = imageView(bitmap, true);
        int border = borderSize();
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.max(1, Math.round(frame.width() + border * 2.0f)), Math.max(1, Math.round(frame.height() + border * 2.0f)));
        params.leftMargin = Math.round(frame.left - border);
        params.topMargin = Math.round(frame.top - border);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setRotation(layout.rotationForIndex(layoutIndex));
        view.setAlpha(1.0f);
        view.setTranslationX(layoutIndex % 2 == 0 ? -frame.width() - 20.0f : getWidth() + 20.0f);
        if (view.getParent() == null) {
            addView(view, params);
        } else {
            view.setLayoutParams(params);
            view.bringToFront();
        }
        activeViews.add(view);
        activeSourceIndexes.add(Integer.valueOf(sourceIndex));
        view.animate().translationX(0.0f).setDuration(WALL_ENTRANCE_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (!activeViews.isEmpty() && activeViews.get(activeViews.size() - 1) == view) {
                    retireExcessPhotos();
                }
            }
        }).start();
        lastAddMillis = SystemClock.uptimeMillis();
        logPhotoMemory();
    }

    private void retireExcessPhotos() {
        if (focusState != null || focusTransitionRunning) {
            return;
        }
        while (activeViews.size() > maxVisiblePhotos) {
            fadeOutOldestView();
        }
    }

    public boolean handlePhotoWallTap(float x, float y) {
        if (focusState != null) {
            collapseFocusedPhoto();
            return true;
        }
        if (focusTransitionRunning) {
            return true;
        }
        if (!collageEnabled || !CollageEngine.MODE_PHOTOWALL.equals(photoDisplayMode)) {
            return false;
        }
        ImageView tapped = findTopmostPhotoAt(x, y);
        if (tapped == null) {
            return false;
        }
        expandPhoto(tapped);
        return true;
    }

    private ImageView imageView(Bitmap bitmap, boolean bordered) {
        ImageView view;
        if (bordered && spareWallView != null) {
            view = spareWallView;
            spareWallView = null;
            reusedCards++;
        } else {
            view = new ImageView(getContext());
            createdCards++;
        }
        view.animate().cancel();
        view.animate().withEndAction(null);
        view.setTranslationX(0.0f);
        view.setTranslationY(0.0f);
        if (bordered) {
            int border = borderSize();
            view.setBackgroundColor(0xFFF4F1EA);
            view.setPadding(border, border, border, border);
        }
        view.setImageBitmap(bitmap);
        view.setVisibility(View.VISIBLE);
        return view;
    }

    private int borderSize() {
        return Math.max(2, Math.round(getResources().getDisplayMetrics().density * 4.0f));
    }

    private FrameLayout.LayoutParams frameLayoutParams(Bitmap bitmap) {
        float scale = Math.max(getWidth() / (float) Math.max(1, bitmap.getWidth()), getHeight() / (float) Math.max(1, bitmap.getHeight()));
        int width = Math.max(getWidth(), Math.round(bitmap.getWidth() * scale));
        int height = Math.max(getHeight(), Math.round(bitmap.getHeight() * scale));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.leftMargin = 0;
        params.topMargin = 0;
        return params;
    }

    private int nextPhotoIndex() {
        if (CollageEngine.ORDER_SEQUENTIAL.equals(photoOrderMode)) {
            return nextPhotoIndex % photos.size();
        }
        int start = random.nextInt(photos.size());
        for (int offset = 0; offset < photos.size(); offset++) {
            int candidate = (start + offset) % photos.size();
            if (!activeSourceIndexes.contains(Integer.valueOf(candidate))) {
                return candidate;
            }
        }
        return start;
    }

    private void removeOldestView() {
        if (activeViews.size() == 0) {
            return;
        }
        removePhotoView(activeViews.get(0));
    }

    private void fadeOutOldestView() {
        if (activeViews.size() == 0) {
            return;
        }
        final ImageView old = activeViews.get(0);
        int index = activeViews.indexOf(old);
        if (index >= 0) {
            activeViews.remove(index);
            activeSourceIndexes.remove(index);
        }
        if (!retiringViews.contains(old)) {
            retiringViews.add(old);
        }
        // Keep the card fully opaque and slide it out instead of fading it against the dark
        // background. An alpha fade over #0C0E10 dims the whole wall for a moment on every
        // photo change and reads as flicker on slow hardware renderers.
        float exitX = old.getX() + old.getWidth() * 0.5f < getWidth() * 0.5f
                ? -getWidth() - old.getWidth() - 40.0f
                : getWidth() + old.getWidth() + 40.0f;
        old.animate().translationX(exitX).setDuration(WALL_ENTRANCE_MS).withEndAction(new Runnable() {
            @Override
            public void run() {
                removePhotoView(old);
            }
        }).start();
    }

    private void removePhotoView(ImageView view) {
        removePhotoView(view, true);
    }

    private void removePhotoView(ImageView view, boolean keepForReuse) {
        view.animate().cancel();
        view.animate().withEndAction(null);
        boolean removingFocusedView = focusState != null && focusState.view == view;
        if (removingFocusedView) {
            cancelFocusAnimator();
            cancelFocusedPhotoTimeout();
            focusState = null;
            focusTransitionRunning = false;
            dispatchFocusProgress(0.0f);
        }
        int index = activeViews.indexOf(view);
        if (index >= 0) {
            activeViews.remove(index);
            activeSourceIndexes.remove(index);
        }
        retiringViews.remove(view);
        if (keepForReuse && CollageEngine.MODE_PHOTOWALL.equals(photoDisplayMode)
                && spareWallView == null && view.getParent() == this) {
            // Keep one hidden slot attached so steady-state replacements reuse the view
            // and its rendering node. Never reuse or recycle pixels still held by HWUI.
            view.setVisibility(View.INVISIBLE);
            view.setImageDrawable(null);
            spareWallView = view;
        } else {
            removeView(view);
            view.setImageDrawable(null);
        }
        logPhotoMemory();
    }

    private static long bitmapBytes(Bitmap bitmap) {
        return Math.max(bitmap.getAllocationByteCount(), (long) bitmap.getWidth() * bitmap.getHeight() * 4L);
    }

    private long attachedPhotoBytes() {
        long bytes = 0L;
        for (int i = 0; i < getChildCount(); i++) {
            Bitmap bitmap = bitmapForView((ImageView) getChildAt(i));
            if (bitmap != null) {
                bytes += bitmapBytes(bitmap);
            }
        }
        if (focusState != null && bitmapForView(focusState.view) != focusState.thumbnail) {
            bytes += bitmapBytes(focusState.thumbnail);
        }
        return bytes;
    }

    private void logPhotoMemory() {
        long now = SystemClock.uptimeMillis();
        if (now - lastMemoryLogMillis >= 60000L) {
            lastMemoryLogMillis = now;
            Runtime runtime = Runtime.getRuntime();
            int largestEdge = 0;
            for (int i = 0; i < getChildCount(); i++) {
                Bitmap bitmap = bitmapForView((ImageView) getChildAt(i));
                if (bitmap != null) {
                    largestEdge = Math.max(largestEdge, Math.max(bitmap.getWidth(), bitmap.getHeight()));
                }
            }
            Log.i("WClockPhotos", "active=" + activeViews.size() + " retiring=" + retiringViews.size()
                    + " slots=" + getChildCount() + " created=" + createdCards + " reused=" + reusedCards
                    + " estimatedBytes=" + attachedPhotoBytes() + " budget=" + photoMemoryBudgetBytes
                    + " largestEdge=" + largestEdge + " focused=" + (focusState != null)
                    + " javaBytes=" + (runtime.totalMemory() - runtime.freeMemory())
                    + " nativeBytes=" + Debug.getNativeHeapAllocatedSize()
                    + " hardware=" + isHardwareAccelerated()
                    + " software=" + (getLayerType() == View.LAYER_TYPE_SOFTWARE));
        }
    }

    private void clearPhotos() {
        generation++;
        loading = false;
        catalogScanned = false;
        handler.removeCallbacksAndMessages(null);
        cancelFocusedPhotoTimeout();
        if (focusAnimator != null) {
            focusAnimator.cancel();
            focusAnimator = null;
        }
        focusState = null;
        focusTransitionRunning = false;
        dispatchFocusProgress(0.0f);
        for (int i = activeViews.size() - 1; i >= 0; i--) {
            removePhotoView(activeViews.get(i), false);
        }
        for (int i = retiringViews.size() - 1; i >= 0; i--) {
            removePhotoView(retiringViews.get(i), false);
        }
        if (spareWallView != null) {
            removeView(spareWallView);
            spareWallView.setImageDrawable(null);
            spareWallView = null;
        }
        activeViews.clear();
        retiringViews.clear();
        activeSourceIndexes.clear();
        photos.clear();
        nextPhotoIndex = 0;
        nextLayoutIndex = 0;
        lastAddMillis = 0L;
        lastDecodeRequestMillis = 0L;
        currentFrameDisplayMillis = 0L;
    }

    long frameDisplayDurationMillisForTest(Bitmap bitmap, long intervalMs, int panSpeedPxPerSecond) {
        return frameDisplayDurationMillis(bitmap, intervalMs, panSpeedPxPerSecond);
    }

    private long frameDisplayDurationMillis(Bitmap bitmap, long intervalMs, int panSpeedPxPerSecond) {
        float scale = Math.max(getWidth() / (float) Math.max(1, bitmap.getWidth()), getHeight() / (float) Math.max(1, bitmap.getHeight()));
        float drawWidth = bitmap.getWidth() * scale;
        float drawHeight = bitmap.getHeight() * scale;
        float maxPanPx = Math.max(0.0f, Math.max(drawWidth - getWidth(), drawHeight - getHeight()));
        long panDuration = (long) Math.ceil(maxPanPx / Math.max(4.0f, Math.min(48.0f, panSpeedPxPerSecond)) * 1000.0f);
        return Math.max(intervalMs, panDuration);
    }

    private ImageView findTopmostPhotoAt(float x, float y) {
        for (int i = activeViews.size() - 1; i >= 0; i--) {
            ImageView view = activeViews.get(i);
            float left = view.getX() - view.getTranslationX();
            float top = view.getY() - view.getTranslationY();
            if (view.getAlpha() > 0.05f && x >= left && x <= left + view.getWidth()
                    && y >= top && y <= top + view.getHeight()) {
                return view;
            }
        }
        return null;
    }

    private void expandPhoto(final ImageView view) {
        final Bitmap bitmap = bitmapForView(view);
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        cancelFocusAnimator();
        cancelFocusedPhotoTimeout();
        view.animate().cancel();
        final int childIndex = indexOfChild(view);
        view.bringToFront();
        final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        int activeIndex = activeViews.indexOf(view);
        int sourceIndex = activeIndex < 0 ? -1 : activeSourceIndexes.get(activeIndex).intValue();
        PhotoItem item = sourceIndex >= 0 && sourceIndex < photos.size() ? photos.get(sourceIndex) : null;
        final FocusState state = new FocusState(view, params.leftMargin, params.topMargin, params.width, params.height, view.getRotation(), view.getTranslationX(), view.getTranslationY(), childIndex, bitmap, item);
        focusState = state;
        focusTransitionRunning = true;
        dispatchFocusProgress(0.0f);
        if (view.getAlpha() < 1.0f) {
            view.animate().alpha(1.0f).setDuration(120L).start();
        } else {
            view.setAlpha(1.0f);
        }
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setPadding(0, 0, 0, 0);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        RectF target = expandedFrame(bitmap);
        animatePhotoFrame(state, target, 260L, new Runnable() {
            @Override
            public void run() {
                focusTransitionRunning = false;
                scheduleFocusedPhotoTimeout();
                requestFocusedBitmap(state);
            }
        });
    }

    private void requestFocusedBitmap(final FocusState state) {
        if (loading || focusState != state || state.item == null || bitmapForView(state.view) != state.thumbnail) {
            return;
        }
        final long decodeBytes = (photoMemoryBudgetBytes - attachedPhotoBytes()) / 2L;
        if (decodeBytes <= bitmapBytes(state.thumbnail)) {
            return;
        }
        loading = true;
        final int requestGeneration = generation;
        final int width = Math.max(1, getWidth());
        final int height = Math.max(1, getHeight());
        executeDecode(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = loader.decode(state.item, getContext().getContentResolver(), width, height, 1, 1, decodeBytes);
                if (bitmap != null) {
                    bitmap.prepareToDraw();
                }
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (requestGeneration != generation) {
                            recycleBitmap(bitmap);
                            return;
                        }
                        loading = false;
                        if (bitmap == null) {
                            return;
                        }
                        if (focusState != state || bitmapBytes(bitmap) <= bitmapBytes(state.thumbnail)
                                || attachedPhotoBytes() + bitmapBytes(bitmap) > photoMemoryBudgetBytes) {
                            recycleBitmap(bitmap);
                            return;
                        }
                        state.view.setImageBitmap(bitmap);
                        logPhotoMemory();
                    }
                });
            }
        });
    }

    private void collapseFocusedPhoto() {
        final FocusState state = focusState;
        if (state == null) {
            return;
        }
        focusState = null;
        cancelFocusedPhotoTimeout();
        cancelFocusAnimator();
        focusTransitionRunning = true;
        dispatchFocusProgress(1.0f);
        RectF target = new RectF(state.leftMargin, state.topMargin, state.leftMargin + state.width, state.topMargin + state.height);
        animatePhotoFrame(state, target, 220L, new Runnable() {
            @Override
            public void run() {
                state.view.setImageBitmap(state.thumbnail);
                state.view.setBackgroundColor(0xFFF4F1EA);
                int border = borderSize();
                state.view.setPadding(border, border, border, border);
                state.view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                state.view.setTranslationX(state.translationX);
                state.view.setTranslationY(state.translationY);
                restoreChildIndex(state);
                focusTransitionRunning = false;
                lastAddMillis = SystemClock.uptimeMillis();
                retireExcessPhotos();
            }
        });
    }

    private void restoreChildIndex(FocusState state) {
        if (indexOfChild(state.view) < 0) {
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) state.view.getLayoutParams();
        removeView(state.view);
        int index = Math.max(0, Math.min(getChildCount(), state.childIndex));
        addView(state.view, index, params);
    }

    private void animatePhotoFrame(final FocusState state, final RectF target, long duration, final Runnable endAction) {
        final ImageView view = state.view;
        final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        final float startLeft = params.leftMargin;
        final float startTop = params.topMargin;
        final float startWidth = params.width;
        final float startHeight = params.height;
        final float startRotation = view.getRotation();
        final float targetRotation = focusState == state ? 0.0f : state.rotation;
        final boolean expanding = focusState == state;
        focusTransitionRunning = true;
        focusAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        focusAnimator.setDuration(duration);
        focusAnimator.setInterpolator(new DecelerateInterpolator());
        focusAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float progress = ((Float) animation.getAnimatedValue()).floatValue();
                params.leftMargin = Math.round(lerp(startLeft, target.left, progress));
                params.topMargin = Math.round(lerp(startTop, target.top, progress));
                params.width = Math.max(1, Math.round(lerp(startWidth, target.width(), progress)));
                params.height = Math.max(1, Math.round(lerp(startHeight, target.height(), progress)));
                view.setLayoutParams(params);
                view.setRotation(lerp(startRotation, targetRotation, progress));
                dispatchFocusProgress(expanding ? progress : 1.0f - progress);
            }
        });
        focusAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
                focusTransitionRunning = false;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (focusAnimator == animation) {
                    focusAnimator = null;
                }
                if (!canceled && endAction != null) {
                    endAction.run();
                }
            }
        });
        focusAnimator.start();
    }

    private RectF expandedFrame(Bitmap bitmap) {
        float scale = Math.min(getWidth() / (float) Math.max(1, bitmap.getWidth()), getHeight() / (float) Math.max(1, bitmap.getHeight()));
        int width = Math.max(1, Math.round(bitmap.getWidth() * scale));
        int height = Math.max(1, Math.round(bitmap.getHeight() * scale));
        float left = (getWidth() - width) * 0.5f;
        float top = (getHeight() - height) * 0.5f;
        return new RectF(left, top, left + width, top + height);
    }

    private Bitmap bitmapForView(ImageView view) {
        return view.getDrawable() instanceof BitmapDrawable ? ((BitmapDrawable) view.getDrawable()).getBitmap() : null;
    }

    private void cancelFocusAnimator() {
        if (focusAnimator != null) {
            focusAnimator.cancel();
            focusAnimator = null;
        }
        focusTransitionRunning = false;
    }

    private void scheduleFocusedPhotoTimeout() {
        cancelFocusedPhotoTimeout();
        if (focusedPhotoTimeoutSeconds <= 0 || focusState == null || focusTransitionRunning) {
            return;
        }
        handler.postDelayed(focusedPhotoTimeout, focusedPhotoTimeoutSeconds * 1000L);
    }

    private void cancelFocusedPhotoTimeout() {
        handler.removeCallbacks(focusedPhotoTimeout);
    }

    private void dispatchFocusProgress(float progress) {
        if (focusTransitionListener != null) {
            focusTransitionListener.onFocusProgress(progress);
        }
    }

    private void recycleBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private float lerp(float start, float end, float progress) {
        return start + (end - start) * progress;
    }

    void showWallBitmapForTest(Bitmap bitmap, int layoutIndex, int sourceIndex) {
        showWallBitmap(bitmap, layoutIndex, sourceIndex);
    }

    void fadeOutOldestViewForTest() {
        fadeOutOldestView();
    }

    void markFrameDueForTest() {
        lastAddMillis = 0L;
    }

    long attachedPhotoBytesForTest() {
        return attachedPhotoBytes();
    }

    int activePhotoCountForTest() {
        return activeViews.size();
    }

    int retiringPhotoCountForTest() {
        return retiringViews.size();
    }

    int sourcePhotoCountForTest() {
        return photos.size();
    }

    boolean focusedForTest() {
        return focusState != null;
    }

    RectF expandedFrameForTest(Bitmap bitmap) {
        return expandedFrame(bitmap);
    }

    public interface FocusTransitionListener {
        void onFocusProgress(float progress);
    }

    private static final class FocusState {
        final ImageView view;
        final int leftMargin;
        final int topMargin;
        final int width;
        final int height;
        final float rotation;
        final float translationX;
        final float translationY;
        final int childIndex;
        final Bitmap thumbnail;
        final PhotoItem item;

        FocusState(ImageView view, int leftMargin, int topMargin, int width, int height, float rotation, float translationX, float translationY, int childIndex, Bitmap thumbnail, PhotoItem item) {
            this.view = view;
            this.leftMargin = leftMargin;
            this.topMargin = topMargin;
            this.width = width;
            this.height = height;
            this.rotation = rotation;
            this.translationX = translationX;
            this.translationY = translationY;
            this.childIndex = childIndex;
            this.thumbnail = thumbnail;
            this.item = item;
        }
    }
}
