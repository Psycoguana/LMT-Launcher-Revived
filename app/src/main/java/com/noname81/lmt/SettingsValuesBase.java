package com.noname81.lmt;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

/**
 * Raw settings accessors and the in-memory action slots.
 *
 * <p>{@code loadActions} builds the slot vectors: one per recognised gesture, 38 pie slots and 12
 * ISA zones. Slots are addressed by bare index and {@link PieControl} walks them in hardcoded
 * ranges, so those counts are a contract — SettingsSlotSchemaTest guards it.
 */
class SettingsValuesBase extends SettingsSharedPrefsWrapper {
    static final String path = "/Android/data/com.noname81.lmt/files/";
    ArrayList<String> mBlacklist;
    ArrayList<String> mBlacklistPie;
    private int mCurrentGesture;
    private int mCurrentIsa;
    private int mCurrentPie;

    /** Pie folders (ROADMAP 1.17): the folder item being edited, and loaded items by key. */
    static final int FOLDER_ITEMS = 8;

    private int mCurrentFolderSlot = -1;
    private int mCurrentFolderItem = -1;
    private final java.util.HashMap<Integer, Action> mFolderActions = new java.util.HashMap<>();
    private Vector<Action> mGestureActions;
    private Vector<Action> mIsaActions;
    private Vector<Action> mPieActions;
    RootContext mRootContext;
    private int mServiceState;
    int mSingleSwipesAArea;
    float mTouchscreenScreenFactorX;
    float mTouchscreenScreenFactorY;

    private boolean getIsSmallScreen() {
        return false;
    }

    /**
     * The user image folder: a folder picked in the system file picker while LMT still holds its
     * permission, otherwise the app folder. Upstream always returned the app folder, so a typed
     * path was saved but never used; since Android 11 most such paths can't be written anyway
     * (ROADMAP 1.13).
     */
    String loadResourceSearchPath() {
        String picked = loadString("ResourceSearchPath", "");
        if (IconFolder.isPicked(picked) && hasFolderPermission(picked)) {
            return picked;
        }
        String path2 = this.mContext.getExternalFilesDir(null).getPath();
        if (path2.endsWith("/")) {
            return path2;
        }
        return path2 + "/";
    }

    private boolean hasFolderPermission(String folder) {
        for (android.content.UriPermission permission :
                this.mContext.getContentResolver().getPersistedUriPermissions()) {
            if (permission.getUri().toString().equals(folder)
                    && permission.isReadPermission()
                    && permission.isWritePermission()) {
                return true;
            }
        }
        return false;
    }

    SettingsValuesBase(Context context) {
        super(context);
        this.mServiceState = 0;
        this.mRootContext = RootContext.getInstance(this.mContext);
        this.mCurrentGesture = -1;
        this.mGestureActions = new Vector<>();
        this.mCurrentPie = -1;
        this.mPieActions = new Vector<>();
        this.mCurrentIsa = -1;
        this.mIsaActions = new Vector<>();
        this.mBlacklist = new ArrayList<>();
        this.mBlacklistPie = new ArrayList<>();
        this.mSingleSwipesAArea = loadSingleSwipesAArea();
        this.mTouchscreenScreenFactorX = loadTouchscreenScreenFactorX();
        this.mTouchscreenScreenFactorY = loadTouchscreenScreenFactorY();
        loadActions();
        loadBlacklist();
        loadBlacklistPie();
    }

    int getServiceState() {
        return this.mServiceState;
    }

    void setServiceState(int state) {
        this.mServiceState = state;
    }

    void startService() {
        if (Build.VERSION.SDK_INT >= 26) {
            this.mContext.startForegroundService(
                    new Intent(this.mContext, (Class<?>) TouchService.class));
        } else {
            this.mContext.startService(new Intent(this.mContext, (Class<?>) TouchService.class));
        }
    }

    void stopService() {
        this.mContext.stopService(new Intent(this.mContext, (Class<?>) TouchService.class));
    }

    void restartServiceIfRequired() {
        if (this.mServiceState > 0) {
            stopService();
            startService();
        }
    }

