package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Xml;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Icon packs: which icon an app gets, and a pack's icon on a folder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class IconPackTest {
    private Context context;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        UiTestSupport.resetSingletons(context);
    }

    @After
    public void tearDown() throws Exception {
        UiTestSupport.resetSingletons(context);
    }

    @Test
    public void appsAreMatchedByActivityThenByPackage() throws Exception {
        IconPack pack = new IconPack(context.getResources(), "pack", 0);
        XmlPullParser xml = Xml.newPullParser();
        xml.setInput(
                new StringReader(
                        "<resources><scale factor=\"oops\"/><item component=\":BROWSER\""
                            + " drawable=\"browser\"/><item"
                            + " component=\"ComponentInfo{a.b/a.b.Main}\" drawable=\"one\"/><item"
                            + " component=\"ComponentInfo{a.b/.Other}\" drawable=\"two\"/><item"
                            + " component=\"ComponentInfo{broken\" drawable=\"x\"/></resources>"));
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.getEventType() == XmlPullParser.START_TAG) {
                pack.readFilterTag(xml);
            }
        }
        assertEquals("one", pack.nameFor("a.b", new ComponentName("a.b", "a.b.Main")));
        assertEquals("two", pack.nameFor("a.b", new ComponentName("a.b", "a.b.Other")));
        assertEquals("one", pack.nameFor("a.b", new ComponentName("a.b", "a.b.New")));
        assertEquals("one", pack.nameFor("a.b", null));
        assertNull(pack.nameFor("c.d", null));
    }

    @Test
    public void aMissingPackFallsBackToTheAppsOwnIcon() throws Exception {
        SettingsValues.getInstance(context).saveIconPack("no.such.pack");
        assertNull(IconPack.activate(context, "no.such.pack"));
        // Robolectric has no icon for an app until the test gives it one.
        Drawable own = new ColorDrawable(Color.RED);
        String packageName = context.getPackageName();
        shadowOf(context.getPackageManager()).setApplicationIcon(packageName, own);
        assertSame(own, IconPack.appIcon(context, packageName, null));
    }

    @Test
    public void anAppThatIsNotInstalledGetsNoPackIcon() {
        // The action picker's "App" row asks for the empty name and must fall back to LMT's icon.
        IconPack pack = new IconPack(context.getResources(), context.getPackageName(), 0);
        for (String app : new String[] {"", "not.installed"}) {
            assertThrows(
                    PackageManager.NameNotFoundException.class,
                    () -> pack.iconFor(context, app, null));
        }
    }

    @Test
    public void packsArePreviewedWithThePiesAppsFirst() {
        SettingsValues settings = SettingsValues.getInstance(context);
        for (int i = 0; i < 8; i++) {
            installLauncherApp("app" + i + ".x");
        }
        settings.setCurrentPie(3);
        settings.setCurrentAction(null, new Action(Action.Activity, "app6.x/app6.x.Other"));
        settings.setCurrentPie(5);
        settings.setCurrentAction(null, new Action(Action.App, "app4.x"));
        settings.setCurrentPie(6);
        settings.setCurrentAction(null, new Action(Action.App, "gone.x"));
        List<String> apps = IconPackDialog.previewApps(context);
        assertEquals(IconPackDialog.PREVIEW_APPS, apps.size());
        assertEquals(Arrays.asList("app6.x", "app4.x"), apps.subList(0, 2));
        assertFalse(apps.contains("gone.x"));
    }

    @Test
    public void tappingAPackPicksItAndClosesTheList() {
        Map<String, String> packs = new LinkedHashMap<>();
        packs.put("", "None");
        packs.put("some.pack", "Some pack");
        List<String> picked = new ArrayList<>();
        AlertDialog dialog =
                IconPackDialog.choosePack(UiTestSupport.hostActivity(), packs, "", picked::add);
        UiTestSupport.idle();
        assertTrue(UiTestSupport.textsIn(dialog).contains("Some pack"));
        ArrayList<View> found = new ArrayList<>();
        dialog.getWindow()
                .getDecorView()
                .findViewsWithText(found, "Some pack", View.FIND_VIEWS_WITH_TEXT);
        TextView name = (TextView) found.get(0);
        ((View) name.getParent().getParent()).performClick();
        assertEquals(Arrays.asList("some.pack"), picked);
        assertFalse(dialog.isShowing());
    }

    private void installLauncherApp(String packageName) {
        ComponentName main = new ComponentName(packageName, packageName + ".Main");
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        shadowOf(context.getPackageManager()).addActivityIfNotPresent(main);
        shadowOf(context.getPackageManager()).addIntentFilterForActivity(main, filter);
    }

    @Test
    public void theChosenPackIsBackedUp() throws Exception {
        SettingsValues settings = SettingsValues.getInstance(context);
        settings.saveIconPack("some.pack");
        JSONObject json = SettingsBackup.exportSettingsToJson(settings);
        assertEquals("some.pack", json.getString("IconPack"));
    }

    @Test
    public void aFoldersImageAndMaterialIconReplaceEachOther() {
        SettingsValues settings = SettingsValues.getInstance(context);
        settings.setCurrentPie(4);
        settings.setCurrentAction(null, new Action(Action.Folder, "Media"));
        settings.saveFolderSymbol(4, "music_note");
        settings.saveFolderIcon(
                4,
                new BitmapDrawable(
                        context.getResources(),
                        Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)));
        assertNull(settings.getPieAction(4).getSymbol());
        String saved = settings.loadString("PieItem4 Icon", "");
        assertTrue(!saved.isEmpty() && !saved.startsWith(MaterialIcons.PREFIX));
        settings.saveFolderSymbol(4, null);
        assertNull(settings.getPieAction(4).getIcon());
        assertEquals("", settings.loadString("PieItem4 Icon", ""));
    }
}
