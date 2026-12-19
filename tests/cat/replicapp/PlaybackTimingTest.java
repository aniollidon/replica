package cat.replicapp;

import java.util.HashMap;
import java.util.Map;

public class PlaybackTimingTest {
    public static void main(String[] args) {
        Map<String, Integer> values = new HashMap<>();
        PlaybackTiming.IntPreference preferences = (key, fallback) ->
                values.getOrDefault(key, fallback);

        check(PlaybackTiming.load("fairfly", preferences), 0, 500, 1000);
        check(PlaybackTiming.load("cecs", preferences), 500, 1500, 5000);

        values.put("page_pause_ms", 2000);
        values.put("role_pause_ms", 3000);
        check(PlaybackTiming.load("cecs", preferences), 2000, 3000, 5000);
        check(PlaybackTiming.load("fairfly", preferences), 0, 500, 1000);

        values.put("cecs.page_pause_ms", 0);
        values.put("cecs.role_pause_ms", 250);
        values.put("cecs.stage_duration_ms", 750);
        values.put("fairfly.page_pause_ms", 1250);
        values.put("fairfly.role_pause_ms", 0);
        values.put("fairfly.stage_duration_ms", 2000);
        check(PlaybackTiming.load("cecs", preferences), 0, 250, 750);
        check(PlaybackTiming.load("fairfly", preferences), 1250, 0, 2000);
        System.out.println("PlaybackTimingTest: OK");
    }

    private static void check(PlaybackTiming timing, int page, int role, int stage) {
        if (timing.pagePauseMs != page || timing.rolePauseMs != role
                || timing.stageDurationMs != stage) {
            throw new AssertionError("Temps incorrectes: " + timing.pagePauseMs + ", "
                    + timing.rolePauseMs + ", " + timing.stageDurationMs);
        }
    }
}