    Action getGestureAction(int slot) {
        if (slot < this.mGestureActions.size()) {
            return this.mGestureActions.get(slot);
        }
        return new Action(1);
    }

    Action getPieAction(int slot) {
        if (slot < this.mPieActions.size()) {
            return this.mPieActions.get(slot);
        }
        return new Action(1);
    }

    Action getIsaAction(int slot) {
        if (slot < this.mIsaActions.size()) {
            return this.mIsaActions.get(slot);
        }
        return new Action(1);
    }

    /** Item {@code item} (0..7) of the folder on pie slot {@code slot}; None when empty. */
    Action getFolderAction(int slot, int item) {
        int key = slot * FOLDER_ITEMS + item;
        Action action = this.mFolderActions.get(key);
        if (action == null) {
            String prefix = folderPrefix(slot, item);
            action =
                    new Action(
                            loadInt(prefix + " Type", Action.None),
                            loadString(prefix + " String", ""),
                            loadString(prefix + " Icon", ""),
                            this.mContext);
            this.mFolderActions.put(key, action);
        }
        return action;
    }

    static String folderPrefix(int slot, int item) {
        return "PieFolder" + slot + "Item" + item;
    }

    /** The folder's name, kept as its pie slot action's payload. */
    void saveFolderName(int slot, String name) {
        Action folder = getPieAction(slot);
        folder.setString(name);
        saveString("PieItem" + slot + " String", name, null);
        restartServiceIfRequired();
    }

    /** A folder's Material icon (null for the default folder icon), saved in its Icon field. */
    void saveFolderSymbol(int slot, String symbol) {
        Action folder = getPieAction(slot);
        folder.setSymbol(symbol);
        folder.setIcon(null);
        saveString("PieItem" + slot + " Icon", Action.encodeIcon(folder), null);
        restartServiceIfRequired();
    }

    /**
     * An image as a folder's icon, from an icon pack. The image itself is saved, so it outlives the
     * pack and goes into backups.
     */
    void saveFolderIcon(int slot, android.graphics.drawable.Drawable icon) {
        Action folder = getPieAction(slot);
        folder.setSymbol(null);
        folder.setIcon(icon);
        saveString("PieItem" + slot + " Icon", Action.encodeIcon(folder), null);
        restartServiceIfRequired();
    }

    /** The package of the icon pack app icons come from; empty for the apps' own icons. */
    String loadIconPack() {
        return loadString("IconPack", "");
    }

    void saveIconPack(String packageName) {
        saveString("IconPack", packageName, null);
    }

    void setCurrentFolderItem(int slot, int item) {
        this.mCurrentGesture = -1;
        this.mCurrentPie = -1;
        this.mCurrentIsa = -1;
        this.mCurrentFolderSlot = slot;
        this.mCurrentFolderItem = item;
    }

    /** The pie slot the picker is choosing for, or -1; folders only go on pie slots. */
    int currentPieSlot() {
        return this.mCurrentPie;
    }

    /**
     * Moves a folder item from one position to another, shifting the ones in between. The saved
     * fields are copied as they are, so icons aren't decoded and compressed again. No service
     * restart: the pie reads a folder's items each time it opens.
     */
    void moveFolderItem(int slot, int from, int to) {
        if (from == to) {
            return;
        }
        List<Integer> order = new ArrayList<>();
        for (int item = 0; item < FOLDER_ITEMS; item++) {
            order.add(item);
        }
        order.add(to, order.remove(from));

        // Read everything before writing: without SharedPreferences, saves take effect at once.
        Action[] actions = new Action[FOLDER_ITEMS];
        int[] types = new int[FOLDER_ITEMS];
        String[] strings = new String[FOLDER_ITEMS];
        String[] icons = new String[FOLDER_ITEMS];
        for (int item = 0; item < FOLDER_ITEMS; item++) {
            String prefix = folderPrefix(slot, order.get(item));
            actions[item] = getFolderAction(slot, order.get(item));
            types[item] = loadInt(prefix + " Type", Action.None);
            strings[item] = loadString(prefix + " String", "");
            icons[item] = loadString(prefix + " Icon", "");
        }
        SharedPreferences.Editor editor = createAndReturnSharedPreferencesEditor();
        for (int item = Math.min(from, to); item <= Math.max(from, to); item++) {
            String prefix = folderPrefix(slot, item);
            saveInt(prefix + " Type", types[item], editor);
            saveString(prefix + " String", strings[item], editor);
            saveString(prefix + " Icon", icons[item], editor);
            this.mFolderActions.put(slot * FOLDER_ITEMS + item, actions[item]);
        }
        if (editor != null) {
            editor.apply();
        }
    }

