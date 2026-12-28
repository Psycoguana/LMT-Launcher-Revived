package com.noname81.lmt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * One dial around the pie (ROADMAP 1.17 brightness dial, generalized for the volume dial): a half
 * ring just outside the pie whose angle sets a value, read and written by its {@link Source}. Up is
 * more for a pie on a side, right is more for a pie at the bottom. {@link PieDials} stacks the
 * dials as concentric rings, in the order set on the Dials screen.
 *
 * <p>A dial takes the finger two ways: its slice armed it ({@link #arm}) and the finger left the
 * pie through that slice, or the dial is always there ({@code always} in {@link #place}) and the
 * finger rested on its ring for a moment. Lifting keeps the value and fires nothing; sliding back
 * into the pie's centre hands the touch back to the pie.
 */
class PieDial {
    private static final String TAG = "LMT::PieDial";

    /** What a dial sets. */
    interface Source {
        /** Whether the dial can work now (a permission it needs). */
        boolean available();

        /** The current value as a fraction, 0 least and 1 most. Also resets {@link #write}. */
        float read();

        /** Sets the value for a fraction; repeats of the same step write nothing. */
        void write(float fraction);

        /** The value shown on the dial's pill, like "40%". */
        String label(float fraction);

        /** The knob's icon font and its glyph for a fraction. */
        Typeface typeface();

        String glyph(float fraction);

        /** The knob's and the grabbed dial's fill color. */
        int color();
    }

    private final Source mSource;
    private final View mHost;
    private final SettingsValues mSettings;
    private final Runnable mGrab = this::grab;

    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKnob = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The knob: the source's glyph in its color, or a dot without its font. */
    private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Erasers for the gap around the knob: its outline widened, and its center filled. */
    private final Paint mIconGap = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint mIconGapFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * The grabbed dial's own look: a grey track with a thin dark rim and the source's color as
     * fill, no shadows, and the value on a dark pill, so it reads on white apps too. The resting
     * dial keeps the white look.
     */
    private final Paint mActiveTrack = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint mActiveFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPillText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mPillBox = new RectF();
    private final Path mPath = new Path();
    private final float mStroke;
    private final boolean mHasIcon;

    private Point mCenter;
    private int mRadius;
    private int mRimRadius;
    private float mDialRadius;
    private float mGrabBand;
    private boolean mOnTheLeft;
    private boolean mOnTheBottom;

    /** Always there (enabled and available), and whether its grab is pending. */
    private boolean mAlways;

    private boolean mGrabPending;

    /** The slice was hovered; the finger takes over once it leaves the pie within its angles. */
    private boolean mArmed;

    private float mSliceStart;
    private float mSliceSweep;

    private boolean mActive;
    private float mFraction;

    PieDial(View host, Context context, Source source) {
        this.mSource = source;
        this.mHost = host;
        this.mSettings = SettingsValues.getInstance(context);
        float density = context.getResources().getDisplayMetrics().density;
        this.mStroke = 10 * density;
        int color = source.color();
        this.mTrack.setStyle(Paint.Style.STROKE);
        this.mTrack.setStrokeCap(Paint.Cap.ROUND);
        this.mTrack.setStrokeWidth(this.mStroke);
        // White on a dark track reads on light and dark wallpapers alike.
        this.mTrack.setColor(Color.argb(55, 0, 0, 0));
        this.mFill.setStyle(Paint.Style.STROKE);
        this.mFill.setStrokeCap(Paint.Cap.ROUND);
        this.mFill.setStrokeWidth(this.mStroke);
        this.mFill.setColor(Color.argb(110, 255, 255, 255));
        this.mFill.setShadowLayer(2 * density, 0, 0, Color.argb(120, 0, 0, 0));
        this.mKnob.setColor(color);
        Typeface typeface = source.typeface();
        this.mHasIcon = typeface != null;
        if (this.mHasIcon) {
            this.mIcon.setTypeface(typeface);
        }
        this.mIcon.setColor(color);
        this.mIcon.setTextAlign(Paint.Align.CENTER);
        this.mIcon.setTextSize(this.mStroke * 3.2f);
        this.mIcon.setShadowLayer(3 * density, 0, 0, Color.argb(170, 0, 0, 0));
        PorterDuffXfermode clear = new PorterDuffXfermode(PorterDuff.Mode.CLEAR);
        this.mIconGap.setTypeface(typeface);
        this.mIconGap.setTextAlign(Paint.Align.CENTER);
        this.mIconGap.setTextSize(this.mIcon.getTextSize());
        this.mIconGap.setStyle(Paint.Style.FILL_AND_STROKE);
        this.mIconGap.setStrokeJoin(Paint.Join.ROUND);
        this.mIconGap.setStrokeWidth(6 * density);
        this.mIconGap.setXfermode(clear);
        this.mIconGapFill.setXfermode(clear);
        this.mActiveTrack.setStyle(Paint.Style.STROKE);
        this.mActiveTrack.setStrokeCap(Paint.Cap.ROUND);
        this.mActiveTrack.setStrokeWidth(this.mStroke);
        this.mActiveTrack.setColor(Color.argb(150, 128, 128, 128));
        this.mActiveFill.setStyle(Paint.Style.STROKE);
        this.mActiveFill.setStrokeCap(Paint.Cap.ROUND);
        this.mActiveFill.setStrokeWidth(this.mStroke);
        this.mActiveFill.setColor(color);
        this.mEdge.setStyle(Paint.Style.STROKE);
        this.mEdge.setStrokeCap(Paint.Cap.ROUND);
        this.mEdge.setStrokeWidth(this.mStroke + 3 * density);
        this.mEdge.setColor(Color.argb(90, 0, 0, 0));
        this.mPill.setColor(Color.argb(170, 0, 0, 0));
        this.mPillText.setColor(Color.WHITE);
        this.mPillText.setTextAlign(Paint.Align.CENTER);
        this.mPillText.setTextSize(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP,
                        14,
                        context.getResources().getDisplayMetrics()));
    }

    Source getSource() {
        return this.mSource;
    }

    /**
     * Places the dial for a pie opening (or closing): its ring at {@code dialRadius} around the
     * center, grabbed within {@code grabBand} of it. Disarms it.
     */
    void place(
            Point center,
            int radius,
            int rimRadius,
            float dialRadius,
            float grabBand,
            boolean always,
            boolean onTheLeft,
            boolean onTheBottom) {
        this.mCenter = center;
        this.mRadius = radius;
        this.mRimRadius = rimRadius;
        this.mDialRadius = dialRadius;
        this.mGrabBand = grabBand;
        this.mOnTheLeft = onTheLeft;
        this.mOnTheBottom = onTheBottom;
        cancelGrab();
        this.mArmed = false;
        this.mActive = false;
        this.mAlways = always && this.mSource.available();
        if (this.mAlways) {
            this.mFraction = this.mSource.read();
        }
    }

    /** Its slice is hovered: take over once the finger leaves the pie through it. */
    void arm(PieItem slice) {
        if (!this.mSource.available()) {
            return;
        }
        this.mArmed = true;
        this.mSliceStart = slice.getStartAngle();
        this.mSliceSweep = slice.getSweep();
    }

    /**
     * Whether the dial is there to grab, until the next {@link #place}. Taking it away also drops a
     * pending grab and disarms it.
     */
    void setAlways(boolean always) {
        this.mAlways = always;
        if (!always) {
            cancelGrab();
            this.mArmed = false;
        }
    }

    boolean isActive() {
        return this.mActive;
    }

    boolean isAlways() {
        return this.mAlways;
    }

    /** Resting on the always-there dial long enough grabs it. */
    private void grab() {
        this.mGrabPending = false;
        if (!this.mAlways || this.mActive) {
            return;
        }
        this.mActive = true;
        this.mFraction = this.mSource.read();
        this.mHost.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        this.mHost.invalidate();
    }

    private void cancelGrab() {
        if (this.mGrabPending) {
            this.mHost.removeCallbacks(this.mGrab);
            this.mGrabPending = false;
        }
    }

    /** True while the dial has the finger: the pie must not act on it. */
    boolean onTouchEvent(int action, PointF polar) {
        if (!this.mActive && this.mAlways && action == 2) {
            // Before the pie's own long press (which would fire the slice under the finger).
            boolean onDial =
                    polar.y > this.mRimRadius
                            && Math.abs(polar.y - this.mDialRadius) < this.mGrabBand;
            if (onDial && !this.mGrabPending) {
                this.mGrabPending = true;
                this.mHost.postDelayed(this.mGrab, this.mSettings.loadPieLongpress() * 4L / 5);
            } else if (!onDial) {
                cancelGrab();
            }
        }
        if (!this.mActive) {
            if (!this.mArmed || action != 2) {
                return false;
            }
            boolean onSlice =
                    polar.x > this.mSliceStart && polar.x < this.mSliceStart + this.mSliceSweep;
            if (!onSlice) {
                // Moved on to another slice without leaving the pie.
                this.mArmed = false;
                return false;
            }
            if (polar.y <= this.mRimRadius) {
                return false;
            }
            this.mActive = true;
            this.mFraction = this.mSource.read();
        }
        if (polar.y < this.mRadius) {
            // Back in the centre: the pie takes the touch again.
            this.mActive = false;
            this.mArmed = false;
            return false;
        }
        this.mFraction = fractionAt(polar.x);
        try {
            this.mSource.write(this.mFraction);
        } catch (RuntimeException e) {
            Log.w(TAG, "Write refused", e);
            this.mActive = false;
            this.mArmed = false;
        }
        return true;
    }

    /** Resting: a faint ring showing the level, to grab by holding on it. */
    void drawResting(Canvas canvas) {
        if (this.mCenter == null) {
            return;
        }
        arc(canvas, this.mDialRadius, 0f, 1f, this.mTrack);
        arc(canvas, this.mDialRadius, 0f, this.mFraction, this.mFill);
    }

    /** Grabbed: the full look, with the value on a pill unless {@code label} is false. */
    void drawActive(Canvas canvas, boolean label) {
        if (this.mCenter == null) {
            return;
        }
        float r = this.mDialRadius;
        PointF knob = point(r, angleOf(this.mFraction));
        String glyph = this.mSource.glyph(this.mFraction);
        // The dial goes on a layer so a gap following the knob's outline can be cut out of it:
        // no fill shows under or through the icon.
        int layer = canvas.saveLayer(null, null);
        arc(canvas, r, 0f, 1f, this.mEdge);
        arc(canvas, r, 0f, 1f, this.mActiveTrack);
        arc(canvas, r, 0f, this.mFraction, this.mActiveFill);
        if (this.mHasIcon) {
            canvas.drawText(glyph, knob.x, baseline(knob.y), this.mIconGap);
            canvas.drawCircle(knob.x, knob.y, this.mIcon.getTextSize() * 0.3f, this.mIconGapFill);
        }
        canvas.restoreToCount(layer);
        if (this.mHasIcon) {
            canvas.drawText(glyph, knob.x, baseline(knob.y), this.mIcon);
        } else {
            canvas.drawCircle(knob.x, knob.y, this.mStroke * 0.9f, this.mKnob);
        }
        if (!label) {
            return;
        }
        // The value sits just outside the knob, away from the finger.
        PointF at = point(r + this.mStroke * 3.8f, angleOf(this.mFraction));
        String text = this.mSource.label(this.mFraction);
        float halfWidth = this.mPillText.measureText(text) / 2 + this.mStroke * 0.8f;
        float halfHeight = this.mPillText.getTextSize() * 0.75f;
        this.mPillBox.set(at.x - halfWidth, at.y - halfHeight, at.x + halfWidth, at.y + halfHeight);
        canvas.drawRoundRect(this.mPillBox, halfHeight, halfHeight, this.mPill);
        canvas.drawText(text, at.x, at.y + this.mPillText.getTextSize() / 3, this.mPillText);
    }

    /** For a preview: show this fraction without reading the source. */
    void setFraction(float fraction) {
        this.mFraction = fraction;
    }

    void onShrink() {
        cancelGrab();
        this.mArmed = false;
        this.mActive = false;
    }

    private float baseline(float y) {
        Paint.FontMetrics metrics = this.mIcon.getFontMetrics();
        return y - (metrics.ascent + metrics.descent) / 2;
    }

    /** The dial's fraction (0 least, 1 most) for a polar angle from PieMenu.getPolar. */
    private float fractionAt(float angle) {
        double f = this.mOnTheBottom ? 0.5 - angle / Math.PI : 1.0 - angle / Math.PI;
        return (float) Math.max(0, Math.min(1, f));
    }

    private double angleOf(float fraction) {
        return this.mOnTheBottom ? (0.5 - fraction) * Math.PI : (1.0 - fraction) * Math.PI;
    }

    /** Screen point at radius r and polar angle a, the inverse of PieMenu.getPolar. */
    private PointF point(float r, double a) {
        float dx = (float) (r * Math.sin(a));
        float dy = (float) (r * Math.cos(a));
        float x = this.mOnTheLeft ? this.mCenter.x + dx : this.mCenter.x - dx;
        return new PointF(x, this.mCenter.y - dy);
    }

    private void arc(Canvas canvas, float r, float from, float to, Paint paint) {
        if (to <= from) {
            return;
        }
        this.mPath.reset();
        int steps = 48;
        for (int i = 0; i <= steps; i++) {
            PointF p = point(r, angleOf(from + (to - from) * i / steps));
            if (i == 0) {
                this.mPath.moveTo(p.x, p.y);
            } else {
                this.mPath.lineTo(p.x, p.y);
            }
        }
        canvas.drawPath(this.mPath, paint);
    }
}
