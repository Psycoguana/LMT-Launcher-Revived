package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityManager;
import org.robolectric.shadows.ShadowAlertDialog;

/** The switch and options of "Show and scale app images" and "... user images". */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 33,
        shadows = ShadowTouchServiceNative.class,
        instrumentedPackages = "com.noname81.lmt")
public class ImageScaleUiTest {
    private Context context;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        UiTestSupport.resetSingletons(context);
    }

    @Test
    public void switchOffStoresZeroAndOnBringsBackTheChoice() throws Exception {
        prefs().edit().putInt("PieShowAppImages", -132).commit();
        SplitSwitchPreference row = row("Show and scale app images");
        assertTrue(row.isChecked());
        assertTrue(String.valueOf(row.getSummary()).contains("Original colors, 132 px"));

        row.switchTo(false);
        assertEquals(0, prefs().getInt("PieShowAppImages", 99));
        assertEquals(-132, prefs().getInt("PieShowAppImagesLast", 99));
        assertTrue(String.valueOf(row.getSummary()).contains("Disabled"));

        row.switchTo(true);
        assertEquals(-132, prefs().getInt("PieShowAppImages", 99));
        assertTrue(row.isChecked());
    }

    @Test
    public void switchOnWithNothingRememberedPicksTheUpstreamDefault() throws Exception {
        SplitSwitchPreference row = row("Show and scale user images");
        assertFalse(row.isChecked());
        row.switchTo(true);
        assertEquals(1, prefs().getInt("PieUserImageScaling", 99));
    }

    @Test
    public void textDoesNothingWhileSwitchedOff() throws Exception {
        SplitSwitchPreference row = row("Show and scale user images");
        Object before = ShadowAlertDialog.getLatestDialog();
        row.performClick();
        UiTestSupport.idle();
        assertEquals(before, ShadowAlertDialog.getLatestDialog());
    }

    @Test
    public void dialogOpensOnTheCurrentChoiceAndSavesBoth() throws Exception {
        prefs().edit().putInt("PieShowAppImages", 120).commit();
        SplitSwitchPreference row = row("Show and scale app images");
        row.performClick();
        UiTestSupport.idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(dialog);

        MaterialAutoCompleteTextView colors = UiTestSupport.viewIn(dialog, R.id.image_colors);
        assertEquals("Tinted with the icon color", colors.getText().toString());
        Slider slider = UiTestSupport.sliderIn(dialog);
        assertEquals(120f, slider.getValue(), 0f);
        TextView label = UiTestSupport.viewIn(dialog, R.id.slider_value);
        assertEquals("120 px", label.getText().toString());

        // Original colors at 132 px, the case this dialog exists for.
        colors.getOnItemClickListener().onItemClick(null, null, 0, 0);
        slider.setValue(132);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        UiTestSupport.idle();

        assertEquals(-132, prefs().getInt("PieShowAppImages", 99));
        assertEquals(-132, prefs().getInt("PieShowAppImagesLast", 99));
        assertTrue(String.valueOf(row.getSummary()).contains("Original colors, 132 px"));
    }

    @Test
    public void defaultButtonMovesTheSliderWithoutClosing() throws Exception {
        prefs().edit().putInt("PieShowAppImages", 200).commit();
        SplitSwitchPreference row = row("Show and scale app images");
        row.performClick();
        UiTestSupport.idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        Slider slider = UiTestSupport.sliderIn(dialog);
        float density = context.getResources().getDisplayMetrics().density;

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();

        assertTrue(dialog.isShowing());
        assertEquals(ImageScale.defaultPx(density), (int) slider.getValue());
    }

    @Test
    public void touchInTheDialogInsetDoesNotOpenTheDropdown() throws Exception {
        // With an accessibility service on, the click Material's inset listener performs on the
        // decor view (touch in the inset, e.g. the start of the back gesture) reached the dropdown.
        ShadowAccessibilityManager manager =
                Shadows.shadowOf(
                        (AccessibilityManager)
                                context.getSystemService(Context.ACCESSIBILITY_SERVICE));
        manager.setEnabled(true);
        prefs().edit().putInt("PieShowAppImages", 120).commit();
        row("Show and scale app images").performClick();
        UiTestSupport.idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        MaterialAutoCompleteTextView colors = UiTestSupport.viewIn(dialog, R.id.image_colors);

        dialog.getWindow().getDecorView().performClick();
        UiTestSupport.idle();
        assertFalse(colors.isPopupShowing());

        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
        UiTestSupport.idle();
        assertFalse(dialog.isShowing());
        assertFalse(colors.isPopupShowing());
    }

    private SplitSwitchPreference row(String title) throws Exception {
        FragmentActivity host = UiTestSupport.hostActivity();
        SettingsViewFragment fragment = new SettingsViewFragment();
        UiTestSupport.showPreferences(host, fragment);
        for (UiTestSupport.PreferenceRow row : UiTestSupport.preferenceRows(fragment)) {
            if (row.title.equals(title)) {
                return (SplitSwitchPreference) row.preference;
            }
        }
        throw new AssertionError("no row " + title);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("LMT", 0);
    }
}