    /**
     * Loads everything this class keeps in memory again, after a backup import rewrote the saved
     * settings. Without it the pie kept its old slots until LMT's process restarted.
     */
    void reloadAfterImport() {
        this.mFolderActions.clear();
        this.mGestureActions = new Vector<>();
        this.mPieActions = new Vector<>();
        this.mIsaActions = new Vector<>();
        loadActions();
        this.mBlacklist.clear();
        loadBlacklist();
        this.mBlacklistPie.clear();
        loadBlacklistPie();
        this.mSingleSwipesAArea = loadSingleSwipesAArea();
        this.mTouchscreenScreenFactorX = loadTouchscreenScreenFactorX();
        this.mTouchscreenScreenFactorY = loadTouchscreenScreenFactorY();
    }

    Action getCurrentAction() {
        if (this.mCurrentFolderSlot >= 0) {
            return getFolderAction(this.mCurrentFolderSlot, this.mCurrentFolderItem);
        }
        int gestureSlot = this.mCurrentGesture;
        if (gestureSlot >= 0) {
            return this.mGestureActions.get(gestureSlot);
        }
        int pieSlot = this.mCurrentPie;
        if (pieSlot >= 0) {
            return this.mPieActions.get(pieSlot);
        }
        int isaSlot = this.mCurrentIsa;
        if (isaSlot >= 0) {
            return this.mIsaActions.get(isaSlot);
        }
        return new Action(-1);
    }

    void setCurrentGesture(int slot) {
        this.mCurrentFolderSlot = -1;
        this.mCurrentGesture = slot;
        this.mCurrentPie = -1;
        this.mCurrentIsa = -1;
    }

    void setCurrentPie(int slot) {
        this.mCurrentFolderSlot = -1;
        this.mCurrentGesture = -1;
        this.mCurrentPie = slot;
        this.mCurrentIsa = -1;
    }

    void setCurrentIsa(int slot) {
        this.mCurrentFolderSlot = -1;
        this.mCurrentGesture = -1;
        this.mCurrentPie = -1;
        this.mCurrentIsa = slot;
    }

    void setCurrentAction(Activity activity, Action action) {
        SharedPreferences.Editor editorCreateAndReturnSharedPreferencesEditor =
                createAndReturnSharedPreferencesEditor();
        int gestureSlot = this.mCurrentGesture;
        if (this.mCurrentFolderSlot >= 0) {
            String prefix = folderPrefix(this.mCurrentFolderSlot, this.mCurrentFolderItem);
            SharedPreferences.Editor editor = editorCreateAndReturnSharedPreferencesEditor;
            saveInt(prefix + " Type", action.getType(), editor);
            saveString(prefix + " String", action.getString(), editor);
            saveString(prefix + " Icon", Action.encodeIcon(action), editor);
            this.mFolderActions.put(
                    this.mCurrentFolderSlot * FOLDER_ITEMS + this.mCurrentFolderItem, action);
            restartServiceIfRequired();
        } else if (gestureSlot >= 0) {
            this.mGestureActions.setElementAt(action, gestureSlot);
            saveGestureAction(
                    this.mCurrentGesture, action, editorCreateAndReturnSharedPreferencesEditor);
        } else {
            int pieSlot = this.mCurrentPie;
            if (pieSlot >= 0) {
                this.mPieActions.setElementAt(action, pieSlot);
                savePieAction(
                        this.mCurrentPie, action, editorCreateAndReturnSharedPreferencesEditor);
                restartServiceIfRequired();
            } else {
                int isaSlot = this.mCurrentIsa;
                if (isaSlot >= 0) {
                    this.mIsaActions.setElementAt(action, isaSlot);
                    saveIsaAction(
                            this.mCurrentIsa, action, editorCreateAndReturnSharedPreferencesEditor);
                    restartServiceIfRequired();
                }
            }
        }
        if (editorCreateAndReturnSharedPreferencesEditor != null) {
            editorCreateAndReturnSharedPreferencesEditor.commit();
        }
        action.checkNeededPermissions(activity, true);
    }

