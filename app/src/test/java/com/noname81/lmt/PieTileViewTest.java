package com.noname81.lmt;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The color editor's slice preview puts its icon where the pie does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PieTileViewTest {
    private Context context;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        UiTestSupport.resetSingletons(context);
    }

    @Test
    public void iconSitsTwoThirdsOutByDefault() {
        assertIconDistance(2.0f / 3, 0);
    }

    @Test
    public void iconSitsHalfwayOutWhenImagesAreCentered() {
        SettingsValues.getInstance(context).savePieCenterImages(1);
        assertIconDistance(0.5f, 0);
    }

    @Test
    public void onlyACenteredIconFollowsTheShiftedSlice() {
        SettingsValues.getInstance(context).savePieShiftSize(10);
        // The canvas is shifted by (-5, -5) while drawing, so staying put means bounds 5 further.
        assertIconDistance(2.0f / 3, 5);
        SettingsValues.getInstance(context).savePieCenterImages(1);
        assertIconDistance(0.5f, 0);
    }

    /** Draws the preview and checks the icon's distance from the center, as a part of the ring. */
    private void assertIconDistance(float part, float undone) {
        SettingsValues settings = SettingsValues.getInstance(context);
        float density = context.getResources().getDisplayMetrics().density;
        float inner = settings.loadPieInnerRadius() * density;
        float ring = settings.loadPieOuterRadius() * density;
        PieTileView view = new PieTileView(context);
        // Only its bounds matter; Robolectric can't fill rectangles at negative coordinates.
        ColorDrawable icon =
                new ColorDrawable() {
                    @Override
                    public void draw(Canvas canvas) {}
                };
        view.setSampleImage(icon, 40, false);
        view.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 400, 200);
        view.draw(new Canvas(Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)));

        // The pie's center is the canvas origin and the slice points left.
        assertEquals(-(inner + ring * part) + undone, icon.getBounds().exactCenterX(), 1.0f);
        assertEquals(undone, icon.getBounds().exactCenterY(), 1.0f);
    }
}
