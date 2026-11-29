package com.aya.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** Android kurulum oturumunun sonucunu alır; onay ekranı gerekiyorsa açar. */
public final class UpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                try { c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (RuntimeException e) { Updater.installFailed(); }
            }
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            Updater.installFailed();
        }
        // Başarılıysa uygulama yeni sürümle yeniden başlatılır; yapılacak bir şey yok.
    }
}
