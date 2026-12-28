package com.noname81.lmt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * One pie slice drawn the way {@link PieMenu} draws it, as the preview in the pie color editor
 * (ROADMAP 1.13): fill with its radial gradient, outline with its gradient, the shift stroke, and
 * an icon tinted with the icon color, at the user's radii, outline, shift and slice gap sizes. A
 * checkerboard behind it shows how see-through the colors are.
 *
 * <p>Colors: normal, selected, icon, outline, gradient, gradient outline, shift.
 */
public class PieTileView extends View implements ColorPreview {
    static final int COLOR_COUNT = 7;

    /** One slice of a four-item ring, the shape the Pie tab's rows show. */
    private static final float SWEEP_DEGREES = 45f;

    private final int[] mColors = new int[COLOR_COUNT];
    private boolean mSelected;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mChecker = new Paint();
    private final Path mSlice = new Path();
    private final RectF mRect = new RectF();
    private final Drawable mIcon;
    private final float mInnerPx;
    private final float mRingPx;
    private final float mOutlinePx;
    private final float mShiftPx;
    private final float mGapDegrees;
    private final float mGapPx;
    private final boolean mCenterImages;
    // Set by the image size dialog: a colored sample image instead of the nav icon.
    private Drawable mSample;
    private int mSamplePx;
    private boolean mSampleTinted;

    public PieTileView(Context context) {
        this(context, null);
    }

    public PieTileView(Context context, AttributeSet attrs) {
        super(context, attrs);
        java.util.Arrays.fill(this.mColors, UNSET);
        float density = context.getResources().getDisplayMetrics().density;
        SettingsValues settings = SettingsValues.getInstance(context);
        this.mInnerPx = settings.loadPieInnerRadius() * density;
        this.mRingPx = settings.loadPieOuterRadius() * density;
        this.mOutlinePx = settings.loadPieOutlineSize();
        this.mShiftPx = settings.loadPieShiftSize();
        this.mCenterImages = settings.loadPieCenterImages() != 0;
        float sliceGap = settings.loadPieSliceGap() / 10.0f;
        this.mGapDegrees = sliceGap;
        this.mGapPx = (int) (5.0f * sliceGap);
        this.mStroke.setStyle(Paint.Style.STROKE);
        Drawable back = IconUtils.getIconForAction(context, new Action(Action.Back), null);
        this.mIcon = back != null ? back.mutate() : null;
        this.mChecker.setShader(ColorPreview.checkerboard(density));
    }

    /**
     * Shows {@code sample} at {@code px} pixels, the way the pie shows an app image: tinted with
     * the icon color, or with its own colors. Pass null to go back to the nav icon.
     */
    void setSampleImage(Drawable sample, int px, boolean tinted) {
        this.mSample = sample != null ? sample.mutate() : null;
        this.mSamplePx = px;
        this.mSampleTinted = tinted;
        invalidate();
    }

    /** Editing "selected color" (index 1) shows the slice selected. */
    @Override
    public void setColors(int[] colors, int current) {
        System.arraycopy(colors, 0, this.mColors, 0, Math.min(colors.length, COLOR_COUNT));
        this.mSelected = current == 1;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float corner = height / 8;
        canvas.drawRoundRect(0, 0, width, height, corner, corner, this.mChecker);

        // Fit the slice into the view, narrow end pointing right like the app icon: the pie's
        // center sits to its right, the outer arc on the left.
        float half = (float) Math.toRadians(SWEEP_DEGREES / 2);
        float outer = this.mInnerPx + this.mRingPx;
        float sliceWidth = outer - this.mInnerPx * (float) Math.cos(half);
        float sliceHeight = 2 * outer * (float) Math.sin(half);
        float pad = height / 10;
        float scale = Math.min((height - 2 * pad) / sliceHeight, (width - 2 * pad) / sliceWidth);
        float cx = (width - sliceWidth * scale) / 2 + outer * scale;
        float cy = height / 2;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);

        int normal = color(0, ContextCompat.getColor(getContext(), R.color.qc_normal_blue));
        int selected = color(1, darker(normal));
        int icon = color(2, -1);
        int outline = color(3, Color.TRANSPARENT);
        int shift = color(6, ContextCompat.getColor(getContext(), R.color.qc_selected_blue));

        float inner = this.mInnerPx + this.mGapPx;
        float outerEdge = outer - this.mGapPx;
        float sliceHalf = SWEEP_DEGREES / 2 - this.mGapDegrees;
        this.mSlice.reset();
        this.mRect.set(-inner, -inner, inner, inner);
        this.mSlice.arcTo(this.mRect, 180 + sliceHalf, -2 * sliceHalf, true);
        this.mRect.set(-outerEdge, -outerEdge, outerEdge, outerEdge);
        this.mSlice.arcTo(this.mRect, 180 - sliceHalf, 2 * sliceHalf);
        this.mSlice.close();

        // Same order as PieMenu.drawPath: shift stroke, fill offset by half of it, outline.
        if (this.mShiftPx > 0) {
            this.mStroke.setShader(null);
            this.mStroke.setColor(shift);
            this.mStroke.setStrokeWidth(this.mShiftPx);
            canvas.drawPath(this.mSlice, this.mStroke);
            canvas.translate(-this.mShiftPx / 2, -this.mShiftPx / 2);
        }
        this.mFill.setColor(this.mSelected ? selected : normal);
        this.mFill.setShader(
                !this.mSelected && this.mColors[4] != UNSET
                        ? new RadialGradient(
                                0, 0, outer, normal, this.mColors[4], Shader.TileMode.CLAMP)
                        : null);
        canvas.drawPath(this.mSlice, this.mFill);
        if (Color.alpha(outline) > 0 && this.mOutlinePx > 0) {
            this.mStroke.setColor(outline);
            this.mStroke.setStrokeWidth(this.mOutlinePx);
            this.mStroke.setShader(
                    this.mColors[5] != UNSET
                            ? new RadialGradient(
                                    0, 0, outer, outline, this.mColors[5], Shader.TileMode.CLAMP)
                            : null);
            canvas.drawPath(this.mSlice, this.mStroke);
        }

        // The icon sits as far out in the ring as the pie puts it, 35 dp like the pie's scaled
        // images, or the size the image size dialog asks for. Only a centered icon follows the
        // shifted slice, as in the pie, so the canvas shift is undone otherwise.
        Drawable shown = this.mSample != null ? this.mSample : this.mIcon;
        if (shown != null) {
            float iconSize =
                    this.mSample != null
                            ? this.mSamplePx
                            : 35 * getResources().getDisplayMetrics().density;
            float at = PieMenu.iconDistance(this.mInnerPx, outer, this.mCenterImages);
            int left = (int) (-at - iconSize / 2);
            int top = (int) (-iconSize / 2);
            if (!this.mCenterImages && this.mShiftPx > 0) {
                left += (int) (this.mShiftPx / 2);
                top += (int) (this.mShiftPx / 2);
            }
            shown.setBounds(left, top, left + (int) iconSize, top + (int) iconSize);
            if ((this.mSample == null || this.mSampleTinted) && icon != 0) {
                shown.setColorFilter(icon, PorterDuff.Mode.MULTIPLY);
            } else {
                shown.clearColorFilter();
            }
            shown.draw(canvas);
        }
        canvas.restore();
    }

    private int color(int index, int fallback) {
        return this.mColors[index] != UNSET ? this.mColors[index] : fallback;
    }

    /** PieMenu's default selected color: the normal one at 80% brightness, opaque. */
    private static int darker(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] *= 0.8f;
        return Color.HSVToColor(hsv);
    }
}
