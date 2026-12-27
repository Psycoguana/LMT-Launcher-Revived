package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Xml;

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
