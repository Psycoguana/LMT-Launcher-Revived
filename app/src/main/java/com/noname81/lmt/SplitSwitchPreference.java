package com.noname81.lmt;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * A row with its own switch next to the text. The switch turns the setting on or off; tapping the
 * text opens the setting's options, but only while it is on. Off, the text is dimmed and does
 * nothing.
 */
class SplitSwitchPreference extends Preference {
    /** Called with the new state when the user flips the switch. */
    interface OnSwitchListener {
        void onSwitched(boolean on);
    }

    private static final float DIMMED = 0.38f;

    private boolean mChecked;
    private OnSwitchListener mSwitchListener;
    private Preference.OnPreferenceClickListener mOptionsListener;

    SplitSwitchPreference(Context context) {
        super(context);
        setPersistent(false);
        setIconSpaceReserved(false);
        setWidgetLayoutResource(R.layout.preference_widget_split_switch);
        super.setOnPreferenceClickListener(
                preference ->
                        this.mChecked
                                && this.mOptionsListener != null
                                && this.mOptionsListener.onPreferenceClick(preference));
    }

    void setOnSwitchListener(OnSwitchListener listener) {
        this.mSwitchListener = listener;
    }

    /** What a tap on the text does while the switch is on. */
    @Override
    public void setOnPreferenceClickListener(Preference.OnPreferenceClickListener listener) {
        this.mOptionsListener = listener;
    }

    boolean isChecked() {
        return this.mChecked;
    }

    /** Sets the switch without calling the listener. */
    void setChecked(boolean checked) {
        if (this.mChecked != checked) {
            this.mChecked = checked;
            notifyChanged();
        }
    }

    /** What flipping the switch does: remembers the state, tells the listener, dims the text. */
    void switchTo(boolean on) {
        if (this.mChecked == on) {
            return;
        }
        this.mChecked = on;
        if (this.mSwitchListener != null) {
            this.mSwitchListener.onSwitched(on);
        }
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        MaterialSwitch toggle = (MaterialSwitch) holder.findViewById(R.id.split_switch);
        toggle.setOnCheckedChangeListener(null);
        toggle.setChecked(this.mChecked);
        toggle.setOnCheckedChangeListener((button, checked) -> switchTo(checked));
        dim(holder);
    }

    private void dim(PreferenceViewHolder holder) {
        float alpha = this.mChecked ? 1f : DIMMED;
        View title = holder.findViewById(android.R.id.title);
        View summary = holder.findViewById(android.R.id.summary);
        if (title instanceof TextView) {
            title.setAlpha(alpha);
        }
        if (summary instanceof TextView) {
            summary.setAlpha(alpha);
        }
    }
}
