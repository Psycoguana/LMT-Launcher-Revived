package com.noname81.lmt;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An installed icon pack, in the format launchers share (ADW, Nova and others): {@code appfilter}
 * maps app activities to the pack's drawables and may describe a background, mask and overlay for
 * the apps it doesn't cover; {@code drawable} lists the icons to pick from. Either file is a
 * compiled XML resource or an asset.
 *
 * <p>Android has no way to ask which pack the launcher uses, so the pack is an LMT setting.
 */
final class IconPack {
    private static final String TAG = "LMT::IconPack";

    /** Intent actions icon packs answer to, one per launcher family. */
    private static final String[] ACTIONS = {
        "org.adw.launcher.THEMES",
        "org.adw.launcher.icons.ACTION_PICK_ICON",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.gau.go.launcherex.theme"
    };

    private static final String APEX_CATEGORY = "com.anddoes.launcher.THEME";

    /** The pack in use, kept loaded: a big pack's appfilter has tens of thousands of entries. */
    private static volatile IconPack sActive;

    private final Resources mResources;
    private final String mPackageName;
    private final long mUpdated;

    /** Drawable names by flattened component, and the first one listed for each package. */
    private final Map<String, String> mByComponent = new HashMap<>();

    private final Map<String, String> mByPackage = new HashMap<>();
    private final List<String> mBacks = new ArrayList<>();
    private final List<String> mMasks = new ArrayList<>();
    private final List<String> mOverlays = new ArrayList<>();
    private float mScale = 1f;

    private interface TagReader {
        void read(XmlPullParser xml);
    }

    IconPack(Resources resources, String packageName, long updated) {
        this.mResources = resources;
        this.mPackageName = packageName;
        this.mUpdated = updated;
    }

    /** Every installed icon pack: its name by its package. */
    static Map<String, String> installed(Context context) {
        PackageManager pm = context.getPackageManager();
        List<Intent> intents = new ArrayList<>();
        for (String action : ACTIONS) {
            intents.add(new Intent(action));
        }
        intents.add(new Intent(Intent.ACTION_MAIN).addCategory(APEX_CATEGORY));
        Map<String, String> packs = new LinkedHashMap<>();
        for (Intent intent : intents) {
            for (ResolveInfo info : pm.queryIntentActivities(intent, 0)) {
                String packageName = info.activityInfo.packageName;
                if (!packs.containsKey(packageName)) {
                    packs.put(packageName, info.activityInfo.applicationInfo.loadLabel(pm) + "");
                }
            }
        }
        return packs;
    }

    /**
     * An app's icon: the chosen pack's, or the app's own when no pack is chosen or the pack is
     * gone. {@code className} is the activity, or null for the one the app starts with.
     */
    static Drawable appIcon(Context context, String packageName, String className)
            throws PackageManager.NameNotFoundException {
        String chosen = SettingsValues.getInstance(context).loadIconPack();
        IconPack pack = chosen.isEmpty() ? null : activate(context, chosen);
        return pack == null
                ? context.getPackageManager().getApplicationIcon(packageName)
                : pack.iconFor(context, packageName, className);
    }

    /** An installed app's icon in this pack's style. */
    Drawable iconFor(Context context, String packageName, String className)
            throws PackageManager.NameNotFoundException {
        PackageManager pm = context.getPackageManager();
        // Throws unless the app is installed, as without a pack. The action picker's "App" row has
        // an empty name, whose launch intent is some other app's; it must keep LMT's own icon.
        pm.getApplicationInfo(packageName, 0);
        ComponentName component = null;
        if (className != null) {
            component = new ComponentName(packageName, className);
        } else {
            Intent launch = pm.getLaunchIntentForPackage(packageName);
            if (launch != null) {
                component = launch.getComponent();
            }
        }
        Drawable icon = drawable(nameFor(packageName, component));
        return icon != null
                ? icon
                : dress(context, packageName, pm.getApplicationIcon(packageName));
    }

    /** Loads a pack and keeps it, for the pie; null if not installed. Slow the first time. */
    static synchronized IconPack activate(Context context, String packageName) {
        IconPack pack = load(context, packageName);
        sActive = pack;
        return pack;
    }

    /**
     * A pack to browse; doesn't push the one in use out of memory. Not synchronized, so the pie
     * never waits for a pack that is only being previewed.
     */
    static IconPack open(Context context, String packageName) {
        return load(context, packageName);
    }