    /**
     * Builds the in-memory slot vectors: one per recognised gesture, 38 pie slots (5 + 7 + 7
     * positions across three rings, each with a click and a long-press action) and 12 ISA zones.
     * {@code PieControl} walks the pie slots in hardcoded ranges, so these counts are a contract -
     * see SettingsSlotSchemaTest.
     */
    private void loadActions() {
        for (int gestureSlot = 0; gestureSlot < TouchServiceResult.names.length; gestureSlot++) {
            this.mGestureActions.add(loadGestureAction(gestureSlot));
        }
        for (int pieSlot = 0; pieSlot < 38; pieSlot++) {
            this.mPieActions.add(loadPieAction(pieSlot));
        }
        for (int isaSlot = 0; isaSlot < 12; isaSlot++) {
            this.mIsaActions.add(loadIsaAction(isaSlot));
        }
    }

    private Action loadGestureAction(int slot) {
        return new Action(
                loadInt(TouchServiceResult.names[slot] + " Type", 1),
                loadString(TouchServiceResult.names[slot] + " String", ""),
                loadString(TouchServiceResult.names[slot] + " Icon", ""),
                this.mContext);
    }

    private Action loadPieAction(int slot) {
        return new Action(
                loadInt("PieItem" + slot + " Type", 1),
                loadString("PieItem" + slot + " String", ""),
                loadString("PieItem" + slot + " Icon", ""),
                this.mContext);
    }

    private Action loadIsaAction(int slot) {
        return new Action(
                loadInt("IsaItem" + slot + " Type", 1),
                loadString("IsaItem" + slot + " String", ""),
                loadString("IsaItem" + slot + " Icon", ""),
                this.mContext);
    }

    private void saveGestureAction(int slot, Action action, SharedPreferences.Editor editor) {
        saveInt(TouchServiceResult.names[slot] + " Type", action.getType(), editor);
        saveString(TouchServiceResult.names[slot] + " String", action.getString(), editor);
        saveString(TouchServiceResult.names[slot] + " Icon", Action.encodeIcon(action), editor);
    }

    private void savePieAction(int slot, Action action, SharedPreferences.Editor editor) {
        saveInt("PieItem" + slot + " Type", action.getType(), editor);
        saveString("PieItem" + slot + " String", action.getString(), editor);
        saveString("PieItem" + slot + " Icon", Action.encodeIcon(action), editor);
    }

    private void saveIsaAction(int slot, Action action, SharedPreferences.Editor editor) {
        saveInt("IsaItem" + slot + " Type", action.getType(), editor);
        saveString("IsaItem" + slot + " String", action.getString(), editor);
        saveString("IsaItem" + slot + " Icon", Action.encodeIcon(action), editor);
    }

    int loadFeedbackMode() {
        return loadInt("Feedback", 3);
    }

    void saveFeedbackMode(int value) {
        saveInt("Feedback", value, null);
    }

    int loadGestureVibrationTime() {
        return loadInt("Vibration", 30);
    }

    void saveGestureVibrationTime(int value) {
        saveInt("Vibration", value, null);
    }

    int loadPieVibrationTime() {
        return loadInt("PieVibration", 30);
    }

    void savePieVibrationTime(int value) {
        saveInt("PieVibration", value, null);
    }

    int loadInputDevice() {
        return loadInt("Input", 4);
    }

