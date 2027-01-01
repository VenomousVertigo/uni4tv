package local.uni4tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.AssumptionViolatedException;
import org.junit.Test;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;

public class YouTubeLiveTest {
    private static final String CANONICAL =
            "<link rel=\"canonical\" href=\"https://www.youtube.com/watch?v=VwWqQhXR1hY\">";

    @Test
    public void findsTheCurrentBroadcast() {
        assertEquals("VwWqQhXR1hY", YouTubeLive.liveVideoId(CANONICAL + "{\"isLiveNow\":true}"));
    }

    @Test
    public void ignoresAFinishedBroadcast() {
        assertNull(YouTubeLive.liveVideoId(CANONICAL + "{\"isLiveNow\":false}"));
    }

    @Test
    public void ignoresAChannelPage() {
        assertNull(YouTubeLive.liveVideoId(
                "<link rel=\"canonical\" href=\"https://www.youtube.com/channel/UCZiYbVptd3PVPf4f6eR6UaQ\">"));
    }

    /** Runs with -Plive: resolves the real SBT and Euronews broadcasts down to a playlist with video in it. */
    @Test
    public void playsSbtLive() throws Exception {
        checkLive("@sbt");
    }

    @Test
    public void playsEuronewsLive() throws Exception {
        checkLive("@euronewspt");
    }

    private static void checkLive(String handle) throws Exception {
        Assume.assumeTrue("live checks are off", Boolean.getBoolean("live"));
        String watch = YouTubeLive.watchUrl(handle);
        String hls;
        try {
            hls = YouTubeLive.hlsUrl(watch);
        } catch (GeographicRestrictionException e) {
            // Says nothing about the code: this check needs a connection in Brazil.
            throw new AssumptionViolatedException(handle + " is blocked in this country", e);
        }
        String playlist = NewPipe.getDownloader().get(hls).responseBody();
        System.out.println(handle + " " + watch + " -> playlist of " + playlist.length() + " characters");
        assertTrue(playlist, playlist.startsWith("#EXTM3U") && playlist.contains("#EXT-X-STREAM-INF"));
    }
}
