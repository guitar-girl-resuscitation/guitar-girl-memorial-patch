package org.guitargirlresuscitation.memorial;

import android.content.pm.PackageInfo;
import android.os.Build;

/** Shared by the launcher and update checks, including pre-P devices. */
final class PackageVersion {
    private PackageVersion() {}

    @SuppressWarnings("deprecation")
    static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
}