    private static IconPack load(Context context, String packageName) {
        PackageManager pm = context.getPackageManager();
        try {
            long updated = pm.getPackageInfo(packageName, 0).lastUpdateTime;
            IconPack active = sActive;
            if (active != null
                    && active.mPackageName.equals(packageName)
                    && active.mUpdated == updated) {
                return active;
            }
            IconPack pack =
                    new IconPack(pm.getResourcesForApplication(packageName), packageName, updated);
            pack.readFile("appfilter", pack::readFilterTag);
            return pack;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Every icon to pick from, in the pack's order. Reads a file: not for the main thread. */
    List<String> names() {
        Set<String> names = new LinkedHashSet<>();
        readFile(
                "drawable",
                xml -> {
                    String name = xml.getAttributeValue(null, "drawable");
                    if ("item".equals(xml.getName()) && name != null) {
                        names.add(name);
                    }
                });
        if (names.isEmpty()) {
            names.addAll(this.mByComponent.values());
        }
        return new ArrayList<>(names);
    }

    /** One of the pack's icons, or null when it doesn't have it. */
    Drawable drawable(String name) {
        if (name == null) {
            return null;
        }
        try {
            int id = this.mResources.getIdentifier(name, "drawable", this.mPackageName);
            if (id == 0) {
                id = this.mResources.getIdentifier(name, "mipmap", this.mPackageName);
            }
            return id == 0 ? null : this.mResources.getDrawable(id, null);
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "Can't load " + name + " from " + this.mPackageName, e);
            return null;
        }
    }

    /** The drawable for an app: the activity's, else any the pack lists for the package. */
    String nameFor(String packageName, ComponentName component) {
        String name = component == null ? null : this.mByComponent.get(component.flattenToString());
        return name != null ? name : this.mByPackage.get(packageName);
    }

    /** Reads one appfilter tag. */
    void readFilterTag(XmlPullParser xml) {
        String tag = xml.getName();
        if ("item".equals(tag)) {
            String name = xml.getAttributeValue(null, "drawable");
            ComponentName component = component(xml.getAttributeValue(null, "component"));
            if (name == null || component == null) {
                return;
            }
            this.mByComponent.put(component.flattenToString(), name);
            if (!this.mByPackage.containsKey(component.getPackageName())) {
                this.mByPackage.put(component.getPackageName(), name);
            }
        } else if ("iconback".equals(tag)) {
            addAttributes(xml, this.mBacks);
        } else if ("iconmask".equals(tag)) {
            addAttributes(xml, this.mMasks);
        } else if ("iconupon".equals(tag)) {
            addAttributes(xml, this.mOverlays);
        } else if ("scale".equals(tag)) {
            try {
                float scale = Float.parseFloat(xml.getAttributeValue(null, "factor"));
                if (scale > 0 && scale <= 2) {
                    this.mScale = scale;
                }
            } catch (NumberFormatException | NullPointerException e) {
                Log.w(TAG, "Bad scale in " + this.mPackageName);
            }
        }
    }

    /** "ComponentInfo{package/activity}" as a component; null for ":BROWSER" and the like. */
    private static ComponentName component(String text) {
        if (text == null) {
            return null;
        }
        int open = text.indexOf('{');
        int close = text.lastIndexOf('}');
        return open >= 0 && close > open
                ? ComponentName.unflattenFromString(text.substring(open + 1, close).trim())
                : null;
    }

    private static void addAttributes(XmlPullParser xml, List<String> into) {
        for (int i = 0; i < xml.getAttributeCount(); i++) {
            into.add(xml.getAttributeValue(i));
        }
    }

    /** Hands every start tag of a file to {@code reader}; what it read before an error stays. */
    private void readFile(String file, TagReader reader) {
        int id = this.mResources.getIdentifier(file, "xml", this.mPackageName);
        try {
            if (id != 0) {
                readTags(this.mResources.getXml(id), reader);
                return;
            }
            try (InputStream in = this.mResources.getAssets().open(file + ".xml")) {
                XmlPullParser xml = Xml.newPullParser();
                xml.setInput(in, null);
                readTags(xml, reader);
            }
        } catch (Exception e) {
            Log.w(TAG, "Can't read " + file + " of " + this.mPackageName, e);
        }
    }

    private static void readTags(XmlPullParser xml, TagReader reader) throws Exception {
        for (int event = xml.next(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (event == XmlPullParser.START_TAG) {
                reader.read(xml);
            }
        }
    }

    /** An icon the pack doesn't have, on the pack's background and in its shape if it has them. */
    private Drawable dress(Context context, String packageName, Drawable icon) {
        Drawable back = pick(this.mBacks, packageName);
        Drawable mask = pick(this.mMasks, packageName);
        Drawable overlay = pick(this.mOverlays, packageName);
        Bitmap original =
                back == null && mask == null && overlay == null ? null : IconUtils.toBitmap(icon);
        if (original == null) {
            return icon;
        }
        int size = IconUtils.SAVED_ICON_MAX;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int inset = Math.round(size * (1 - this.mScale) / 2);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(
                original, null, new Rect(inset, inset, size - inset, size - inset), paint);
        // The mask is opaque where the icon is cut away; the background then goes underneath.
        drawLayer(canvas, mask, size, PorterDuff.Mode.DST_OUT);
        drawLayer(canvas, back, size, PorterDuff.Mode.DST_OVER);
        drawLayer(canvas, overlay, size, PorterDuff.Mode.SRC_OVER);
        return new BitmapDrawable(context.getResources(), bitmap);
    }

    /** One of a pack's variants, always the same one for an app. */
    private Drawable pick(List<String> names, String packageName) {
        return names.isEmpty()
                ? null
                : drawable(names.get((packageName.hashCode() & 0x7fffffff) % names.size()));
    }

    private static void drawLayer(Canvas canvas, Drawable layer, int size, PorterDuff.Mode mode) {
        Bitmap bitmap = IconUtils.toBitmap(layer);
        if (bitmap == null) {
            return;
        }
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        paint.setXfermode(new PorterDuffXfermode(mode));
        canvas.drawBitmap(bitmap, null, new Rect(0, 0, size, size), paint);
    }
}
