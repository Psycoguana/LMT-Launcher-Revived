package com.noname81.lmt;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Edits a pie folder (ROADMAP 1.17): its name and up to {@link SettingsValuesBase#FOLDER_ITEMS}
 * actions, each chosen with the usual action picker. Empty items are left out of the pie, which
 * shows the rest in a ring around the folder slice, in the order they are dragged into here.
 */
public class FolderActivity extends ThemedActivity {
    static final String EXTRA_SLOT = "slot";

    /** Makes a changed row rebind in the view already showing it, so its icon doesn't flash. */
    private static final Object REBIND = new Object();

    private int mSlot;
    private Adapter mAdapter;
    private ItemTouchHelper mDragHelper;
    private TextInputEditText mName;
    private TextInputLayout mNameLayout;

    static Intent intent(Context context, int slot) {
        return new Intent(context, FolderActivity.class).putExtra(EXTRA_SLOT, slot);
    }

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        this.mSlot = getIntent().getIntExtra(EXTRA_SLOT, 0);
        SettingsValues settings = SettingsValues.getInstance(getApplicationContext());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        AppBarLayout appBarLayout = new AppBarLayout(this);
        MaterialToolbar toolbar = new MaterialToolbar(this);
        appBarLayout.addView(
                toolbar,
                new AppBarLayout.LayoutParams(
                        AppBarLayout.LayoutParams.MATCH_PARENT,
                        AppBarLayout.LayoutParams.WRAP_CONTENT));
        setSupportActionBar(toolbar);
        getSupportActionBar().setTitle("Pie folder");
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(
                appBarLayout,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));

        TextInputLayout nameLayout =
                new TextInputLayout(
                        this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        nameLayout.setHint("Folder name");
        // The folder's icon sits left of its name; tapping it picks another (ROADMAP 1.17).
        this.mNameLayout = nameLayout;
        showIcon();
        nameLayout.setStartIconContentDescription("Folder icon");
        nameLayout.setStartIconOnClickListener(v -> pickIcon());
        TextInputEditText name = new TextInputEditText(nameLayout.getContext());
        name.setId(R.id.folder_name);
        name.setSingleLine(true);
        name.setText(settings.getPieAction(this.mSlot).getString());
        this.mName = name;
        nameLayout.addView(name);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams nameParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        nameParams.setMargins(pad, pad, pad, pad / 2);
        root.addView(nameLayout, nameParams);

        TextView hint = new TextView(this);
        hint.setText(
                "The pie shows these around the folder slice. Tap an item to choose its action;"
                        + " pick \"Trigger no command\" to empty it. Drag an item by its"
                        + " handle to move it.");
        hint.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        hint.setPadding(pad, 0, pad, pad / 2);
        root.addView(hint);

        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        this.mAdapter = new Adapter();
        list.setAdapter(this.mAdapter);
        this.mDragHelper = new ItemTouchHelper(new DragCallback());
        this.mDragHelper.attachToRecyclerView(list);
        root.addView(
                list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    /** Saves the name on leaving: each save restarts the pie service. */
    @Override
    protected void onPause() {
        super.onPause();
        SettingsValues settings = SettingsValues.getInstance(getApplicationContext());
        String name = this.mName.getText() == null ? "" : this.mName.getText().toString().trim();
        if (!name.equals(settings.getPieAction(this.mSlot).getString())) {
            settings.saveFolderName(this.mSlot, name);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (this.mAdapter != null) {
            this.mAdapter.notifyItemRangeChanged(0, this.mAdapter.getItemCount(), REBIND);
        }
    }

    private void showIcon() {
        Action folder = SettingsValues.getInstance(getApplicationContext()).getPieAction(mSlot);
        Bitmap image = folder.getSymbol() == null ? IconUtils.toBitmap(folder.getIcon()) : null;
        if (image != null) {
            // An icon pack's icon keeps its colors.
            int size = Math.round(24 * getResources().getDisplayMetrics().density);
            this.mNameLayout.setStartIconTintList(null);
            this.mNameLayout.setStartIconDrawable(
                    new BitmapDrawable(
                            getResources(), Bitmap.createScaledBitmap(image, size, size, true)));
            return;
        }
        String symbol = folder.getSymbol() != null ? folder.getSymbol() : "folder";
        this.mNameLayout.setStartIconTintList(
                ColorStateList.valueOf(
                        MaterialColors.getColor(
                                this.mNameLayout,
                                com.google.android.material.R.attr.colorOnSurfaceVariant)));
        this.mNameLayout.setStartIconDrawable(MaterialIcons.uiDrawable(this, symbol, 24));
    }

    private void pickIcon() {
        SettingsValues settings = SettingsValues.getInstance(getApplicationContext());
        IconPickerDialog.show(
                this,
                settings.getPieAction(this.mSlot).getSymbol(),
                name -> {
                    settings.saveFolderSymbol(this.mSlot, name);
                    showIcon();
                },
                () ->
                        IconPackDialog.show(
                                this,
                                icon -> {
                                    settings.saveFolderIcon(this.mSlot, icon);
                                    showIcon();
                                }));
    }

    void pickIconForTest() {
        pickIcon();
    }

    void clickItemForTest(int item) {
        pick(item);
    }

    boolean moveItemForTest(int from, int to) {
        return move(from, to);
    }

    /** Moves an item and saves the new order; false when either position isn't in the list. */
    private boolean move(int from, int to) {
        int count = this.mAdapter.getItemCount();
        if (from < 0 || to < 0 || from >= count || to >= count) {
            return false;
        }
        SettingsValues.getInstance(getApplicationContext()).moveFolderItem(this.mSlot, from, to);
        this.mAdapter.notifyItemMoved(from, to);
        // Every row in between has a new "Item n" title.
        this.mAdapter.notifyItemRangeChanged(Math.min(from, to), Math.abs(from - to) + 1, REBIND);
        return true;
    }

    private void pick(int item) {
        SettingsValues.getInstance(getApplicationContext()).setCurrentFolderItem(this.mSlot, item);
        startActivity(new Intent(this, CommandSelectActivity.class));
    }

    /** The Pie tab's caption for a folder slot: its name and how many actions it holds. */
    static String summary(Context context, int slot) {
        SettingsValues settings = SettingsValues.getInstance(context.getApplicationContext());
        int count = 0;
        for (int item = 0; item < SettingsValuesBase.FOLDER_ITEMS; item++) {
            if (settings.getFolderAction(slot, item).getType() > Action.None) {
                count++;
            }
        }
        String name = settings.getPieAction(slot).getString();
        String title =
                name == null || name.isEmpty() ? "Folder" : "Folder \u201c" + name + "\u201d";
        return title + ", " + count + (count == 1 ? " action" : " actions");
    }

    /** A row's caption: the app's name for apps, the action's description otherwise. */
    static String describe(Context context, Action action) {
        if (action.getType() <= Action.None) {
            return "Empty";
        }
        if (action.getType() == Action.App && action.getString() != null) {
            PackageManager pm = context.getPackageManager();
            try {
                return pm.getApplicationLabel(pm.getApplicationInfo(action.getString(), 0))
                        .toString();
            } catch (PackageManager.NameNotFoundException e) {
                return action.getString();
            }
        }
        String caption = Action.captions[action.getType()];
        int tag = caption.lastIndexOf(" [");
        return tag > 0 ? caption.substring(0, tag) : caption;
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Holder holder =
                    new Holder(
                            LayoutInflater.from(parent.getContext())
                                    .inflate(R.layout.listitem_icondescriptionicon, parent, false));
            IconUtils.setMaxSizeForImageView(FolderActivity.this, holder.icon);
            holder.itemView.setOnClickListener(
                    v -> {
                        int position = holder.getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            pick(position);
                        }
                    });
            setUpHandle(holder);
            // Screen readers can't drag; they get the same moves as actions on the row.
            addMoveAction(holder, "Move up", -1);
            addMoveAction(holder, "Move down", 1);
            return holder;
        }

        /** The handle drags at once; anywhere else on the row, a long press does. */
        private void setUpHandle(Holder holder) {
            ImageView handle = holder.icon2;
            handle.setScaleType(ImageView.ScaleType.CENTER);
            handle.setImageDrawable(
                    MaterialIcons.uiDrawable(FolderActivity.this, "drag_handle", 24));
            handle.setColorFilter(
                    MaterialColors.getColor(
                            handle, com.google.android.material.R.attr.colorOnSurfaceVariant));
            handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            handle.setOnTouchListener(
                    (v, event) -> {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                            FolderActivity.this.mDragHelper.startDrag(holder);
                        }
                        return false;
                    });
        }

        private void addMoveAction(Holder holder, String label, int offset) {
            ViewCompat.addAccessibilityAction(
                    holder.itemView,
                    label,
                    (view, arguments) -> {
                        int position = holder.getBindingAdapterPosition();
                        return position != RecyclerView.NO_POSITION
                                && move(position, position + offset);
                    });
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            FolderActivity activity = FolderActivity.this;
            Action action =
                    SettingsValues.getInstance(getApplicationContext())
                            .getFolderAction(activity.mSlot, position);
            holder.title.setText("Item " + (position + 1));
            holder.caption.setText(describe(activity, action));
            if (action.getType() > Action.None) {
                // The action is the row key: it keeps its icon while it moves.
                IconLoader.load(
                        holder.icon,
                        R.drawable.none,
                        action,
                        () -> IconUtils.getIconForAction(activity, action, null));
            } else {
                // Also drops a load still running for the action this row showed before.
                holder.icon.setTag(R.id.icon_loader_request, null);
                holder.icon.setImageDrawable(null);
            }
        }

        @Override
        public int getItemCount() {
            return SettingsValuesBase.FOLDER_ITEMS;
        }
    }

    /** Drags rows up and down; the row being dragged is opaque, as it passes over the others. */
    private final class DragCallback extends ItemTouchHelper.SimpleCallback {
        DragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean onMove(
                @NonNull RecyclerView list,
                @NonNull RecyclerView.ViewHolder dragged,
                @NonNull RecyclerView.ViewHolder target) {
            return move(dragged.getBindingAdapterPosition(), target.getBindingAdapterPosition());
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {}

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder holder, int actionState) {
            super.onSelectedChanged(holder, actionState);
            if (holder != null && actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                holder.itemView.setBackgroundColor(
                        MaterialColors.getColor(
                                holder.itemView,
                                com.google.android.material.R.attr.colorSurfaceContainerHigh));
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(list, holder);
            holder.itemView.setBackground(null);
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView caption;
        final ImageView icon;
        final ImageView icon2;

        Holder(@NonNull View itemView) {
            super(itemView);
            this.title = itemView.findViewById(R.id.listitem_icondescriptionicon_text);
            this.caption = itemView.findViewById(R.id.listitem_icondescriptionicon_caption);
            this.icon = itemView.findViewById(R.id.listitem_icondescriptionicon_icon);
            this.icon2 = itemView.findViewById(R.id.listitem_icondescriptionicon_icon2);
        }
    }
}
