package de.prfctbaum.parkkino;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.widget.Toast;

/** Holt auf dem Handydisplay die Zustimmung des Systems zur Bildschirmaufnahme ein. */
public final class MirrorConsentActivity extends Activity {

    /** Fragt immer auf dem Handy, auch wenn die Anfrage aus dem Auto kommt. */
    static void open(Activity from) {
        from.startActivity(
            new Intent(from, MirrorConsentActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        startActivityForResult(Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            : manager.createScreenCaptureIntent(), 0);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result == RESULT_OK && data != null) {
            MirrorService.start(this, data);
            Toast.makeText(this, R.string.mirror_started, Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
