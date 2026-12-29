package com.noname81.lmt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.PointF;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The dials around the pie (Settings → Dials): brightness and volume, each a {@link PieDial}. The
 * ones switched on are always there as concentric rings just outside the pie, closest first in the
 * order set on the Dials screen. A grabbed dial is drawn alone, so its value pill doesn't land on
 * another ring. The Brightness slice arms the brightness dial whether it's on or not; it then takes
 * its ring, or the first one. While a pie folder is open its ring takes the dials' place, so the
 * resting ones are gone until it closes ({@link #setResting}).
 */
class PieDials implements PieMenu.PieView {
    /** From the pie's rim to the first ring, and between rings. */
    private static final int GAP_DP = 22;

    static final int SPACING_DP = 36;

    /** How far from its ring a resting finger still grabs a dial, at most. */
    private static final int GRAB_BAND_DP = 26;

    private final SettingsValues mSettings;
    private final float mDensity;
    private final PieDial mBrightness;
    private final PieDial mVolume;

    /** Laid out in ring order, closest first: the dials switched on, else none. */
    private final List<PieDial> mRings = new ArrayList<>();

    /** False while a folder's ring is where the resting dials would be. */
    private boolean mResting = true;

    PieDials(View host, Context context) {
        this.mSettings = SettingsValues.getInstance(context);
        this.mDensity = context.getResources().getDisplayMetrics().density;
        this.mBrightness = new PieDial(host, context, new PieBrightness(context));
        this.mVolume = new PieDial(host, context, new PieVolume(context));
    }

    /** The ring radius of the {@code index}th dial for a pie whose rim is at {@code rim}. */
    static float ringRadius(float rim, int index, float density) {
        return rim + (GAP_DP + index * SPACING_DP) * density;
    }

    private PieDial dial(String name) {
        return SettingsValuesBase.DIAL_VOLUME.equals(name) ? this.mVolume : this.mBrightness;
    }

    /** Not used: the brightness dial arms with {@link #armBrightness}, which knows the slice. */
    @Override
    public void activate() {}

    /** The Brightness slice is hovered: its dial takes over once the finger leaves through it. */
    void armBrightness(PieItem slice) {
        this.mBrightness.arm(slice);
    }

    @Override
    public void layout(
            boolean visible,
            Point center,
            int radius,
            int radiusInc,
            int levels,
            boolean onTheLeft,
            boolean onTheBottom,
            boolean onTheRight) {
        int rim = radius + radiusInc * levels;
        float band = Math.min(GRAB_BAND_DP, SPACING_DP / 2f) * this.mDensity;
        this.mRings.clear();
        this.mResting = true;
        for (String name : this.mSettings.loadPieDialOrder()) {
            PieDial dial = dial(name);
            if (visible && this.mSettings.isPieDialOn(name) && dial.getSource().available()) {
                this.mRings.add(dial);
            }
        }
        for (String name : SettingsValuesBase.DIALS) {
            PieDial dial = dial(name);
            int index = Math.max(0, this.mRings.indexOf(dial));
            dial.place(
                    center,
                    radius,
                    rim,
                    ringRadius(rim, index, this.mDensity),
                    band,
                    this.mRings.contains(dial),
                    onTheLeft,
                    onTheBottom);
        }
    }

    /** Shows the resting dials, or takes them away so they are neither drawn nor grabbed. */
    void setResting(boolean resting) {
        this.mResting = resting;
        for (PieDial dial : new PieDial[] {this.mBrightness, this.mVolume}) {
            dial.setAlways(resting && this.mRings.contains(dial));
        }
    }

    private PieDial active() {
        if (this.mBrightness.isActive()) {
            return this.mBrightness;
        }
        return this.mVolume.isActive() ? this.mVolume : null;
    }

    @Override
    public boolean onTouchEvent(
            int action, float x, float y, float deltaX, float deltaY, PointF polar) {
        PieDial active = active();
        if (active != null) {
            return active.onTouchEvent(action, polar);
        }
        boolean taken = false;
        for (PieDial dial : new PieDial[] {this.mBrightness, this.mVolume}) {
            taken |= dial.onTouchEvent(action, polar);
        }
        return taken;
    }

    @Override
    public boolean drawBackground(Canvas canvas) {
        return false;
    }

    @Override
    public boolean drawForeground(Canvas canvas) {
        PieDial active = active();
        if (active != null) {
            active.drawActive(canvas, true);
            return false;
        }
        if (!this.mResting) {
            return false;
        }
        for (PieDial dial : this.mRings) {
            dial.drawResting(canvas);
        }
        return false;
    }

    @Override
    public void onShrink() {
        this.mBrightness.onShrink();
        this.mVolume.onShrink();
    }
}