    String loadInputDeviceString() {
        return "/dev/input/event" + loadInt("Input", 4);
    }

    void saveInputDevice(int value) {
        saveInt("Input", value, null);
    }

    void saveResourceSearchPath(String value) {
        IconFolder.invalidate();
        if (IconFolder.isPicked(value)) {
            saveString("ResourceSearchPath", value, null);
            return;
        }
        if (value == null || value.length() == 0) {
            value = this.mContext.getExternalFilesDir(null).getPath();
        }
        if (!value.endsWith("/")) {
            value = value + "/";
        }
        saveString("ResourceSearchPath", value, null);
    }

    int loadSingleTouchGestureSupport() {
        return loadInt("STSupport", 1);
    }

    void saveSingleTouchGestureSupport(int value) {
        saveInt("STSupport", value, null);
    }

    int loadSingleSwipesBBox() {
        return loadInt("SingleSwipesBBox", 1);
    }

    void saveSingleSwipesBBox(int value) {
        saveInt("SingleSwipesBBox", value, null);
    }

    int loadSingleSwipesAArea() {
        int iLoadInt = loadInt("SingleSwipesAArea", 60);
        this.mSingleSwipesAArea = iLoadInt;
        return iLoadInt;
    }

    void saveSingleSwipesAArea(int value) {
        saveInt("SingleSwipesAArea", value, null);
        this.mSingleSwipesAArea = value;
    }

    float loadTouchscreenScreenFactorX() {
        float fLoadInt = loadInt("TouchscreenScreenFactorX", 100) / 100.0f;
        this.mTouchscreenScreenFactorX = fLoadInt;
        return fLoadInt;
    }

    void saveTouchscreenScreenFactorX(int value) {
        saveInt("TouchscreenScreenFactorX", value, null);
        this.mTouchscreenScreenFactorX = value / 100.0f;
    }

    float loadTouchscreenScreenFactorY() {
        float fLoadInt = loadInt("TouchscreenScreenFactorY", 100) / 100.0f;
        this.mTouchscreenScreenFactorY = fLoadInt;
        return fLoadInt;
    }

    void saveTouchscreenScreenFactorY(int value) {
        saveInt("TouchscreenScreenFactorY", value, null);
        this.mTouchscreenScreenFactorY = value / 100.0f;
    }

    int loadMinScore() {
        return loadInt("MinScore", 70);
    }

    void saveMinScore(int value) {
        saveInt("MinScore", value, null);
    }

    int loadMinPathLength() {
        return loadInt("MinPathLength", 7);
    }

    void saveMinPathLength(int value) {
        saveInt("MinPathLength", value, null);
    }

    int loadAutostart() {
        return loadInt("Autostart", 1);
    }

    void saveAutostart(int value) {
        saveInt("Autostart", value, null);
    }

    private void loadBlacklist() {
        for (String packageName : loadString("Blacklist", "").split(";")) {
            if (packageName.length() > 0) {
                this.mBlacklist.add(packageName);
            }
        }
    }

    private void loadBlacklistPie() {
        for (String packageName : loadString("BlacklistPie", "").split(";")) {
            if (packageName.length() > 0) {
                this.mBlacklistPie.add(packageName);
            }
        }
    }

    private void saveBlacklist() {
        StringBuilder sb = new StringBuilder();
        if (this.mBlacklist.size() > 0) {
            sb.append(this.mBlacklist.get(0));
            for (int index = 1; index < this.mBlacklist.size(); index++) {
                sb.append(";");
                sb.append(this.mBlacklist.get(index));
            }
        }
        saveString("Blacklist", sb.toString(), null);
    }

    private void saveBlacklistPie() {
        StringBuilder sb = new StringBuilder();
        if (this.mBlacklistPie.size() > 0) {
            sb.append(this.mBlacklistPie.get(0));
            for (int index = 1; index < this.mBlacklistPie.size(); index++) {
                sb.append(";");
                sb.append(this.mBlacklistPie.get(index));
            }
        }
        saveString("BlacklistPie", sb.toString(), null);
    }

