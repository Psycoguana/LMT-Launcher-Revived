package com.noname81.lmt;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Collections;
import java.util.List;

/**
 * The Dials page, opened from Settings → Pie extensions: a preview of the pie with its dials, then
 * one row per dial with a switch. The rows' order is the rings' order, closest to the pie first;
 * drag a row by its handle (or long-press it) to move it, or use the Move up / Move down
 * accessibility actions. Every change is saved at once: the pie reads it each time it opens.
 */
public class DialsActivity extends ThemedActivity {
    private SettingsValues mSettings;
    private DialsPreviewView mPreview;
    private List<String> mOrder;
    private ItemTouchHelper mTouchHelper;
    private Adapter mAdapter;

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        setContentView(R.layout.dials);
        setSupportActionBar(findViewById(R.id.toolbar));
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.dials_title);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        this.mSettings = SettingsValues.getInstance(getApplicationContext());
        this.mOrder = this.mSettings.loadPieDialOrder();
        this.mPreview = findViewById(R.id.dials_preview);
        RecyclerView list = findViewById(R.id.dials_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        this.mAdapter = new Adapter();
        list.setAdapter(this.mAdapter);
        this.mTouchHelper =
                new ItemTouchHelper(
                        new ItemTouchHelper.SimpleCallback(
                                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
                            @Override
                            public boolean onMove(
                                    @NonNull RecyclerView recyclerView,
                                    @NonNull RecyclerView.ViewHolder from,
                                    @NonNull RecyclerView.ViewHolder to) {
                                move(
                                        from.getBindingAdapterPosition(),
                                        to.getBindingAdapterPosition());
                                return true;
                            }

                            @Override
                            public void clearView(
                                    @NonNull RecyclerView recyclerView,
                                    @NonNull RecyclerView.ViewHolder holder) {
                                super.clearView(recyclerView, holder);
                                // Rebind so each row's Move up / Move down actions fit its place.
                                recyclerView.post(
                                        () -> DialsActivity.this.mAdapter.notifyDataSetChanged());
                            }

                            @Override
                            public void onSwiped(
                                    @NonNull RecyclerView.ViewHolder holder, int direction) {}
                        });
        this.mTouchHelper.attachToRecyclerView(list);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from granting Modify system settings: the brightness row's summary changes.
        this.mAdapter.notifyDataSetChanged();
        this.mPreview.refresh();
    }

    private void move(int from, int to) {
        if (from < 0 || to < 0 || from >= this.mOrder.size() || to >= this.mOrder.size()) {
            return;
        }
        Collections.swap(this.mOrder, from, to);
        this.mAdapter.notifyItemMoved(from, to);
        this.mSettings.savePieDialOrder(this.mOrder);
        this.mPreview.refresh();
    }

    private void moveAndRebind(int position, int by) {
        move(position, position + by);
        this.mAdapter.notifyDataSetChanged();
    }

    private void setOn(String name, boolean on) {
        if (SettingsValuesBase.DIAL_VOLUME.equals(name)) {
            this.mSettings.savePieVolumeDial(on ? 1 : 0);
        } else {
            this.mSettings.savePieBrightnessDial(on ? 1 : 0);
            if (on) {
                PermissionChecker.checkAndRequestWriteSettingsPermission(this);
            }
        }
        this.mPreview.refresh();
    }

    private String title(String name) {
        return SettingsValuesBase.DIAL_VOLUME.equals(name) ? "Volume" : "Brightness";
    }

    private String summary(String name) {
        if (SettingsValuesBase.DIAL_VOLUME.equals(name)) {
            return "Sets the media volume";
        }
        return PieBrightness.canWrite(this)
                ? "Sets the screen brightness"
                : "Sets the screen brightness. Needs Modify system settings";
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private class Holder extends RecyclerView.ViewHolder {
        final View handle;
        final TextView icon;
        final TextView title;
        final TextView summary;
        final MaterialSwitch toggle;

        Holder(View view) {
            super(view);
            this.handle = view.findViewById(R.id.dial_handle);
            this.icon = view.findViewById(R.id.dial_icon);
            this.title = view.findViewById(R.id.dial_title);
            this.summary = view.findViewById(R.id.dial_summary);
            this.toggle = view.findViewById(R.id.dial_switch);
        }
    }

    private class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        @SuppressLint("ClickableViewAccessibility")
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Holder holder =
                    new Holder(
                            LayoutInflater.from(parent.getContext())
                                    .inflate(R.layout.listitem_dial, parent, false));
            holder.handle.setOnTouchListener(
                    (v, event) -> {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                            DialsActivity.this.mTouchHelper.startDrag(holder);
                        }
                        return false;
                    });
            holder.itemView.setOnClickListener(
                    v -> {
                        int position = holder.getBindingAdapterPosition();
                        if (position == RecyclerView.NO_POSITION) {
                            return;
                        }
                        boolean on = !holder.toggle.isChecked();
                        holder.toggle.setChecked(on);
                        setOn(DialsActivity.this.mOrder.get(position), on);
                    });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            String name = DialsActivity.this.mOrder.get(position);
            boolean volume = SettingsValuesBase.DIAL_VOLUME.equals(name);
            holder.icon.setTypeface(MaterialIcons.typeface(DialsActivity.this));
            // brightness_high and volume_up, in the dials' own colors.
            holder.icon.setText(volume ? "" : "");
            holder.icon.setTextColor(volume ? PieVolume.BLUE : PieBrightness.SUN_GOLD);
            holder.title.setText(title(name));
            holder.summary.setText(summary(name));
            holder.toggle.setChecked(DialsActivity.this.mSettings.isPieDialOn(name));
            holder.toggle.jumpDrawablesToCurrentState();
            ViewCompat.setStateDescription(
                    holder.itemView, holder.toggle.isChecked() ? "On" : "Off");
            ViewCompat.removeAccessibilityAction(holder.itemView, R.id.dials_move_up);
            ViewCompat.removeAccessibilityAction(holder.itemView, R.id.dials_move_down);
            if (position > 0) {
                ViewCompat.replaceAccessibilityAction(
                        holder.itemView,
                        new AccessibilityActionCompat(R.id.dials_move_up, "Move up"),
                        "Move up",
                        (v, args) -> {
                            moveAndRebind(holder.getBindingAdapterPosition(), -1);
                            return true;
                        });
            }
            if (position < getItemCount() - 1) {
                ViewCompat.replaceAccessibilityAction(
                        holder.itemView,
                        new AccessibilityActionCompat(R.id.dials_move_down, "Move down"),
                        "Move down",
                        (v, args) -> {
                            moveAndRebind(holder.getBindingAdapterPosition(), 1);
                            return true;
                        });
            }
        }

        @Override
        public int getItemCount() {
            return DialsActivity.this.mOrder.size();
        }
    }
}
