package com.sstpnk.wclock.util;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Single place that decides which photo permission to ask for and how to describe a denial.
 *
 * The photo activities used to repeat the same version check inline and ignored the result,
 * so a denied permission silently produced an empty wall with no explanation.
 */
public final class PhotoPermissions {
    private PhotoPermissions() {
    }

    public static String requiredPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    public static boolean isRuntimePermissionNeeded() {
        return Build.VERSION.SDK_INT >= 23;
    }

    public static boolean isGranted(Activity activity) {
        if (!isRuntimePermissionNeeded()) {
            return true;
        }
        return activity.checkSelfPermission(requiredPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * True when the user refused and Android will not show the system dialog again, which is
     * the case where the app must explain that the permission has to be granted in settings.
     */
    public static boolean isBlocked(Activity activity) {
        return isRuntimePermissionNeeded()
                && !isGranted(activity)
                && !activity.shouldShowRequestPermissionRationale(requiredPermission());
    }

    public static String deniedHint() {
        return "Нет доступа к фото. Разрешите доступ в настройках Android";
    }
}
