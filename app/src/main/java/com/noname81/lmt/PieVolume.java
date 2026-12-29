package com.noname81.lmt;

import android.content.Context;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

/**
 * The volume dial's value, drawn and driven by {@link PieDial}: with the dial on in Settings →
 * Dials it is always there around the pie, and the finger's angle sets the media volume in the
 * stream's own steps. Needs no permission. The knob is Material Icons' speaker, which loses waves
 * as the volume goes down, in blue.
 */
class PieVolume implements PieDial.Source {
    private static final String TAG = "LMT::PieVolume";
    private static final int STREAM = AudioManager.STREAM_MUSIC;
    private static final String VOLUME_OFF = "";
    private static final String VOLUME_DOWN = "";
    private static final String VOLUME_UP = "";
    static final int BLUE = 0xFF42A5F5;

    private final Context mContext;
    private final AudioManager mAudio;
    private Typeface mTypeface;
    private int mWritten = -1;

    PieVolume(Context context) {
        this.mContext = context;
        this.mAudio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        try {
            this.mTypeface = MaterialIcons.typeface(context);
        } catch (RuntimeException e) {
            Log.w(TAG, "No icon font", e);
        }
    }

    @Override
    public boolean available() {
        return this.mAudio != null;
    }

    private int min() {
        return Build.VERSION.SDK_INT >= 28 ? this.mAudio.getStreamMinVolume(STREAM) : 0;
    }

    private int max() {
        return Math.max(min() + 1, this.mAudio.getStreamMaxVolume(STREAM));
    }

    /** The stream step for a fraction. */
    private int step(float fraction) {
        int min = min();
        return min + Math.round(fraction * (max() - min));
    }

    @Override
    public float read() {
        if (this.mAudio == null) {
            return 0.5f;
        }
        int value = this.mAudio.getStreamVolume(STREAM);
        this.mWritten = value;
        int min = min();
        return Math.max(0f, Math.min(1f, (value - min) / (float) (max() - min)));
    }

    @Override
    public void write(float fraction) {
        int value = step(fraction);
        if (value == this.mWritten) {
            return;
        }
        this.mAudio.setStreamVolume(STREAM, value, 0);
        this.mWritten = value;
    }

    @Override
    public String label(float fraction) {
        if (this.mAudio == null) {
            return Math.round(fraction * 100) + "%";
        }
        int min = min();
        return Math.round((step(fraction) - min) * 100f / (max() - min)) + "%";
    }

    @Override
    public Typeface typeface() {
        return this.mTypeface;
    }

    @Override
    public String glyph(float fraction) {
        if (this.mAudio != null && step(fraction) <= min()) {
            return VOLUME_OFF;
        }
        return fraction < 0.5f ? VOLUME_DOWN : VOLUME_UP;
    }

    @Override
    public int color() {
        return BLUE;
    }
}
