package com.pablo40y6.onepacetv;

import android.content.SharedPreferences;

import com.pablo40y6.onepacetv.PlaybackCatalog.Episode;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WatchedHistoryTest {
    public static void main(String[] args) throws Exception {
        PlaybackCatalog catalog = new PlaybackCatalog(Files.readString(Paths.get(args[0])));
        Episode first = catalog.resume(null);
        Episode next = catalog.next(first);
        Episode target = catalog.resume("skypiea:8");
        Episode prior = catalog.previous(target);
        Episode later = catalog.next(target);
        Episode firstInArc = target.arc.episodes.get(0);
        List<Episode> inArc = catalog.before(target, true);
        List<Episode> inSeries = catalog.before(target, false);

        require(catalog.before(first, false).isEmpty(), "First chapter has no predecessors");
        require(catalog.before(next, false).equals(Collections.singletonList(first)), "Second chapter has one predecessor");
        require(catalog.before(firstInArc, true).isEmpty(), "First chapter of a later arc has no local predecessors");
        require(inArc.size() == 7 && inArc.get(6) == prior, "Skypiea 08 includes every local predecessor");
        require(inSeries.contains(first) && inSeries.get(inSeries.size() - 1) == prior,
                "Series scope includes earlier arcs, in order");

        Set<String> watched = new HashSet<>();
        watched.add(later.id);
        Map<String, Object> stored = new HashMap<>();
        stored.put("current", first.id);
        stored.put("last-viewed-at", 123L);
        stored.put("last-recap-offer", "dismissed");
        stored.put("position:" + prior.id, "partial");
        stored.put("position:es-419:" + prior.id, "partial");
        stored.put("position:" + target.id, "resume");
        stored.put("position:es-419:" + later.id, "later");

        CatalogScreen.recordWatchedChanges(edit(stored), watched, inArc, true, target);
        require(watched.contains(prior.id) && !watched.contains(first.id), "Local mark stays in its arc");
        require(!watched.contains(target.id) && watched.contains(later.id), "Target and later marks are preserved");
        require(target.id.equals(stored.get("current")) && "resume".equals(stored.get("position:" + target.id)),
                "Continue points to the target with its saved position");
        require(!stored.containsKey("position:" + prior.id) && !stored.containsKey("position:es-419:" + prior.id),
                "A marked predecessor has no remaining partial position");
        require(!stored.containsKey("last-recap-offer") && Long.valueOf(123).equals(stored.get("last-viewed-at")),
                "Edited history can refresh the recap without changing real viewing time");

        CatalogScreen.recordWatchedChanges(edit(stored), watched, inSeries, true, target);
        require(watched.contains(first.id) && !watched.contains(target.id), "Series mark includes the earlier arcs only");
        CatalogScreen.recordWatchedChanges(edit(stored), watched, Collections.singletonList(prior), false, null);
        require(!watched.contains(prior.id) && watched.contains(later.id) && target.id.equals(stored.get("current")),
                "Single reset affects only that chapter");

        CatalogScreen.recordWatchedChanges(edit(stored), watched, target.arc.episodes, false, firstInArc);
        require(watched.contains(first.id) && target.arc.episodes.stream().noneMatch(episode -> watched.contains(episode.id)),
                "Arc reset preserves history in other arcs");
        require(!stored.containsKey("position:" + target.id) && !stored.containsKey("position:es-419:" + later.id),
                "Arc reset clears checkpoints in both languages");
        require(firstInArc.id.equals(stored.get("current")) && watched.equals(stored.get("watched")),
                "Arc reset persists history and resumes at the first chapter");
        System.out.println("Verified watched history scopes, exact resume preservation and single/arc resets.");
    }

    private static SharedPreferences.Editor edit(Map<String, Object> stored) {
        Map<String, Object> pending = new HashMap<>();
        return (SharedPreferences.Editor) Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "remove":
                            pending.put((String) args[0], null);
                            return proxy;
                        case "putString":
                        case "putStringSet":
                            pending.put((String) args[0], args[1]);
                            return proxy;
                        case "apply":
                            pending.forEach((key, value) -> {
                                if (value == null) stored.remove(key);
                                else stored.put(key, value);
                            });
                            return null;
                        default:
                            throw new AssertionError(method.getName());
                    }
                });
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
