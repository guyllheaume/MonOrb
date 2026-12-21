package com.vincent.cameraring;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.accessibility.AccessibilityEvent;

/**
 * Hosts the whole ring (visual, touch zones, panel) in accessibility
 * windows: no overlay permission, no foreground service, no notifications.
 * Does not read screen content: canRetrieveWindowContent=false.
 */
public class RingAccessibilityService extends AccessibilityService {
    public static volatile boolean active = false;
    private RingController controller;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        L.init(this);
        active = true;
        // Android can reconnect the service without onUnbind (app
        // update, system crash): stop any previous controller first
        // so overlays and tickers never run in double
        // (audit 2026-12-17).
        if (controller != null) controller.stop();
        controller = new RingController(this);
        controller.start();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (controller != null) controller.onAccessibilityEvent(event, getWindows());
    }
    @Override public void onInterrupt() {}

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (controller != null) controller.onConfigurationChanged(newConfig);
    }

    @Override
    public void onDestroy() {
        // Safety net if Android tears the service down without
        // onUnbind: no ticker, callback or overlay may survive.
        active = false;
        if (controller != null) controller.stop();
        controller = null;
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        active = false;
        if (controller != null) controller.stop();
        controller = null;
        return super.onUnbind(intent);
    }
}
