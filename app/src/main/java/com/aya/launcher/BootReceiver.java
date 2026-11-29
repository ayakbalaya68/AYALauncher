package com.aya.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** Optional startup shortcut; only runs when explicitly enabled in launcher settings. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        android.content.SharedPreferences prefs =
                context.getSharedPreferences("aya_launcher", Context.MODE_PRIVATE);
        if (prefs.getInt("boot_auto", 0) == 0) return;
        boolean wait = prefs.getInt("boot_wait", 0) != 0;
        int ix = Math.max(0, Math.min(3, prefs.getInt("boot_delay", 0)));
        long delay = wait ? new long[]{0L, 5000L, 10000L, 30000L}[ix] : 0L;
        PendingResult pending = goAsync();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                String selectedPackage = prefs.getString("boot_app", "");
                Intent launch = selectedPackage.isEmpty()
                        ? new Intent(context, Launcher.class)
                        : context.getPackageManager().getLaunchIntentForPackage(selectedPackage);
                if (launch == null) launch = new Intent(context, Launcher.class);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(launch);
            } catch (Throwable ignored) {
            } finally {
                pending.finish();
            }
        }, delay);
    }
}
