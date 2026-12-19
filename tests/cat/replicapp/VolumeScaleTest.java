package cat.replicapp;

public class VolumeScaleTest {
    public static void main(String[] args) {
        check(VolumeScale.gain(0) == 0f, "El volum zero és silenci");
        check(VolumeScale.gain(100) == 1f, "El màxim del control és el guany unitari");
        check(Math.abs(VolumeScale.gain(50) - 0.0316228f) < 0.0001f,
                "La posició central correspon a -30 dB");
        check(VolumeScale.gain(75) > VolumeScale.gain(50),
                "El guany creix amb la posició del control");
        int migrated = VolumeScale.fromLegacyPercent(35);
        check(Math.abs(VolumeScale.gain(migrated) - 0.35f) < 0.01f,
                "La migració conserva aproximadament el volum desat");
        check(VolumeScale.fromLegacyPercent(0) == 0,
                "La migració conserva el silenci");
        System.out.println("VolumeScaleTest: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