    void setBlacklisted(String packageName) {
        this.mBlacklist.add(packageName);
        saveBlacklist();
    }

    void setBlacklistedPie(String packageName) {
        this.mBlacklistPie.add(packageName);
        saveBlacklistPie();
    }

    void clearBlacklisted() {
        this.mBlacklist.clear();
        saveBlacklist();
    }

    void clearBlacklistedPie() {
        this.mBlacklistPie.clear();
        saveBlacklistPie();
    }

    int loadTouchServiceMode() {
        return loadInt("TSMode", 2);
    }

    void saveTouchServiceMode(int value) {
        saveInt("TSMode", value, null);
    }

    int loadPiePos() {
        return loadInt("PiePos", 7);
    }

    void savePiePos(int value) {
        saveInt("PiePos", value, null);
    }

    int loadPieAreaX() {
        return loadInt("PieAreaX", 50);
    }

    void savePieAreaX(int value) {
        saveInt("PieAreaX", value, null);
    }

    int loadPieAreaY() {
        return loadInt("PieAreaY", getIsSmallScreen() ? 300 : 600);
    }

    void savePieAreaY(int value) {
        saveInt("PieAreaY", value, null);
    }

    int loadPieAreaGravity() {
        return loadInt("PieAreaGravity", 0);
    }

    void savePieAreaGravity(int value) {
        saveInt("PieAreaGravity", value, null);
    }

    String loadPieColor() {
        return loadString("PieColorString", "0");
    }

    void savePieColor(String value) {
        saveString("PieColorString", value, null);
    }

    String loadPieStatusInfoColor() {
        return loadString("PieStatusInfoColorString", "0");
    }

    void savePieStatusInfoColor(String value) {
        saveString("PieStatusInfoColorString", value, null);
    }

    String loadPiePointerColor() {
        return loadString("PiePointerColorString", "0");
    }

    void savePiePointerColor(String value) {
        saveString("PiePointerColorString", value, null);
    }

    int loadPieFont() {
        return loadInt("PieFont", getIsSmallScreen() ? 3 : 4);
    }

    void savePieFont(int value) {
        saveInt("PieFont", value, null);
    }

    int loadPieInnerRadius() {
        return loadInt("PieInnerRadius", getIsSmallScreen() ? 40 : 60);
    }

    void savePieInnerRadius(int value) {
        saveInt("PieInnerRadius", value, null);
    }

    int loadPieOuterRadius() {
        return loadInt("PieOuterRadius", getIsSmallScreen() ? 60 : 80);
    }

    void savePieOuterRadius(int value) {
        saveInt("PieOuterRadius", value, null);
    }

    int loadPieShiftSize() {
        return loadInt("PieShiftSize", 0);
    }

    void savePieShiftSize(int value) {
        saveInt("PieShiftSize", value, null);
    }

    int loadPieOutlineSize() {
        return loadInt("PieOutlineSize", 3);
    }

    void savePieOutlineSize(int value) {
        saveInt("PieOutlineSize", value, null);
    }

    int loadPieSliceGap() {
        return loadInt("PieSliceGap", 0);
    }

    void savePieSliceGap(int value) {
        saveInt("PieSliceGap", value, null);
    }

    int loadPieStartGap() {
        return loadInt("PieStartGap", 0);
    }

    void savePieStartGap(int value) {
        saveInt("PieStartGap", value, null);
    }

    int loadPieRotateImages() {
        return loadInt("PieRotateImages", 1);
    }

    void savePieRotateImages(int value) {
        saveInt("PieRotateImages", value, null);
    }

    /** Icons halfway out in their slice instead of upstream's two thirds. */
    int loadPieCenterImages() {
        return loadInt("PieCenterImages", 0);
    }

    void savePieCenterImages(int value) {
        saveInt("PieCenterImages", value, null);
    }

    int loadPieLongpress() {
        return loadInt("PieLongpress", 500);
    }

    void savePieLongpress(int value) {
        saveInt("PieLongpress", value, null);
    }

