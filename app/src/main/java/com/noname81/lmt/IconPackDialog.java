package com.noname81.lmt;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Picks an icon for a pie folder from an installed icon pack: a search field over a grid. */
final class IconPackDialog {
    interface OnPicked {
        /** The icon, small enough to be saved in the settings. */
        void picked(Drawable icon);
    }

    private static final int COLUMNS = 4;

    private IconPackDialog() {}

    /** Asks for a pack when several are installed, then for an icon. */
    static void show(Context context, OnPicked onPicked) {
        Map<String, String> packs = IconPack.installed(context);
        List<String> packages = new ArrayList<>(packs.keySet());
        if (packages.isEmpty()) {
            Toast.makeText(context, "No icon pack installed", Toast.LENGTH_SHORT).show();
        } else if (packages.size() == 1) {
            showIcons(context, packages.get(0), packs.get(packages.get(0)), onPicked);
        } else {
            new MaterialAlertDialogBuilder(context)
                    .setTitle("Icon pack")
                    .setItems(
                            packs.values().toArray(new String[0]),
                            (d, which) ->
                                    showIcons(
                                            context,
                                            packages.get(which),
                                            packs.get(packages.get(which)),
                                            onPicked))
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
        }
    }

    private static void showIcons(
            Context context, String packageName, String title, OnPicked onPicked) {
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * density);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Math.round(8 * density), pad, 0);

        TextInputLayout searchLayout =
                new TextInputLayout(
                        context, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        searchLayout.setHint("Loading icons\u2026");
        searchLayout.setStartIconDrawable(R.drawable.ic_search);
        searchLayout.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
        TextInputEditText search = new TextInputEditText(searchLayout.getContext());
        search.setSingleLine(true);
        searchLayout.addView(search);
        root.addView(searchLayout);

        RecyclerView grid = new RecyclerView(context);
        grid.setLayoutManager(new GridLayoutManager(context, COLUMNS));
        LinearLayout.LayoutParams gridParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.round(360 * density));
        gridParams.topMargin = Math.round(8 * density);
        root.addView(grid, gridParams);

        AlertDialog dialog =
                new MaterialAlertDialogBuilder(context)
                        .setTitle(title)
                        .setView(root)
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show();
        Adapter adapter =
                new Adapter(
                        context,
                        icon -> {
                            Bitmap bitmap = IconUtils.toBitmap(icon);
                            if (bitmap == null) {
                                return;
                            }
                            onPicked.picked(
                                    new BitmapDrawable(
                                            context.getResources(),
                                            IconUtils.scaleDown(bitmap, IconUtils.SAVED_ICON_MAX)));
                            dialog.dismiss();
                        });
        grid.setAdapter(adapter);
        search.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        adapter.filter(s.toString());
                        grid.scrollToPosition(0);
                    }
                });

        // A pack can list tens of thousands of icons.
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(
                        () -> {
                            IconPack pack = IconPack.open(context, packageName);
                            List<String> names =
                                    pack == null ? Collections.emptyList() : pack.names();
                            main.post(
                                    () -> {
                                        if (dialog.isShowing()) {
                                            searchLayout.setHint(
                                                    names.isEmpty()
                                                            ? "No icons in this pack"
                                                            : "Search icons");
                                            adapter.setIcons(pack, names);
                                            adapter.filter(String.valueOf(search.getText()));
                                        }
                                    });
                        },
                        "LMT icon pack")
                .start();
    }

    private static final class Adapter extends RecyclerView.Adapter<Cell> {
        private final Context mContext;
        private final OnPicked mOnPicked;
        private final List<String> mShown = new ArrayList<>();
        private List<String> mAll = Collections.emptyList();
        private IconPack mPack;

        Adapter(Context context, OnPicked onPicked) {
            this.mContext = context;
            this.mOnPicked = onPicked;
        }

        void setIcons(IconPack pack, List<String> names) {
            this.mPack = pack;
            this.mAll = names;
        }

        void filter(String query) {
            this.mShown.clear();
            for (String name : this.mAll) {
                if (IconPickerDialog.matches(name, query)) {
                    this.mShown.add(name);
                }
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Cell onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            float density = this.mContext.getResources().getDisplayMetrics().density;
            LinearLayout cell = new LinearLayout(this.mContext);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = Math.round(6 * density);
            cell.setPadding(pad, Math.round(10 * density), pad, Math.round(8 * density));
            TypedValue ripple = new TypedValue();
            this.mContext
                    .getTheme()
                    .resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            cell.setBackgroundResource(ripple.resourceId);

            ImageView icon = new ImageView(this.mContext);
            int size = Math.round(44 * density);
            cell.addView(icon, new LinearLayout.LayoutParams(size, size));

            TextView label = new TextView(this.mContext);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setTextColor(
                    MaterialColors.getColor(
                            cell, com.google.android.material.R.attr.colorOnSurfaceVariant));
            cell.addView(label);
            cell.setLayoutParams(
                    new RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            return new Cell(cell, icon, label);
        }

        @Override
        public void onBindViewHolder(@NonNull Cell holder, int position) {
            String name = this.mShown.get(position);
            IconPack pack = this.mPack;
            holder.label.setText(MaterialIcons.label(name));
            IconLoader.load(holder.icon, R.drawable.none, name, () -> pack.drawable(name));
            holder.itemView.setOnClickListener(
                    v -> {
                        Drawable icon = pack.drawable(name);
                        if (icon != null) {
                            this.mOnPicked.picked(icon);
                        }
                    });
        }

        @Override
        public int getItemCount() {
            return this.mShown.size();
        }
    }

    private static final class Cell extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView label;

        Cell(LinearLayout itemView, ImageView icon, TextView label) {
            super(itemView);
            this.icon = icon;
            this.label = label;
        }
    }
}
