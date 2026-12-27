package de.prfctbaum.parkkino;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Zeigt im Auto den Handybildschirm, solange Android Auto die App freigibt. */
final class MirrorView extends FrameLayout implements SurfaceHolder.Callback {
    private final SurfaceView picture;
    private final TextView hint;
    private boolean running;
    /** Nur die Ansicht, die gerade zeichnet, darf das Bild abschalten (nicht die auf dem Handy). */
    private boolean drawing;

    MirrorView(Activity activity) {
        super(activity);
        setBackgroundColor(Color.BLACK);
        picture = new SurfaceView(activity);
        picture.setVisibility(INVISIBLE);
        picture.getHolder().addCallback(this);
        addView(picture);

        hint = new TextView(activity);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(18);
        hint.setGravity(Gravity.CENTER);
        hint.setText(R.string.mirror_waiting);
        hint.setOnClickListener(v -> MirrorConsentActivity.open(activity));
        addView(hint);
    }

    /** Beginnt oder stoppt das Zeichnen. Gestoppt bekommt das Auto sofort kein Bild mehr. */
    void setRunning(boolean value) {
        running = value;
        refresh();
    }

    void refresh() {
        boolean active = MirrorService.isActive();
        picture.setVisibility(running && active ? VISIBLE : INVISIBLE);
        hint.setVisibility(active ? View.GONE : VISIBLE);
        draw();
    }

    private void draw() {
        SurfaceHolder holder = picture.getHolder();
        Rect size = holder.getSurfaceFrame();
        if (running && holder.getSurface().isValid() && !size.isEmpty()) {
            drawing = true;
            MirrorService.show(holder.getSurface(), size.width(), size.height(),
                getResources().getDisplayMetrics().densityDpi);
        } else {
            stopDrawing();
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {}

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        draw();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        stopDrawing();
    }

    private void stopDrawing() {
        if (drawing) MirrorService.hide();
        drawing = false;
    }
}
