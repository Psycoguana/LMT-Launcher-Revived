package com.noname81.lmt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.AudioManager;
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

import java.util.Arrays;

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

    private static String title(RecyclerView list, int position) {
        RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
        return ((TextView) holder.itemView.findViewById(R.id.dial_title)).getText().toString();
    }
}
