package local.uni4tv;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.stream.StreamInfo;

/** Finds what a YouTube channel is broadcasting right now and the address of its live video. */
final class YouTubeLive {
    private static final Pattern VIDEO = Pattern.compile(
            "<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/watch\\?v=([A-Za-z0-9_-]{11})\"");
    private static boolean ready;

    private YouTubeLive() {
    }

    /** The channel exists but has nothing live at the moment. */
    static final class NotLive extends Exception {
    }

    private static synchronized void init() {
        if (ready) return;
        NewPipe.init(new HttpDownloader(), new Localization("pt", "BR"), new ContentCountry("BR"));
        ready = true;
    }

    /** The id of the video on a channel's /live page, or null when that page has no current broadcast. */
    static String liveVideoId(String page) {
        // A finished or scheduled broadcast also has a canonical video, but isLiveNow is not true.
        if (!page.contains("\"isLiveNow\":true")) return null;
        Matcher matcher = VIDEO.matcher(page);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Blocking. Returns the watch page address of the current broadcast. */
    static String watchUrl(String handle) throws Exception {
        init();
        Map<String, List<String>> headers = new HashMap<>();
        // Skips the cookie question YouTube shows instead of the page in some countries.
        headers.put("Cookie", Collections.singletonList("SOCS=CAI"));
        Response response = NewPipe.getDownloader()
                .get("https://www.youtube.com/" + handle + "/live", headers);
        if (response.responseCode() != 200) {
            throw new java.io.IOException(handle + ": HTTP " + response.responseCode());
        }
        String id = liveVideoId(response.responseBody());
        if (id == null) throw new NotLive();
        return "https://www.youtube.com/watch?v=" + id;
    }

    /** Blocking. Returns the HLS address of a live video. */
    static String hlsUrl(String watchUrl) throws Exception {
        init();
        String hls = StreamInfo.getInfo(watchUrl).getHlsUrl();
        if (hls == null || hls.isEmpty()) throw new java.io.IOException("No live video address for " + watchUrl);
        return hls;
    }
}
