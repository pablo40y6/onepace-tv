package com.pablo40y6.onepacetv;

import org.json.JSONObject;

import com.pablo40y6.onepacetv.PlaybackCatalog.Episode;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public final class RecapsTest {
    public static void main(String[] args) throws Exception {
        PlaybackCatalog catalog = new PlaybackCatalog(Files.readString(Paths.get(args[0])));
        JSONObject summaries = new JSONObject(Files.readString(Paths.get(args[1])));
        Recaps recaps = new Recaps(summaries);
        PlaybackCatalog.Episode eight = catalog.resume("skypiea:8");
        Set<String> watched = new HashSet<>();
        for (int chapter = 1; chapter <= 7; chapter++) watched.add("skypiea:" + chapter);
        long day = TimeUnit.DAYS.toMillis(1);
        long now = 100 * day;

        require(Recaps.automaticLimit(now, now - 31 * day) == 5, "A month offers a five-chapter recap");
        require(Recaps.automaticLimit(now, now - 14 * day) == 3, "Two weeks offers a three-chapter recap");
        require(Recaps.automaticLimit(now, now - 7 * day) == 2, "A week offers a two-chapter recap");
        require(Recaps.automaticLimit(now, now - 6 * day) == 0, "Recent viewing bypasses the automatic offer");
        require(Recaps.automaticLimit(now, 0) == 5 && Recaps.daysSinceViewing(now, 0) == -1,
                "Legacy progress offers a recap without claiming a viewing date");
        require(Recaps.automaticLimit(now, now + day) == 0, "Guard against a future viewing date");

        require(chapters(recaps.before(catalog, eight, watched, 5)).equals(Arrays.asList(3, 4, 5, 6, 7)),
                "The requested example covers Skypiea 03 through 07");
        watched.add("skypiea:8");
        watched.add("skypiea:9");
        require(chapters(recaps.before(catalog, eight, watched, 99)).equals(Arrays.asList(3, 4, 5, 6, 7)),
                "A rewatch or a future watched flag never puts the target or a later chapter in a recap");
        require(chapters(recaps.before(catalog, eight, watched, 2)).equals(Arrays.asList(6, 7)),
                "A shorter recap selects the most recent watched episodes");
        watched.remove("skypiea:5");
        require(chapters(recaps.before(catalog, eight, watched, 5)).equals(Arrays.asList(6, 7)),
                "Stop before a gap");
        watched.remove("skypiea:7");
        require(recaps.before(catalog, eight, watched, 5).isEmpty(), "Require a watched predecessor");
        require(recaps.before(catalog, eight, Collections.emptySet(), 5).isEmpty(), "An empty history remains an empty history");
        require(recaps.before(catalog, eight, watched, 0).isEmpty(), "Do not offer recaps before the inactivity threshold");

        Episode jaya = catalog.resume("jaya:8");
        Episode skypiea = catalog.resume("skypiea:2");
        Episode longRing = catalog.resume("long-ring-long-land:1");
        Episode waterSeven = catalog.resume("water-seven:1");
        for (Episode episode : catalog.before(waterSeven, false)) watched.add(episode.id);
        watched.add(waterSeven.id);
        require(chapters(recaps.before(catalog, jaya, watched, 5)).equals(Arrays.asList(3, 4, 5, 6, 7)),
                "Jaya 08 recaps 03–07");
        List<Recaps.Entry> fromJaya = recaps.before(catalog, skypiea, watched, 5);
        require(chapters(fromJaya).equals(Arrays.asList(5, 6, 7, 8, 1))
                && fromJaya.get(0).arc == jaya.arc && fromJaya.get(4).arc == skypiea.arc,
                "Label each arc correctly when crossing from Jaya to Skypiea");
        require(chapters(recaps.before(catalog, longRing, watched, 5)).equals(Arrays.asList(22, 23, 24, 25, 0)),
                "Include Skypiea's finale and Long Ring Long Land chapter zero");
        require(chapters(recaps.before(catalog, waterSeven, watched, 5)).equals(Arrays.asList(2, 3, 4, 5, 6)),
                "The end of Long Ring Long Land is available before Water Seven");
        require(recaps.before(catalog, catalog.next(waterSeven), watched, 5).isEmpty(),
                "Do not skip a watched episode without a summary");
        watched.remove("jaya:8");
        require(chapters(recaps.before(catalog, skypiea, watched, 5)).equals(Collections.singletonList(1)),
                "Do not skip an unwatched gap at an arc boundary");
        watched.remove("long-ring-long-land:0");
        require(recaps.before(catalog, longRing, watched, 5).isEmpty(), "Do not skip chapter zero if unseen");

        require(summaries.length() == 40, "40 summaries are bundled");
        for (Episode coveredArc : Arrays.asList(jaya, skypiea, longRing)) {
            for (Episode episode : coveredArc.arc.episodes) {
                require(!summaries.getString(episode.id).trim().isEmpty(), "Missing summary for " + episode.id);
            }
        }
        System.out.println("Verified 40 summaries, arc transitions, chapter zero, gap safety and inactivity thresholds.");
    }

    private static List<Integer> chapters(List<Recaps.Entry> entries) {
        List<Integer> numbers = new ArrayList<>();
        for (Recaps.Entry entry : entries) numbers.add(entry.chapter);
        return numbers;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
