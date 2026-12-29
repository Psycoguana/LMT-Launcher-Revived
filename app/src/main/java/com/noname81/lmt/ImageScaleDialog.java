package com.noname81.lmt;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

/**
 * The options of "Show and scale app images" and "Show and scale user images": the color mode and
 * the size, under a preview of a pie slice with the image at that size. The result is one stored
 * value, see {@link ImageScale}.
 */
final class ImageScaleDialog {
    private static final String[] COLOR_MODES = {"Original colors", "Tinted with the icon color"};

    private ImageScaleDialog() {}

    interface Callback {
        void onSaved(int value);
    }

    /** {@code current} is the stored value; it must not be 0 (the switch turns the setting off). */
    static void show(Activity activity, String title, int current, Callback onSaved) {
        float density = activity.getResources().getDisplayMetrics().density;
        int value = ImageScale.isOn(current) ? current : ImageScale.FIRST_ON;
        int defaultPx = ImageScale.defaultPx(density);

        View view = LayoutInflater.from(activity).inflate(R.layout.image_scale_dialog, null);
        PieTileView preview = view.findViewById(R.id.image_preview);
        MaterialAutoCompleteTextView colors = view.findViewById(R.id.image_colors);
        TextView label = view.findViewById(R.id.slider_value);
        Slider slider = view.findViewById(R.id.slider);

        preview.setColors(pieColors(activity), 0);
        Drawable sample = sampleImage(activity);

        colors.setAdapter(
                new ArrayAdapter<>(
                        activity, android.R.layout.simple_dropdown_item_1line, COLOR_MODES));
        boolean[] original = {ImageScale.isOriginalColors(value)};
        colors.setText(COLOR_MODES[original[0] ? 0 : 1], false);

        slider.setValueFrom(ImageScale.MIN_PX);
        slider.setValueTo(ImageScale.MAX_PX);
        slider.setStepSize(1);
        slider.setTickVisible(false);
        slider.setValue(ImageScale.px(value, density));
        slider.setLabelFormatter(v -> (int) v + " px");

        Runnable refresh =
                () -> {
                    int px = (int) slider.getValue();
                    label.setText(px + " px");
                    preview.setSampleImage(sample, px, !original[0]);
                };
        slider.addOnChangeListener((s, v, fromUser) -> refresh.run());
        colors.setOnItemClickListener(
                (parent, v, position, id) -> {
                    original[0] = position == 0;
                    refresh.run();
                });
        refresh.run();

        AlertDialog dialog =
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(title)
                        .setView(view)
                        .setPositiveButton(
                                R.string.dialog_ok,
                                (d, w) ->
                                        onSaved.onSaved(
                                                ImageScale.encode(
                                                        original[0], (int) slider.getValue())))
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .setNeutralButton("Default", null)
                        .show();
        ignoreInsetClicks(dialog);
        // Set here so the button moves the slider instead of closing the dialog.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                .setOnClickListener(v -> slider.setValue(defaultPx));
    }

    /**
     * A touch in the transparent inset around the dialog (the system back gesture starts there)
     * makes Material's inset listener call {@code performClick()} on the dialog's decor view. With
     * an accessibility service on (LMT's own), that click event is populated down the whole view
     * tree, and the Colors dropdown takes it for a click on itself and opens its list. Dropping the
     * decor's own click events keeps the listener's outside-touch handling and nothing else.
     */
    static void ignoreInsetClicks(AlertDialog dialog) {
        dialog.getWindow()
                .getDecorView()
                .setAccessibilityDelegate(
                        new View.AccessibilityDelegate() {
                            @Override
                            public void sendAccessibilityEvent(View host, int eventType) {
                                if (eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) {
                                    super.sendAccessibilityEvent(host, eventType);
                                }
                            }
                        });
    }

    /** LMT's own icon: colored, so tinting and original colors look different. */
    private static Drawable sampleImage(Activity activity) {
        try {
            return activity.getPackageManager().getApplicationIcon(activity.getPackageName());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The pie's color string as the tile preview takes it. A preset ("0", "1", ...) is left unset,
     * which the preview draws with its default colors.
     */
    static int[] pieColors(Activity activity) {
        int[] colors = new int[PieTileView.COLOR_COUNT];
        java.util.Arrays.fill(colors, ColorPreview.UNSET);
        String string = SettingsValues.getInstance(activity).loadPieColor();
        if (string == null || !string.contains("#")) {
            return colors;
        }
        try {
            String[] parts = string.replace(" ", "").split(",");
            for (int i = 0; i < colors.length && i < parts.length; i++) {
                if (!parts[i].isEmpty()) {
                    colors[i] = Color.parseColor(parts[i]);
                }
            }
        } catch (IllegalArgumentException e) {
            java.util.Arrays.fill(colors, ColorPreview.UNSET);
        }
        return colors;
    }
}