    int loadPieAnimation() {
        return loadInt("PieAnimation", 80);
    }

    void savePieAnimation(int value) {
        saveInt("PieAnimation", value, null);
    }

    int loadPieVibrate() {
        return loadInt("PieVibrate", 1);
    }

    void savePieVibrate(int value) {
        saveInt("PieVibrate", value, null);
    }

    int loadPieMultiCommand() {
        return loadInt("PieMultiCommand", 0);
    }

    void savePieMultiCommand(int value) {
        saveInt("PieMultiCommand", value, null);
    }

    int loadPiePointerFromEdges() {
        return loadInt("PiePointerFromEdges", 0);
    }

    void savePiePointerFromEdges(int value) {
        saveInt("PiePointerFromEdges", value, null);
    }

    int loadPiePointerWarpFactor() {
        return loadInt("PiePointerWarpFactorPercent", 300);
    }

    void savePiePointerWarpFactor(int value) {
        if (value < 200) {
            value = 200;
        }
        if (value > 1000) {
            value = 1000;
        }
        saveInt("PiePointerWarpFactorPercent", value, null);
    }

    int loadPieShowStatusInfos() {
        return loadInt("PieShowStatusInfos", 0);
    }

    void savePieShowStatusInfos(int value) {
        saveInt("PieShowStatusInfos", value, null);
    }

    int loadPieShowScaleAppImages() {
        return loadInt("PieShowAppImages", 1);
    }

    void savePieShowScaleAppImages(int value) {
        saveInt("PieShowAppImages", value, null);
    }

    int loadPieShowScaleUserImages() {
        return loadInt("PieUserImageScaling", 0);
    }

    void savePieShowScaleUserImages(int value) {
        saveInt("PieUserImageScaling", value, null);
    }

    /**
     * The last non-zero app image scale, so switching the setting off and on again brings back the
     * size and color mode that were chosen (see {@link ImageScale}).
     */
    int loadPieShowScaleAppImagesLast() {
        return loadInt("PieShowAppImagesLast", ImageScale.FIRST_ON);
    }

    void savePieShowScaleAppImagesLast(int value) {
        saveInt("PieShowAppImagesLast", value, null);
    }

    /** The last non-zero user image scale; see {@link #loadPieShowScaleAppImagesLast}. */
    int loadPieShowScaleUserImagesLast() {
        return loadInt("PieUserImageScalingLast", ImageScale.FIRST_ON);
    }

    void savePieShowScaleUserImagesLast(int value) {
        saveInt("PieUserImageScalingLast", value, null);
    }

    /** Whether the app picker lists system packages; off by default. */
    int loadShowSystemApps() {
        return loadInt("ShowSystemApps", 0);
    }

    void saveShowSystemApps(int value) {
        saveInt("ShowSystemApps", value, null);
    }

    /** Appearance (ROADMAP 1.10): one of the {@code ThemeHelper.MODE_*} constants. */
    int loadThemeMode() {
        return loadInt("ThemeMode", ThemeHelper.MODE_SYSTEM);
    }

    void saveThemeMode(int value) {
        saveInt("ThemeMode", value, null);
    }

    /** Appearance: 1 to use the system's wallpaper-based colors (Material You), else 0. */
    int loadThemeFollowSystemColor() {
        return loadInt("ThemeFollowSystemColor", 0);
    }

    void saveThemeFollowSystemColor(int value) {
        saveInt("ThemeFollowSystemColor", value, null);
    }

    /** Appearance: one of the {@code ThemeHelper.COLOR_*} choices, an index into its list. */
    int loadThemeColor() {
        return loadInt("ThemeColor", ThemeHelper.COLOR_DEFAULT);
    }

    void saveThemeColor(int value) {
        saveInt("ThemeColor", value, null);
    }

    /** Appearance: the ARGB seed used when the colour choice is custom. */
    int loadThemeCustomColor() {
        return loadInt("ThemeCustomColor", ThemeHelper.DEFAULT_CUSTOM_COLOR);
    }

