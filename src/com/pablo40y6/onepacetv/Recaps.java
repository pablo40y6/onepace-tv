package com.pablo40y6.onepacetv;

import com.pablo40y6.onepacetv.PlaybackCatalog.Arc;
import com.pablo40y6.onepacetv.PlaybackCatalog.Episode;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class Recaps {
    static final String FILE = "episode-recaps.json";
    static final int MAX_CHAPTERS = 5;
    private final JSONObject summaries;

    Recaps(JSONObject summaries) {
        this.summaries = summaries;
    }

    static long daysSinceViewing(long now, long lastViewed) {
        return lastViewed > 0 && now >= lastViewed ? TimeUnit.MILLISECONDS.toDays(now - lastViewed) : -1;
    }

    static int automaticLimit(long now, long lastViewed) {
        if (lastViewed == 0) return MAX_CHAPTERS;
        long days = daysSinceViewing(now, lastViewed);
        if (days >= 30) return MAX_CHAPTERS;
        if (days >= 14) return 3;
        return days >= 7 ? 2 : 0;
    }

    List<Entry> before(PlaybackCatalog catalog, Episode target, Set<String> watched, int limit) {
        List<Entry> result = new ArrayList<>();
        int max = Math.min(limit, MAX_CHAPTERS);
        for (Episode episode = catalog.previous(target); episode != null && result.size() < max;
             episode = catalog.previous(episode)) {
            if (!watched.contains(episode.id)) break;
            Object value = summaries.opt(episode.id);
            if (!(value instanceof String)) break;
            String summary = ((String) value).trim();
            if (summary.isEmpty()) break;
            result.add(new Entry(episode, summary));
        }
        Collections.reverse(result);
        return result;
    }

    static final class Entry {
        final Arc arc;
        final int chapter;
        final String text;

        Entry(Episode episode, String text) {
            this.arc = episode.arc;
            this.chapter = episode.number;
            this.text = text;
        }
    }
}
