package com.google.android.wearable.compat;

import android.app.Activity;
import android.os.Bundle;

/** Stands in for the always-on screen library that is built into watches, so tests can run without one. */
public class WearableActivityController {
    public WearableActivityController(String tag, Activity activity, AmbientCallback callback) {}

    public void onCreate() {}
    public void onResume() {}
    public void onPause() {}
    public void onStop() {}
    public void onDestroy() {}
    public final void setAmbientEnabled() {}
    public final void setAutoResumeEnabled(boolean enabled) {}
    public final void setAmbientOffloadEnabled(boolean enabled) {}
    public final boolean isAmbient() { return false; }

    public abstract static class AmbientCallback {
        public void onEnterAmbient(Bundle details) {}
        public void onUpdateAmbient() {}
        public void onExitAmbient() {}
        public void onInvalidateAmbientOffload() {}
    }
}
