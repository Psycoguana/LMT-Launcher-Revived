package com.noname81.lmt;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Picks an icon pack from a list that shows the user's apps in each one's style, and an icon for a
 * pie folder from a pack: a search field over a grid.
 */
final class IconPackDialog {
    interface OnPicked {
        /** The icon, small enough to be saved in the settings. */
        void picked(Drawable icon);
    }

    interface OnPackPicked {
        void picked(String packageName);
    }

    private static final int COLUMNS = 4;

    /** How many of the user's apps each pack is previewed with. */
    static final int PREVIEW_APPS = 5;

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
            choosePack(
                    context,
                    packs,
                    null,
                    picked -> showIcons(context, picked, packs.get(picked), onPicked));
        }
    }

    /**
     * Lists packs (names by package; the empty package is the apps' own icons), each with a few of
     * the user's apps drawn in its style. {@code current} is marked; null shows no marks.
     */
    static AlertDialog choosePack(
            Context context, Map<String, String> packs, String current, OnPackPicked onPicked) {
        RecyclerView list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setPadding(
                0, Math.round(8 * context.getResources().getDisplayMetrics().density), 0, 0);
        AlertDialog dialog =
                new MaterialAlertDialogBuilder(context)
                        .setTitle("Icon pack")
                        .setView(list)
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show();
        list.setAdapter(
                new PackAdapter(
                        context,
                        packs,
                        current,
                        picked -> {
                            dialog.dismiss();
                            onPicked.picked(picked);
                        }));
        return dialog;
    }

    /** Apps to preview packs with: the ones on the pie, then the phone's usual ones, then any. */
    static List<String> previewApps(Context context) {
        PackageManager pm = context.getPackageManager();
        SettingsValues settings = SettingsValues.getInstance(context);
        Set<String> wanted = new LinkedHashSet<>();
        for (int slot = 0; slot < SettingsBackup.PIE_SLOTS; slot++) {
            Action action = settings.getPieAction(slot);
            String value = action.getString();
            if (action.getType() == Action.App) {
                wanted.add(value);
            } else if (action.getType() == Action.Activity && value.indexOf('/') > 0) {
                wanted.add(value.substring(0, value.lastIndexOf('/')));
            }
        }
        Intent[] usual = {
            new Intent(Intent.ACTION_DIAL),
            new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent intent : usual) {
            ResolveInfo info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (info != null) {
                wanted.add(info.activityInfo.packageName);
            }
        }
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : pm.queryIntentActivities(launcher, 0)) {
            wanted.add(info.activityInfo.packageName);
        }
        List<String> apps = new ArrayList<>();
        for (String app : wanted) {
            // No launcher icon: uninstalled, or the system's "open with" chooser.
            if (apps.size() < PREVIEW_APPS && pm.getLaunchIntentForPackage(app) != null) {
                apps.add(app);
            }
        }
        return apps;
    }

    private static final class PackAdapter extends RecyclerView.Adapter<PackRow> {
        private final Context mContext;
        private final Map<String, String> mNames;
        private final List<String> mPackages;
        private final String mCurrent;
        private final OnPackPicked mOnPicked;
        private final List<String> mApps;

        /** Packs loaded for this list; reading one takes a while, so its icons share it. */
        private final Map<String, IconPack> mPacks = new HashMap<>();

        PackAdapter(
                Context context, Map<String, String> packs, String current, OnPackPicked onPicked) {
            this.mContext = context;
            this.mNames = packs;
            this.mPackages = new ArrayList<>(packs.keySet());
            this.mCurrent = current;
            this.mOnPicked = onPicked;
            this.mApps = previewApps(context);
        }

        /** Runs on IconLoader's threads. */
        private Drawable icon(String packageName, String app) throws Exception {
            IconPack pack = null;
            if (!packageName.isEmpty()) {
                synchronized (this.mPacks) {
                    pack = this.mPacks.get(packageName);
                    if (pack == null) {
                        pack = IconPack.open(this.mContext, packageName);
                        this.mPacks.put(packageName, pack);
                    }
                }
            }
            return pack == null
                    ? this.mContext.getPackageManager().getApplicationIcon(app)
                    : pack.iconFor(this.mContext, app, null);
        }

        @NonNull
        @Override
        public PackRow onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            PackRow row =
                    new PackRow(
                            LayoutInflater.from(this.mContext)
                                    .inflate(R.layout.listitem_icon_pack, parent, false));
            row.radio.setVisibility(this.mCurrent == null ? View.GONE : View.VISIBLE);
            float density = this.mContext.getResources().getDisplayMetrics().density;
            int gap = Math.round(4 * density);
            for (int i = 0; i < this.mApps.size(); i++) {
                ImageView icon = new ImageView(this.mContext);
                // Equal shares of the row, so the icons shrink on a narrow screen.
                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                params.setMarginEnd(gap);
                row.icons.addView(icon, params);
            }
            return row;
        }

        @Override
        public void onBindViewHolder(@NonNull PackRow row, int position) {
            String packageName = this.mPackages.get(position);
            boolean chosen = packageName.equals(this.mCurrent);
            row.name.setText(this.mNames.get(packageName));
            row.radio.setChecked(chosen);
            ViewCompat.setStateDescription(row.itemView, chosen ? "Selected" : null);
            for (int i = 0; i < this.mApps.size(); i++) {
                String app = this.mApps.get(i);
                IconLoader.load(
                        (ImageView) row.icons.getChildAt(i),
                        R.drawable.none,
                        packageName + "/" + app,
                        () -> icon(packageName, app));
            }
            row.itemView.setOnClickListener(v -> this.mOnPicked.picked(packageName));
        }

        @Override
        public int getItemCount() {
            return this.mPackages.size();
        }
    }

    private static final class PackRow extends RecyclerView.ViewHolder {
        final RadioButton radio;
        final TextView name;
        final LinearLayout icons;

        PackRow(View itemView) {
            super(itemView);
            this.radio = itemView.findViewById(R.id.icon_pack_radio);
            this.name = itemView.findViewById(R.id.icon_pack_name);
            this.icons = itemView.findViewById(R.id.icon_pack_icons);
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
