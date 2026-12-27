package de.prfctbaum.parkkino;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Surface;

/**
 * Nimmt den Handybildschirm auf und zeichnet ihn in die Fläche, die {@link MirrorView} im Auto
 * bereitstellt. Ohne diese Fläche (z. B. solange Android Auto sperrt) wird nichts gezeichnet, die
 * Freigabe bleibt aber bestehen. Alle Methoden laufen auf dem Hauptthread.
 */
public final class MirrorService extends Service {
    private static final String EXTRA_CONSENT = "consent";
    private static final String ACTION_STOP = "de.prfctbaum.parkkino.STOP_MIRROR";
    private static final String CHANNEL = "mirror";
    private static final int NOTIFICATION_ID = 1;

    private static MirrorService active;
    private static Runnable listener;
    private static Surface target;
    private static int width = 1280;
    private static int height = 720;
    private static int densityDpi = 160;

    private MediaProjection projection;
    private VirtualDisplay display;
    private PowerManager.WakeLock phoneOn;

    static boolean isActive() {
        return active != null && active.display != null;
    }

    /** Wird bei Beginn und Ende der Spiegelung aufgerufen. */
    static void setListener(Runnable value) {
        listener = value;
    }

    static void removeListener(Runnable value) {
        if (listener == value) listener = null;
    }

    static void start(Context context, Intent consent) {
        context.startForegroundService(
            new Intent(context, MirrorService.class).putExtra(EXTRA_CONSENT, consent));
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, MirrorService.class));
    }

    static void show(Surface surface, int surfaceWidth, int surfaceHeight, int surfaceDensityDpi) {
        target = surface;
        width = surfaceWidth;
        height = surfaceHeight;
        densityDpi = surfaceDensityDpi;
        if (isActive()) active.draw();
    }

    static void hide() {
        target = null;
        if (isActive()) active.draw();
    }

    private void draw() {
        display.resize(width, height, densityDpi);
        display.setSurface(target);
        keepPhoneOn(target != null);
    }

    /** Ginge das Handy aus, würde es sich sperren und die Spiegelung beenden. Dimmen ist erlaubt. */
    @SuppressLint("WakelockTimeout")
    @SuppressWarnings("deprecation")
    private void keepPhoneOn(boolean on) {
        if (phoneOn == null) {
            phoneOn = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "parkkino:mirror");
            phoneOn.setReferenceCounted(false);
        }
        if (on) phoneOn.acquire();
        else phoneOn.release();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        release();

        MediaProjection started = getSystemService(MediaProjectionManager.class)
            .getMediaProjection(Activity.RESULT_OK, intent.getParcelableExtra(EXTRA_CONSENT));
        started.registerCallback(new MediaProjection.Callback() {
            /** Auch das System beendet die Freigabe, etwa beim Sperren des Handys. */
            @Override
            public void onStop() {
                if (projection == started) stopSelf();
            }
        }, new Handler(Looper.getMainLooper()));
        projection = started;
        display = started.createVirtualDisplay("Parkkino", width, height, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, target, null, null);
        keepPhoneOn(target != null);
        active = this;
        notifyListener();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        release();
        active = null;
        notifyListener();
        super.onDestroy();
    }

    private void release() {
        keepPhoneOn(false);
        if (display != null) display.release();
        display = null;
        MediaProjection old = projection;
        projection = null;
        if (old != null) old.stop();
    }

    private static void notifyListener() {
        if (listener != null) listener.run();
    }

    private Notification notification() {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
            CHANNEL, getString(R.string.mirror), NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
            new Intent(this, MirrorService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mirror)
            .setContentTitle(getString(R.string.mirror_running))
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, getString(R.string.mirror_stop), stop).build())
            .build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
