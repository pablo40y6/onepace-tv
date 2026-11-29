package com.pablo40y6.onepacetv;

import org.json.JSONObject;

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

        require(chapters(recaps.before(eight, watched, 5)).equals(Arrays.asList(3, 4, 5, 6, 7)),
                "The requested example covers Skypiea 03 through 07");
        watched.add("skypiea:8");
        watched.add("skypiea:9");
        require(chapters(recaps.before(eight, watched, 99)).equals(Arrays.asList(3, 4, 5, 6, 7)),
                "A rewatch or a future watched flag never puts the target or a later chapter in a recap");
        require(chapters(recaps.before(eight, watched, 2)).equals(Arrays.asList(6, 7)),
                "A shorter recap selects the most recent watched episodes");
        watched.remove("skypiea:5");
        require(chapters(recaps.before(eight, watched, 5)).equals(Arrays.asList(6, 7)),
                "Stop before a gap");
        watched.remove("skypiea:7");
        require(recaps.before(eight, watched, 5).isEmpty(), "Require a watched predecessor");
        watched.add("jaya:8");
        require(recaps.before(catalog.resume("skypiea:1"), watched, 5).isEmpty(), "Keep the pilot within Skypiea");
        require(recaps.before(catalog.resume("jaya:8"), watched, 5).isEmpty(), "Leave other arcs outside the pilot");
        require(recaps.before(eight, Collections.emptySet(), 5).isEmpty(), "An empty history remains an empty history");

        require(summaries.length() == 24, "Provide a recap entry for each predecessor in the arc");
        for (int chapter = 1; chapter <= 24; chapter++) {
            require(!summaries.getString("skypiea:" + chapter).trim().isEmpty(), "Missing chapter recap");
        }
        System.out.println("Verified Skypiea 03–07, gap safety, pilot scope and inactivity thresholds.");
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
