package de.danoeh.antennapod.update;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.View;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.UpdateAvailability;

import de.danoeh.antennapod.R;

public class UpdateCheck {
    private UpdateCheck() {
    }

    public static void check(Activity activity) {
        if (!installedFromPlay(activity)) {
            return;
        }
        AppUpdateManagerFactory.create(activity).getAppUpdateInfo().addOnSuccessListener(info -> {
            if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE
                    || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            View anchor = activity.findViewById(R.id.main_content_view);
            if (anchor == null) {
                anchor = activity.findViewById(android.R.id.content);
            }
            Snackbar.make(anchor, R.string.update_available, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.update_install, v -> openStore(activity))
                    .show();
        });
    }

    private static void openStore(Activity activity) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + activity.getPackageName())));
        } catch (Exception e) {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + activity.getPackageName())));
        }
    }

    private static boolean installedFromPlay(Context context) {
        try {
            String installer;
            if (Build.VERSION.SDK_INT >= 30) {
                installer = context.getPackageManager()
                        .getInstallSourceInfo(context.getPackageName()).getInstallingPackageName();
            } else {
                installer = context.getPackageManager().getInstallerPackageName(context.getPackageName());
            }
            return "com.android.vending".equals(installer);
        } catch (Exception e) {
            return false;
        }
    }
}
