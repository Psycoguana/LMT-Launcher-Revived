package com.noname81.lmt;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

/**
 * The brightness dial's value (ROADMAP 1.17, asked for on XDA), drawn and driven by {@link
 * PieDial}: the Brightness slice arms it, and with the dial on in Settings → Dials it is always
 * there around the pie. The finger's angle sets the screen brightness live.
 *
 * <p>Writes {@link Settings.System#SCREEN_BRIGHTNESS} (switching adaptive brightness off), so it
 * needs the "Modify system settings" permission; without it the slice asks for it when released.
 */
class PieBrightness implements PieDial.Source {
    private static final String TAG = "LMT::PieBrightness";

    /** Settings value range; 0 would turn some panels off. */
    private static final int MIN = 1;

    private static final int MAX = 255;

    /** Brightness feels linear on a gamma curve, like the system slider. */
    private static final double GAMMA = 2.2;

    /**
     * The knob: Material Icons Round's brightness_high in sun gold. Only that glyph is bundled
     * (assets/MaterialIconsRound-Brightness.otf, subset of the Apache 2.0 font).
     */
    private static final String SUN = "";

    static final int SUN_GOLD = 0xFFFFC107;

    private final Context mContext;
    private Typeface mTypeface;
    private int mWritten = -1;

    PieBrightness(Context context) {
        this.mContext = context;
        try {
            this.mTypeface =
                    Typeface.createFromAsset(
                            context.getAssets(), "MaterialIconsRound-Brightness.otf");
        } catch (RuntimeException e) {
            Log.w(TAG, "No brightness icon font", e);
        }
    }

    /** Tapping the slice: adaptive brightness on or off. */
    static void toggleAdaptive(Context context) {
        ContentResolver resolver = context.getContentResolver();
        int mode =
                Settings.System.getInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        boolean adaptive = mode != Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        try {
            Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    adaptive
                            ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                            : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Toast.makeText(
                            context,
                            adaptive ? "Adaptive brightness on" : "Adaptive brightness off",
                            Toast.LENGTH_SHORT)
                    .show();
        } catch (RuntimeException e) {
            Log.w(TAG, "Adaptive brightness write refused", e);
        }
    }

    static boolean canWrite(Context context) {
        return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(context);
    }

    @Override
    public boolean available() {
        return canWrite(this.mContext);
    }

    @Override
    public float read() {
        try {
            int value =
                    Settings.System.getInt(
                            this.mContext.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
            this.mWritten = value;
            return (float) Math.pow(Math.max(0, value - MIN) / (double) (MAX - MIN), 1 / GAMMA);
        } catch (Settings.SettingNotFoundException e) {
            this.mWritten = -1;
            return 0.5f;
        }
    }

    @Override
    public void write(float fraction) {
        int value = MIN + (int) Math.round((MAX - MIN) * Math.pow(fraction, GAMMA));
        if (value == this.mWritten) {
            return;
        }
        ContentResolver resolver = this.mContext.getContentResolver();
        Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, value);
        this.mWritten = value;
    }

    @Override
    public String label(float fraction) {
        return Math.round(fraction * 100) + "%";
    }

    @Override
    public Typeface typeface() {
        return this.mTypeface;
    }

    @Override
    public String glyph(float fraction) {
        return SUN;
    }

    @Override
    public int color() {
        return SUN_GOLD;
    }
}
