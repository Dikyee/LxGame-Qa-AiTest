package com.lxgameqa.testing;

import android.app.Activity;
import android.os.Build;
import android.view.Display;

/** Test-game helper. Pass the actual game Activity; bridge the returned text using your engine's own bridge. */
public final class LxGameQABinding {
    private LxGameQABinding() {}

    @SuppressWarnings("deprecation")
    public static String current(Activity activity) {
        if (activity == null || activity.isFinishing()) return "unbound";
        Display display = Build.VERSION.SDK_INT >= 30
            ? activity.getDisplay() : activity.getWindowManager().getDefaultDisplay();
        if (display == null || activity.getTaskId() < 0) return "unbound";
        return activity.getPackageName() + "|" + display.getDisplayId() + "|" + activity.getTaskId();
    }
}