    void saveThemeCustomColor(int value) {
        saveInt("ThemeCustomColor", value, null);
    }

    int loadPieNavButtonStyle() {
        return loadInt("NavButtonStyle", 0);
    }

    void savePieNavButtonsStyle(int value) {
        saveInt("NavButtonStyle", value, null);
    }

    int loadPieExpandTriggerArea() {
        return loadInt("PieExpandTriggerArea", 1);
    }

    void savePieExpandTriggerArea(int value) {
        saveInt("PieExpandTriggerArea", value, null);
    }

    int loadPieAreaBehindKeyboard() {
        return loadInt("PieBehindKeyboard", 0);
    }

    void savePieAreaBehindKeyboard(int value) {
        saveInt("PieBehindKeyboard", value, null);
    }

    int loadPieOnLockScreen() {
        return loadInt("PieOnLockScreen", 0);
    }

    void savePieOnLockScreen(int value) {
        saveInt("PieOnLockScreen", value, null);
    }

    /** Pie blur (ROADMAP 1.11): one of the {@code PieBlur.MODE_*} constants. */
    int loadPieBlur() {
        return loadInt("PieBlur", PieBlur.MODE_NONE);
    }

    void savePieBlur(int value) {
        saveInt("PieBlur", value, null);
    }

    /** Pie blur radius in pixels, 1-150. */
    int loadPieBlurRadius() {
        return loadInt("PieBlurRadius", 50);
    }

    void savePieBlurRadius(int value) {
        saveInt("PieBlurRadius", Math.max(1, Math.min(150, value)), null);
    }

    /** Samsung live window blur instead of the screenshot: on by default where available. */
    int loadPieBlurLive() {
        return loadInt("PieBlurLive", SamsungBlur.isAvailable() ? 1 : 0);
    }

    void savePieBlurLive(int value) {
        saveInt("PieBlurLive", value, null);
    }

    /** The brightness dial always around the pie, no slice needed (ROADMAP 1.17): 0 off. */
    int loadPieBrightnessDial() {
        return loadInt("PieBrightnessDial", 0);
    }

    void savePieBrightnessDial(int value) {
        saveInt("PieBrightnessDial", value, null);
    }

    /** The volume dial always around the pie, like the brightness dial: 0 off. */
    int loadPieVolumeDial() {
        return loadInt("PieVolumeDial", 0);
    }

    void savePieVolumeDial(int value) {
        saveInt("PieVolumeDial", value, null);
    }

    static final String DIAL_BRIGHTNESS = "brightness";
    static final String DIAL_VOLUME = "volume";
    static final String[] DIALS = {DIAL_BRIGHTNESS, DIAL_VOLUME};

    /**
     * The dials' order, closest to the pie first (Settings → Dials): every dial once, whatever the
     * stored string holds. Unknown names are dropped and missing dials added at the end.
     */
    java.util.List<String> loadPieDialOrder() {
        java.util.List<String> order = new java.util.ArrayList<>();
        for (String name : loadString("PieDialOrder", "").split(",")) {
            name = name.trim();
            if (java.util.Arrays.asList(DIALS).contains(name) && !order.contains(name)) {
                order.add(name);
            }
        }
        for (String name : DIALS) {
            if (!order.contains(name)) {
                order.add(name);
            }
        }
        return order;
    }

    void savePieDialOrder(java.util.List<String> order) {
        saveString("PieDialOrder", android.text.TextUtils.join(",", order), null);
    }

    /** Whether a dial from {@link #DIALS} is on. */
    boolean isPieDialOn(String name) {
        return DIAL_VOLUME.equals(name)
                ? loadPieVolumeDial() != 0
                : DIAL_BRIGHTNESS.equals(name) && loadPieBrightnessDial() != 0;
    }

    /**
     * When a pie folder opens (ROADMAP 1.17): 0 when its slice is hovered, 1 after a long press.
     */
    int loadPieFolderOpen() {
        return loadInt("PieFolderOpen", 0);
    }

    void savePieFolderOpen(int value) {
        saveInt("PieFolderOpen", value, null);
    }
}
