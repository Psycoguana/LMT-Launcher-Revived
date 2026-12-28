package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The stored value of the image scale settings, and what it does to an image. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, instrumentedPackages = "com.noname81.lmt")
public class ImageScaleTest {
    private static final float DENSITY = 2.75f;

    @Test
    public void valuesFromBeforeTheColorModeKeepTheirMeaning() {
        assertFalse(ImageScale.isOn(0));
        // 1 was "original colors" at 35 dp, 2 "tinted" at 35 dp, 3 and up px, tinted.
        assertTrue(ImageScale.isOriginalColors(1));
        assertFalse(ImageScale.isOriginalColors(2));
        assertFalse(ImageScale.isOriginalColors(96));
        assertEquals(96, ImageScale.px(1, DENSITY));
        assertEquals(96, ImageScale.px(2, DENSITY));
        assertEquals(132, ImageScale.px(132, DENSITY));
    }

    @Test
    public void negativeValuesAreOriginalColorsAtThatSize() {
        assertTrue(ImageScale.isOn(-132));
        assertTrue(ImageScale.isOriginalColors(-132));
        assertEquals(132, ImageScale.px(-132, DENSITY));
        assertEquals(-132, ImageScale.encode(true, 132));
        assertEquals(132, ImageScale.encode(false, 132));
    }

    @Test
    public void sizesStayInTheSliderRange() {
        assertEquals(-ImageScale.MAX_PX, ImageScale.encode(true, 1000));
        assertEquals(ImageScale.MIN_PX, ImageScale.encode(false, 0));
        // Never 1 or 2, which mean "35 dp".
        assertEquals(ImageScale.MIN_PX, ImageScale.px(ImageScale.encode(false, 2), DENSITY));
    }

    @Test
    public void summaryNamesColorsAndSize() {
        assertEquals("Disabled", ImageScale.summary(0, DENSITY));
        assertEquals("Original colors, 96 px", ImageScale.summary(1, DENSITY));
        assertEquals("Tinted with the icon color, 96 px", ImageScale.summary(2, DENSITY));
        assertEquals("Original colors, 132 px", ImageScale.summary(-132, DENSITY));
        assertEquals("Tinted with the icon color, 132 px", ImageScale.summary(132, DENSITY));
    }

    @Test
    public void resizeKeepsOriginalColorsOnlyForTheMarkedValues() {
        Context context = ApplicationProvider.getApplicationContext();
        // The mark PieItem.setColor reads: no icon color on this drawable.
        assertEquals(1, resized(context, 1).getChangingConfigurations());
        assertEquals(1, resized(context, -132).getChangingConfigurations());
        assertEquals(0, resized(context, 2).getChangingConfigurations());
        assertEquals(0, resized(context, 132).getChangingConfigurations());
    }

    @Test
    public void resizeScalesToTheStoredSize() {
        Context context = ApplicationProvider.getApplicationContext();
        BitmapDrawable negative = (BitmapDrawable) resized(context, -132);
        BitmapDrawable positive = (BitmapDrawable) resized(context, 132);
        assertEquals(132, negative.getBitmap().getWidth());
        assertEquals(132, negative.getBitmap().getHeight());
        assertEquals(132, positive.getBitmap().getWidth());
    }

    private static Drawable resized(Context context, int scale) {
        Bitmap source = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        Drawable drawable = IconUtils.resizeImage(context, new BitmapDrawable(source), scale);
        assertNotNull(drawable);
        return drawable;
    }
}
