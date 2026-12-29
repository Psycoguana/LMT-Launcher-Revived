package com.noname81.lmt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dials screen's preview: a pie on the right edge, at the user's radii, with the dials that are
 * on as rings around it in their order, drawn by {@link PieDial} in its grabbed look (without the
 * value pill) at the current brightness and volume. Scaled down to fit, on a dimmed checkerboard
 * like the status info preview.
 */
public class DialsPreviewView extends View {
    private final Paint mChecker = new Paint();
    private final Paint mDim = new Paint();
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();
    private final float mInnerPx;
    private final float mRingPx;
    private final float mDensity;
    private final PieDial mBrightness;
    private final PieDial mVolume;
    private final Point mCenter = new Point(0, 0);
    private final List<PieDial> mShown = new ArrayList<>();

    public DialsPreviewView(Context context) {
        this(context, null);
    }

    public DialsPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.mDensity = context.getResources().getDisplayMetrics().density;
        SettingsValues settings = SettingsValues.getInstance(context);
        this.mInnerPx = settings.loadPieInnerRadius() * this.mDensity;
        this.mRingPx = settings.loadPieOuterRadius() * this.mDensity;
        this.mChecker.setShader(ColorPreview.checkerboard(this.mDensity));
        this.mDim.setColor(Color.argb(110, 0, 0, 0));
        this.mRing.setColor(0x55FFFFFF);
        this.mRing.setStyle(Paint.Style.STROKE);
        this.mHint.setColor(Color.WHITE);
        this.mHint.setTextAlign(Paint.Align.CENTER);
        this.mHint.setTextSize(14 * context.getResources().getDisplayMetrics().scaledDensity);
        this.mBrightness = new PieDial(this, context, new PieBrightness(context));
        this.mVolume = new PieDial(this, context, new PieVolume(context));
        refresh();
    }

    /** Re-reads which dials are on, their order and the current values. */
    void refresh() {
        SettingsValues settings = SettingsValues.getInstance(getContext());
        this.mShown.clear();
        for (String name : settings.loadPieDialOrder()) {
            if (settings.isPieDialOn(name)) {
                PieDial dial =
                        SettingsValuesBase.DIAL_VOLUME.equals(name)
                                ? this.mVolume
                                : this.mBrightness;
                this.mShown.add(dial);
            }
        }
        int rim = (int) (this.mInnerPx + this.mRingPx);
        for (int i = 0; i < this.mShown.size(); i++) {
            PieDial dial = this.mShown.get(i);
            dial.place(
                    this.mCenter,
                    (int) this.mInnerPx,
                    rim,
                    PieDials.ringRadius(rim, i, this.mDensity),
                    0,
                    false,
                    false,
                    false);
            dial.setFraction(dial.getSource().read());
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float corner = 16 * this.mDensity;
        this.mClip.reset();
        this.mClip.addRoundRect(0, 0, width, height, corner, corner, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(this.mClip);
        canvas.drawPaint(this.mChecker);
        canvas.drawPaint(this.mDim);

        if (this.mShown.isEmpty()) {
            canvas.drawText(
                    "No dials", width / 2, height / 2 + this.mHint.getTextSize() / 3, this.mHint);
        }

        // The pie's center near the right edge; the outer ring and its knob fit the height.
        float rim = this.mInnerPx + this.mRingPx;
        int rings = Math.max(1, this.mShown.size());
        float extent = PieDials.ringRadius(rim, rings - 1, this.mDensity) + 20 * this.mDensity;
        float scale = Math.min(1f, (height / 2 - height / 20) / extent);
        // Inset from the edge by half a knob, so a knob at either end of its ring shows whole.
        canvas.translate(width - 20 * this.mDensity * scale, height / 2);
        canvas.scale(scale, scale);
        this.mRing.setStrokeWidth(this.mRingPx);
        canvas.drawCircle(0, 0, this.mInnerPx + this.mRingPx / 2, this.mRing);
        for (PieDial dial : this.mShown) {
            dial.drawActive(canvas, false);
        }
        canvas.restore();
    }
}
