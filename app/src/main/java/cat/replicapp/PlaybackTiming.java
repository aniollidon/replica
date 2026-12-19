package cat.replicapp;

final class PlaybackTiming {
    final int pagePauseMs;
    final int rolePauseMs;
    final int stageDurationMs;

    private PlaybackTiming(int pagePauseMs, int rolePauseMs, int stageDurationMs) {
        this.pagePauseMs = pagePauseMs;
        this.rolePauseMs = rolePauseMs;
        this.stageDurationMs = stageDurationMs;
    }

    interface IntPreference {
        int get(String key, int defaultValue);
    }

    static PlaybackTiming load(String workId, IntPreference preferences) {
        boolean fairfly = "fairfly".equals(workId);
        boolean cecs = "cecs".equals(workId);
        int defaultPagePause = fairfly ? 0 : 500;
        int defaultRolePause = fairfly ? 500 : 1500;
        if (cecs) {
            defaultPagePause = preferences.get("page_pause_ms", defaultPagePause);
            defaultRolePause = preferences.get("role_pause_ms", defaultRolePause);
        }
        return new PlaybackTiming(
                preferences.get(workId + ".page_pause_ms", defaultPagePause),
                preferences.get(workId + ".role_pause_ms", defaultRolePause),
                preferences.get(workId + ".stage_duration_ms", fairfly ? 1000 : 5000));
    }
}
