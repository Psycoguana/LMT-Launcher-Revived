package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AppOpsManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Process;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/** Settings → Dials: the brightness and volume dials, their order, the screen and the backup. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 33,
        shadows = ShadowTouchServiceNative.class,
        instrumentedPackages = "com.noname81.lmt")
public class DialsTest {
    private Context context;
    private SettingsValues settings;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        UiTestSupport.resetSingletons(context);
        settings = SettingsValues.getInstance(context);
    }

    @After
    public void tearDown() throws Exception {
        UiTestSupport.resetSingletons(context);
    }

    @Test
    public void theOrderHoldsEveryDialOnceWhateverIsStored() {
        assertEquals(Arrays.asList("brightness", "volume"), settings.loadPieDialOrder());
        settings.saveString("PieDialOrder", "volume, bogus,volume", null);
        assertEquals(Arrays.asList("volume", "brightness"), settings.loadPieDialOrder());
        settings.savePieDialOrder(Arrays.asList("brightness", "volume"));
        assertEquals(Arrays.asList("brightness", "volume"), settings.loadPieDialOrder());
    }

    @Test
    public void backupsCarryTheDialsAndTheirOrder() throws Exception {
        settings.savePieVolumeDial(1);
        settings.savePieDialOrder(Arrays.asList("volume", "brightness"));
        JSONObject json = SettingsBackup.exportSettingsToJson(settings);
        assertEquals(1, json.getInt("PieVolumeDial"));
        assertEquals("volume,brightness", json.getString("PieDialOrder"));

        settings.savePieVolumeDial(0);
        settings.savePieDialOrder(Arrays.asList("brightness", "volume"));
        SettingsBackup.importSettingsFromJson(settings, json);
        assertTrue(settings.isPieDialOn("volume"));
        assertEquals(Arrays.asList("volume", "brightness"), settings.loadPieDialOrder());
    }

    @Test
    public void theVolumeDialSetsTheMediaVolumeInSteps() {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        PieVolume volume = new PieVolume(context);
        volume.read();
        volume.write(1f);
        assertEquals(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals("100%", volume.label(1f));
        volume.write(0f);
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(0f, new PieVolume(context).read(), 0.001f);
    }

    @Test
    public void theScreenListsTheDialsInOrderAndSavesSwitchesAndMoves() {
        settings.savePieDialOrder(Arrays.asList("volume", "brightness"));
        DialsActivity activity = Robolectric.buildActivity(DialsActivity.class).setup().get();
        RecyclerView list = activity.findViewById(R.id.dials_list);
        list.measure(0, 0);
        list.layout(0, 0, 1080, 2000);
        assertEquals("Volume", title(list, 0));
        assertEquals("Brightness", title(list, 1));

        assertFalse(settings.isPieDialOn("volume"));
        list.getChildAt(0).performClick();
        assertTrue(settings.isPieDialOn("volume"));

        // Move up on the second row: brightness becomes the inner ring.
        assertTrue(
                ViewCompat.performAccessibilityAction(
                        list.getChildAt(1), R.id.dials_move_up, null));
        assertEquals(Arrays.asList("brightness", "volume"), settings.loadPieDialOrder());
    }

    @Test
    public void anOpenFolderTakesTheRestingDialsAway() throws Exception {
        settings.savePieVolumeDial(1);
        PieMenu menu = openPie();
        PieItem slice = slice(menu, 1);
        assertTrue(dialsDrawn(menu) > 0);

        // A grab that was about to happen is dropped too.
        assertFalse(rest(menu));
        menu.openFolder(slice, Collections.singletonList(slice(menu, 2)));
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertFalse(rest(menu));
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertFalse(rest(menu));
        assertEquals(0, dialsDrawn(menu));

        menu.closeFolder();
        assertTrue(dialsDrawn(menu) > 0);
        assertFalse(rest(menu));
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertTrue(rest(menu));
    }

    @Test
    public void closingThePieWithAFolderOpenBringsTheDialsBackNextTime() throws Exception {
        settings.savePieVolumeDial(1);
        PieMenu menu = openPie();
        menu.openFolder(slice(menu, 1), Collections.singletonList(slice(menu, 2)));
        assertEquals(0, dialsDrawn(menu));
        menu.show(false, false);
        menu.show(true, false);
        assertTrue(dialsDrawn(menu) > 0);
    }

    @Test
    public void aFoldersBrightnessItemStillOpensItsDialAndClosesTheFolder() throws Exception {
        shadowOf((AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE))
                .setMode(
                        AppOpsManager.OPSTR_WRITE_SETTINGS,
                        Process.myUid(),
                        context.getPackageName(),
                        AppOpsManager.MODE_ALLOWED);
        PieMenu menu = openPie();
        PieItem item = slice(menu, 2);
        menu.openFolder(slice(menu, 1), Collections.singletonList(item));
        menu.armBrightness(item);
        float angle = item.getStartAngle() + item.getSweep() / 2;
        float radius = (item.getInnerRadius() + item.getOuterRadius()) / 2f;
        Point center = (Point) get(menu, "mCenter");
        menu.onTouchEvent(
                MotionEvent.obtain(
                        0,
                        0,
                        MotionEvent.ACTION_MOVE,
                        (float) (center.x - radius * Math.sin(angle)),
                        (float) (center.y - radius * Math.cos(angle)),
                        0));
        assertNull(menu.getOpenFolder());
        assertTrue(dialsDrawn(menu) > 0);
    }

    /** A pie of one slice open on the right edge. */
    private PieMenu openPie() throws Exception {
        PieMenu menu = new PieMenu(context);
        // Attached, or the grab's postDelayed never runs.
        UiTestSupport.hostActivity().addContentView(menu, new ViewGroup.LayoutParams(-1, -1));
        ShadowLooper.idleMainLooper();
        Rect window = (Rect) get(menu, "mWindow");
        menu.getWindowVisibleDisplayFrame(window);
        ((Point) get(menu, "mCenter")).set(window.width(), window.height() / 2);
        menu.addItem(slice(menu, 1));
        menu.show(true, false);
        return menu;
    }

    private PieItem slice(PieMenu menu, int level) {
        View view = new View(context);
        view.setLayoutParams(new ViewGroup.LayoutParams(10, 10));
        PieItem item = new PieItem(view, level);
        item.setGeometry(1f, 1f, 0, 0, new Path());
        return item;
    }

    /** A finger on the first ring; true once a dial has it. */
    private static boolean rest(PieMenu menu) throws Exception {
        int rim = (int) get(menu, "mRadius") + (int) get(menu, "mRadiusInc");
        float density = menu.getResources().getDisplayMetrics().density;
        PointF polar = new PointF(1.5f, PieDials.ringRadius(rim, 0, density));
        return ((PieDials) get(menu, "mDials"))
                .onTouchEvent(MotionEvent.ACTION_MOVE, 0, 0, 0, 0, polar);
    }

    private static int dialsDrawn(PieMenu menu) throws Exception {
        Canvas canvas = new Canvas();
        ((PieDials) get(menu, "mDials")).drawForeground(canvas);
        return shadowOf(canvas).getPathPaintHistoryCount();
    }

    private static Object get(PieMenu menu, String name) throws Exception {
        Field field = PieMenu.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(menu);
    }

    private static String title(RecyclerView list, int position) {
        RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
        return ((TextView) holder.itemView.findViewById(R.id.dial_title)).getText().toString();
    }
}
