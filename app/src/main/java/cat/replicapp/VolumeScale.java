package cat.replicapp;

final class VolumeScale {
    private static final float MIN_DECIBELS = -60f;

    private VolumeScale() {}

    static float gain(int progress) {
        if (progress <= 0) return 0f;
        return (float) Math.pow(10, decibels(progress) / 20.0);
    }

    static float decibels(int progress) {
        int bounded = Math.max(0, Math.min(100, progress));
        return MIN_DECIBELS * (100 - bounded) / 100f;
    }

    static int fromLegacyPercent(int percent) {
        int bounded = Math.max(0, Math.min(100, percent));
        if (bounded == 0) return 0;
        double decibels = 20 * Math.log10(bounded / 100.0);
        return Math.max(1, Math.min(100,
                (int) Math.round((1 - decibels / MIN_DECIBELS) * 100)));
    }
}
