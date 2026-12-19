package cat.replicapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int INK = Color.rgb(38, 43, 42);
    private static final int MUTED = Color.rgb(103, 111, 106);
    private static final int BACKGROUND = 0xfff7f6f2;
    private static final Pattern WORD = Pattern.compile("\\S+");
    private static final long EMPTY_DIALOGUE_MS = 1000;
    private static final int[] COLORS = {
            0xff365b48, 0xff8b482b, 0xff315c78, 0xff804259,
            0xff725c19, 0xff5d4980, 0xff27655e, 0xff824541
    };

    private enum Mode {
        LEARN_READ("Aprenentatge llegit"),
        SCRIPT_READ("Lectura guió"),
        SCRIPT_LISTEN("Escoltar guió"),
        LEARN_LISTEN("Aprenentatge escoltat");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private static final class AudioCue {
        final String file;
        final long durationMs;

        AudioCue(String file, long durationMs) {
            this.file = file;
            this.durationMs = durationMs;
        }
    }

    private List<Work> works;
    private Work work;
    private List<Script.Line> lines;
    private List<String> roles;
    private Map<Integer, AudioCue> audioCues;
    private SharedPreferences preferences;
    private String role;
    private Mode mode = Mode.LEARN_READ;
    private int index;
    private boolean revealed;
    private boolean alwaysVisible;
    private boolean autoPlaying;
    private boolean resumeAfterLifecycle;
    private boolean pausedDuringAdvance;
    private int pagePauseMs;
    private int rolePauseMs;
    private int stageDurationMs;
    private int voiceVolume;
    private int musicVolume;
    private int previewVoiceVolume;
    private int previewMusicVolume;
    private boolean volumePreviewActive;
    private boolean updatePromptShown;
    private BroadcastReceiver updateDownloadReceiver;
    private long pendingAdvanceAt;
    private long pendingAdvanceRemaining;
    private Runnable pendingAdvance;
    private MediaPlayer voicePlayer;
    private MediaPlayer musicPlayer;
    private boolean voicePrepared;
    private boolean musicPrepared;
    private boolean musicResumePending;
    private long musicPositionMs;
    private int playbackGeneration;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long touchUpTime = -1;
    private float touchUpX;

    private LinearLayout root;
    private TextView counter;
    private TextView roleButton;
    private TextView speaker;
    private TextView lineText;
    private TextView footer;
    private Button revealButton;
    private Button playbackButton;
    private SeekBar progress;
    private ScrollView scroll;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("reading", MODE_PRIVATE);
        try {
            works = readWorks();
        } catch (IOException e) {
            showStartupError("No s'ha pogut obrir la llista d'obres", e);
            return;
        }
        AppUpdater.checkForUpdates(this);
        Work current = findWork(preferences.getString("current_work", ""));
        if (current == null) {
            showWorkList();
        } else {
            openWork(current, state != null && state.getBoolean("revealed", false));
        }
    }

    private List<Work> readWorks() throws IOException {
        StringBuilder jsonText = new StringBuilder();
        try (InputStreamReader reader = new InputStreamReader(
                getAssets().open("works.json"), StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) jsonText.append(buffer, 0, count);
        }
        return Work.parse(jsonText.toString(), path -> {
            try (InputStream ignored = getAssets().open(path)) {
                return true;
            } catch (IOException e) {
                return false;
            }
        });
    }

    private Work findWork(String id) {
        for (Work candidate : works) {
            if (candidate.id.equals(id)) return candidate;
        }
        return null;
    }

    private void showWorkList() {
        stopPlayback();
        Window window = getWindow();
        window.setStatusBarColor(BACKGROUND);
        window.setNavigationBarColor(BACKGROUND);
        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(dp(24), dp(18), dp(24), dp(18));
        screen.setBackgroundColor(BACKGROUND);
        TextView title = text("RÈPLICA", 14, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.16f);
        screen.addView(title, new LinearLayout.LayoutParams(-1, dp(44)));
        TextView prompt = text("Tria l'obra", 28, INK);
        prompt.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        LinearLayout.LayoutParams promptParams = new LinearLayout.LayoutParams(-1, -2);
        promptParams.topMargin = dp(18);
        promptParams.bottomMargin = dp(18);
        screen.addView(prompt, promptParams);

        String lastWork = preferences.getString("current_work", "");
        for (Work candidate : works) {
            Button button = new Button(this);
            button.setAllCaps(false);
            button.setTextSize(16);
            button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            button.setPadding(dp(18), dp(10), dp(18), dp(10));
            boolean last = candidate.id.equals(lastWork);
            button.setTextColor(last ? Color.WHITE : INK);
            button.setBackground(last ? pill(0xff526a5b, 0xff526a5b) : pill(0x55ffffff, 0x33818b82));
            button.setText(candidate.title + "\n"
                    + (candidate.hasAudio ? "Amb àudio" : "Sense àudio"));
            button.setOnClickListener(v -> {
                preferences.edit().putString("current_work", candidate.id).apply();
                openWork(candidate, false);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(12);
            screen.addView(button, params);
        }
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(BACKGROUND);
        scrollView.setFillViewport(true);
        scrollView.addView(screen);
        setContentView(scrollView);
        root = null;
    }

    private void openWork(Work selected, boolean wasRevealed) {
        stopPlayback();
        work = selected;
        try (InputStreamReader reader = new InputStreamReader(
                getAssets().open(work.scriptPath()), StandardCharsets.UTF_8)) {
            lines = Script.read(reader);
            audioCues = readAudioIndex();
        } catch (IOException e) {
            showStartupError("No s'ha pogut obrir el guió o els àudios", e);
            return;
        }
        migrateLegacyPreferences();
        roles = Script.roles(lines);
        role = preferences.getString(work.key("role"), "");
        if (!roles.contains(role)) role = "";
        mode = readMode();
        if (!canUse(mode)) mode = Mode.LEARN_READ;
        PlaybackTiming timing = PlaybackTiming.load(work.id, preferences::getInt);
        pagePauseMs = timing.pagePauseMs;
        rolePauseMs = timing.rolePauseMs;
        stageDurationMs = timing.stageDurationMs;
        alwaysVisible = preferences.getBoolean("always_visible", false);
        loadVolumeSettings();
        index = Math.min(Math.max(0, preferences.getInt(work.key("index"), 0)), lines.size() - 1);
        revealed = wasRevealed;
        musicPositionMs = 0;
        musicResumePending = false;
        buildUi();
        render();
        if (role.isEmpty() && !roles.isEmpty()) {
            showSettings();
        } else if (isAutoMode()) {
            startAutoPlayback();
        }
    }

    // L'estat desat abans de suportar diverses obres pertany a "Els cecs".
    private void migrateLegacyPreferences() {
        if (!"cecs".equals(work.id) || preferences.contains(work.key("index"))
                || preferences.contains(work.key("role"))
                || !(preferences.contains("index") || preferences.contains("role"))) {
            return;
        }
        int legacyIndex = Math.max(0, preferences.getInt("index", 0));
        if (preferences.getInt("script_format_version", 1) < 2) {
            legacyIndex = preferences.contains("index")
                    ? Script.migrateDialogueIndex(lines, legacyIndex) : 0;
        }
        preferences.edit()
                .putInt(work.key("index"), Math.min(legacyIndex, lines.size() - 1))
                .putString(work.key("role"), preferences.getString("role", ""))
                .apply();
    }

    private boolean canUse(Mode candidate) {
        return work.hasAudio || !isAutoMode(candidate);
    }

    private void showStartupError(String title, IOException error) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(error.getMessage())
                .setPositiveButton("Tanca", (dialog, which) -> finish())
                .setCancelable(false)
                .show();
    }

    private Map<Integer, AudioCue> readAudioIndex() throws IOException {
        if (!work.hasAudio) return new HashMap<>();
        StringBuilder jsonText = new StringBuilder();
        try (InputStreamReader reader = new InputStreamReader(
                getAssets().open(work.audioIndexPath()), StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) jsonText.append(buffer, 0, count);
        }

        Map<Integer, Script.Line> linesBySource = new HashMap<>();
        for (Script.Line line : lines) linesBySource.put(line.sourceLine, line);
        Map<Integer, AudioCue> cues = new HashMap<>();
        try {
            JSONObject fragments = new JSONObject(jsonText.toString()).getJSONObject("fragments");
            Iterator<String> keys = fragments.keys();
            while (keys.hasNext()) {
                JSONObject fragment = fragments.getJSONObject(keys.next());
                int sourceLine = fragment.getInt("line");
                Script.Line line = linesBySource.get(sourceLine);
                String file = fragment.getString("file");
                String kind = fragment.getString("kind");
                String text = fragment.getString("text");
                double start = fragment.getDouble("start");
                double end = fragment.getDouble("end");
                if (line == null || !line.text.equals(text)
                        || (line.isStageDirection() && !"stage".equals(kind))
                        || (!line.isStageDirection()
                        && (!"dialogue".equals(kind)
                        || !line.speaker.equals(fragment.getString("speaker"))))
                        || file.contains("/") || file.contains("\\")
                        || !(file.toLowerCase(Locale.ROOT).endsWith(".wav")
                        || file.toLowerCase(Locale.ROOT).endsWith(".mp3"))
                        || Double.isNaN(start) || Double.isInfinite(start)
                        || Double.isNaN(end) || Double.isInfinite(end) || end <= start
                        || cues.containsKey(sourceLine)) {
                    throw new IOException("L'índex d'àudio no correspon al guió (línia "
                            + sourceLine + ").");
                }
                long durationMs = file.toLowerCase(Locale.ROOT).endsWith(".wav")
                        ? readWaveDurationMs(file) : readMediaDurationMs(file);
                if (durationMs <= 0) {
                    throw new IOException("El fragment d'àudio és buit: " + file);
                }
                cues.put(sourceLine, new AudioCue(file, durationMs));
            }
        } catch (JSONException e) {
            throw new IOException("L'índex dels fragments d'àudio no és vàlid.", e);
        }
        return cues;
    }

    private long readMediaDurationMs(String file) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try (AssetFileDescriptor asset = getAssets().openFd(work.audioPath(file))) {
            retriever.setDataSource(asset.getFileDescriptor(), asset.getStartOffset(),
                    asset.getLength());
            String duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (duration == null) throw new IOException("Falta la durada del fragment: " + file);
            return Long.parseLong(duration);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("El fragment d'àudio no és vàlid: " + file, e);
        } finally {
            retriever.release();
        }
    }

    private long readWaveDurationMs(String file) throws IOException {
        try (AssetFileDescriptor asset = getAssets().openFd(work.audioPath(file));
             InputStream input = asset.createInputStream()) {
            byte[] riffHeader = new byte[12];
            readFully(input, riffHeader);
            if (!"RIFF".equals(new String(riffHeader, 0, 4, StandardCharsets.US_ASCII))
                    || !"WAVE".equals(new String(riffHeader, 8, 4, StandardCharsets.US_ASCII))) {
                throw new IOException("El fragment no és un fitxer WAV vàlid: " + file);
            }

            long byteRate = 0;
            while (true) {
                byte[] chunkHeader = new byte[8];
                readFully(input, chunkHeader);
                String chunkId = new String(chunkHeader, 0, 4, StandardCharsets.US_ASCII);
                long chunkSize = littleEndianUnsignedInt(chunkHeader, 4);
                if ("fmt ".equals(chunkId)) {
                    if (chunkSize < 16) throw new IOException("Capçalera WAV incompleta: " + file);
                    byte[] format = new byte[16];
                    readFully(input, format);
                    byteRate = littleEndianUnsignedInt(format, 8);
                    skipFully(input, chunkSize - format.length);
                } else if ("data".equals(chunkId)) {
                    if (byteRate <= 0) throw new IOException("Falta el format WAV: " + file);
                    return Math.round(chunkSize * 1000.0 / byteRate);
                } else {
                    skipFully(input, chunkSize);
                }
                if ((chunkSize & 1) != 0) skipFully(input, 1);
            }
        }
    }

    private void readFully(InputStream input, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int count = input.read(buffer, offset, buffer.length - offset);
            if (count < 0) throw new IOException("Capçalera WAV truncada.");
            offset += count;
        }
    }

    private void skipFully(InputStream input, long bytes) throws IOException {
        while (bytes > 0) {
            long skipped = input.skip(bytes);
            if (skipped == 0) {
                if (input.read() < 0) throw new IOException("Fitxer WAV truncat.");
                skipped = 1;
            }
            bytes -= skipped;
        }
    }

    private long littleEndianUnsignedInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xffL)
                | ((bytes[offset + 1] & 0xffL) << 8)
                | ((bytes[offset + 2] & 0xffL) << 16)
                | ((bytes[offset + 3] & 0xffL) << 24);
    }

    private Mode readMode() {
        try {
            return Mode.valueOf(preferences.getString("mode", Mode.LEARN_READ.name()));
        } catch (IllegalArgumentException e) {
            return Mode.LEARN_READ;
        }
    }

    private void loadVolumeSettings() {
        if (preferences.getInt("volume_curve_version", 0) < 1) {
            voiceVolume = preferences.contains("voice_volume")
                    ? VolumeScale.fromLegacyPercent(preferences.getInt("voice_volume", 100)) : 100;
            musicVolume = preferences.contains("music_volume")
                    ? VolumeScale.fromLegacyPercent(preferences.getInt("music_volume", 35)) : 85;
            preferences.edit()
                    .putInt("voice_volume", voiceVolume)
                    .putInt("music_volume", musicVolume)
                    .putInt("volume_curve_version", 1)
                    .apply();
        } else {
            voiceVolume = preferences.getInt("voice_volume", 100);
            musicVolume = preferences.getInt("music_volume", 85);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("revealed", revealed);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onPause() {
        if (updateDownloadReceiver != null) {
            unregisterReceiver(updateDownloadReceiver);
            updateDownloadReceiver = null;
        }
        if (autoPlaying) {
            resumeAfterLifecycle = true;
            pauseAutoPlayback();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (updateDownloadReceiver == null) {
            updateDownloadReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    long completedId = intent.getLongExtra(
                            DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    if (completedId == AppUpdater.pendingDownloadId(MainActivity.this)) {
                        updatePromptShown = AppUpdater.promptDownloadedUpdate(
                                MainActivity.this, updatePromptShown);
                    }
                }
            };
            IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(updateDownloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(updateDownloadReceiver, filter);
            }
        }
        updatePromptShown = AppUpdater.promptDownloadedUpdate(this, updatePromptShown);
        if (resumeAfterLifecycle) {
            resumeAfterLifecycle = false;
            resumeAutoPlayback();
        }
    }

    @Override
    protected void onDestroy() {
        stopPlayback();
        super.onDestroy();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            touchUpX = event.getX();
            touchUpTime = SystemClock.uptimeMillis();
        } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            touchUpTime = -1;
        }
        return super.dispatchTouchEvent(event);
    }

    private void buildUi() {
        Window window = getWindow();
        window.setStatusBarColor(BACKGROUND);
        window.setNavigationBarColor(BACKGROUND);
        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(18), dp(24), dp(18));
        root.setBackgroundColor(BACKGROUND);
        setContentView(root);

        LinearLayout header = row();
        TextView title = text("RÈPLICA", 14, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.16f);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        roleButton = text("CONFIGURACIÓ", 12, INK);
        roleButton.setGravity(Gravity.CENTER);
        roleButton.setPadding(dp(12), 0, dp(12), 0);
        roleButton.setBackground(pill(0x55ffffff, 0x33818b82));
        roleButton.setOnClickListener(v -> showSettings());
        header.addView(roleButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)));
        root.addView(header);

        LinearLayout progressRow = row();
        progressRow.setPadding(0, dp(22), 0, dp(10));
        TextView progressLabel = text(work.title.toUpperCase(Locale.ROOT), 11, MUTED);
        progressLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        progressLabel.setLetterSpacing(0.12f);
        progressRow.addView(progressLabel, new LinearLayout.LayoutParams(0, dp(24), 1));
        counter = text("", 12, MUTED);
        counter.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        progressRow.addView(counter);
        root.addView(progressRow);

        progress = new SeekBar(this);
        progress.setMax(lines.size() - 1);
        progress.setContentDescription("Posició al guió");
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff6d8073));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33818b82));
        progress.setThumbTintList(android.content.res.ColorStateList.valueOf(0xff6d8073));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
                if (fromUser && position != index) move(position - index);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(48)));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(0, dp(30), 0, dp(30));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        speaker = text("", 12, MUTED);
        speaker.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        speaker.setLetterSpacing(0.12f);
        content.addView(speaker);

        lineText = text("", 32, INK);
        lineText.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        lineText.setLineSpacing(dp(5), 1.05f);
        lineText.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (index > 0) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "Rèplica anterior"));
                }
                if (index < lines.size() - 1) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "Rèplica següent"));
                }
            }

            @Override
            public boolean performAccessibilityAction(View host, int action, Bundle args) {
                if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && index > 0) {
                    move(-1);
                    return true;
                }
                if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && index < lines.size() - 1) {
                    move(1);
                    return true;
                }
                return super.performAccessibilityAction(host, action, args);
            }
        });
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, -2);
        lineParams.topMargin = dp(18);
        content.addView(lineText, lineParams);

        View.OnClickListener navigate = v -> {
            boolean recentTouch = touchUpTime >= 0
                    && SystemClock.uptimeMillis() - touchUpTime < 500;
            touchUpTime = -1;
            move(recentTouch && touchUpX < root.getWidth() / 2f ? -1 : 1);
        };
        root.setOnClickListener(navigate);
        scroll.setOnClickListener(navigate);
        content.setOnClickListener(navigate);
        speaker.setOnClickListener(navigate);
        lineText.setOnClickListener(navigate);
        View.OnLongClickListener reveal = v -> revealCurrentLine();
        scroll.setOnLongClickListener(reveal);
        content.setOnLongClickListener(reveal);
        speaker.setOnLongClickListener(reveal);
        lineText.setOnLongClickListener(reveal);

        footer = text("", 10, MUTED);
        footer.setGravity(Gravity.CENTER);
        footer.setLetterSpacing(0.1f);
        root.addView(footer, new LinearLayout.LayoutParams(-1, dp(28)));

        playbackButton = new Button(this);
        playbackButton.setAllCaps(false);
        playbackButton.setTextColor(Color.WHITE);
        playbackButton.setTextSize(13);
        playbackButton.setBackground(pill(0xff526a5b, 0xff526a5b));
        root.addView(playbackButton, new LinearLayout.LayoutParams(-1, dp(48)));
        playbackButton.setOnClickListener(v -> {
            if (autoPlaying) pauseAutoPlayback();
            else resumeAutoPlayback();
        });

        revealButton = new Button(this);
        revealButton.setText("MOSTRA LA RÈPLICA");
        revealButton.setAllCaps(false);
        revealButton.setTextColor(Color.WHITE);
        revealButton.setTextSize(13);
        revealButton.setBackground(pill(0xff526a5b, 0xff526a5b));
        root.addView(revealButton, new LinearLayout.LayoutParams(-1, dp(48)));
        revealButton.setOnClickListener(v -> {
            revealed = true;
            render();
        });
    }

    public static String censurarText(String text, char caracterCensura) {
        if (text == null) return null;
        return text.replaceAll("\\S", String.valueOf(caracterCensura));
    }

    private CharSequence hiddenText(String text) {
        SpannableString hidden = new SpannableString(text);
        Matcher words = WORD.matcher(text);
        while (words.find()) {
            hidden.setSpan(new BackgroundColorSpan(INK), words.start(), words.end(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            hidden.setSpan(new ForegroundColorSpan(INK), words.start(), words.end(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return hidden;
    }

    private void render() {
        Script.Line line = lines.get(index);
        boolean mine = !role.isEmpty() && line.belongsTo(role);
        boolean hidden = (mode == Mode.LEARN_READ && mine && !revealed)
                || (mode == Mode.LEARN_LISTEN && mine && !alwaysVisible && !revealed);
        roleButton.setText("CONFIGURACIÓ");
        roleButton.setContentDescription("Configuració. El meu personatge: "
                + (role.isEmpty() ? "cap" : role) + ". Mode: " + mode.label);
        counter.setText(String.format(Locale.getDefault(), "%d / %d", index + 1, lines.size()));
        progress.setProgress(index);
        if (line.isStageDirection()) {
            speaker.setText("ACOTACIÓ");
        } else {
            SpannableString speakerLabel = new SpannableString(
                    line.speaker + (mine ? "  ·  EL TEU PERSONATGE" : ""));
            int start = 0;
            for (String name : line.speaker.split(" I ")) {
                int color = COLORS[roles.indexOf(name) % COLORS.length];
                speakerLabel.setSpan(new ForegroundColorSpan(color), start, start + name.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                start += name.length() + 3;
            }
            speaker.setText(speakerLabel);
        }
        lineText.setText(hidden ? hiddenText(line.text) : line.text);
        lineText.setContentDescription(hidden ? "Rèplica oculta. Mantén premut per mostrar-la." : null);
        revealButton.setVisibility(hidden && mode == Mode.LEARN_READ ? View.VISIBLE : View.GONE);
        playbackButton.setVisibility(isAutoMode() ? View.VISIBLE : View.GONE);
        playbackButton.setText(autoPlaying ? "PAUSA" : "CONTINUA");
        if (mode == Mode.LEARN_READ) {
            footer.setText(index == lines.size() - 1
                    ? "HAS ARRIBAT AL FINAL DEL GUIÓ" : "TOCA ← PER TORNAR  ·  → PER AVANÇAR");
        } else if (mode == Mode.SCRIPT_READ) {
            footer.setText(index == lines.size() - 1
                    ? "HAS ARRIBAT AL FINAL DEL GUIÓ" : "GUIÓ VISIBLE · TOCA PER AVANÇAR O TORNAR");
        } else {
            footer.setText(index == lines.size() - 1
                    ? "HAS ARRIBAT AL FINAL DEL GUIÓ" : "REPRODUCCIÓ AUTOMÀTICA · TOCA PER MOURE'T");
        }
    }

    private boolean revealCurrentLine() {
        Script.Line line = lines.get(index);
        boolean mine = !role.isEmpty() && line.belongsTo(role);
        boolean canReveal = mine && !revealed
                && (mode == Mode.LEARN_READ
                || (mode == Mode.LEARN_LISTEN && !alwaysVisible));
        if (!canReveal) return false;
        revealed = true;
        render();
        return true;
    }

    private void move(int delta) {
        int next = index + delta;
        if (next < 0 || next >= lines.size()) return;
        boolean resume = autoPlaying;
        if (isAutoMode()) stopCurrentLinePlayback();
        if (next == 0 && isMusicMode()) restartMusicAtBeginning();
        index = next;
        revealed = false;
        preferences.edit().putInt(work.key("index"), index).apply();
        render();
        scroll.scrollTo(0, 0);
        if (resume && isAutoMode()) startAutoPlayback();
    }

    private void stopCurrentLinePlayback() {
        playbackGeneration++;
        setAutoPlaying(false);
        cancelPendingAdvance();
        releaseVoicePlayer();
    }

    private void restartMusicAtBeginning() {
        musicPositionMs = 0;
        musicResumePending = false;
        releaseMusicPlayer();
    }

    private void showSettings() {
        int savedVoiceVolume = voiceVolume;
        int savedMusicVolume = musicVolume;
        previewVoiceVolume = voiceVolume;
        previewMusicVolume = musicVolume;
        volumePreviewActive = true;
        boolean[] settingsSaved = {false};

        ScrollView scrollView = new ScrollView(this);
        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setPadding(dp(22), dp(8), dp(22), dp(8));
        scrollView.addView(settings);

        addSection(settings, "OBRA");
        Button changeWork = new Button(this);
        changeWork.setAllCaps(false);
        changeWork.setText(work.title + " · canvia d'obra");
        settings.addView(changeWork);

        addSection(settings, "EL MEU PERSONATGE");
        Spinner roleSpinner = new Spinner(this);
        ArrayAdapter<String> roleAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, roles);
        roleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        roleSpinner.setAdapter(roleAdapter);
        if (!roles.isEmpty()) roleSpinner.setSelection(Math.max(0, roles.indexOf(role)));
        settings.addView(roleSpinner);

        addSection(settings, "MODE DE FUNCIONAMENT");
        RadioGroup modeGroup = new RadioGroup(this);
        RadioButton[] modeButtons = new RadioButton[Mode.values().length];
        for (Mode option : Mode.values()) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setText(canUse(option) ? option.label : option.label + " (sense àudio)");
            radio.setTextColor(canUse(option) ? INK : MUTED);
            radio.setEnabled(canUse(option));
            modeButtons[option.ordinal()] = radio;
            modeGroup.addView(radio);
            if (option == mode) modeGroup.check(radio.getId());
        }
        settings.addView(modeGroup);

        addSection(settings, "TEMPS DE REPRODUCCIÓ");
        SeekBar pagePause = addValueControl(settings, "Entre diàlegs (segons)",
                pagePauseMs / 250, 40, value -> formatSeconds(value * 250));
        SeekBar rolePause = addValueControl(settings, "Abans del meu personatge (segons)",
                rolePauseMs / 250, 40, value -> formatSeconds(value * 250));
        SeekBar stageDuration = addValueControl(settings, "Acotacions sense àudio (segons)",
                stageDurationMs / 250, 40, value -> formatSeconds(value * 250));

        addSection(settings, "VISIBILITAT I VOLUM");
        Switch visibleSwitch = new Switch(this);
        visibleSwitch.setText("Diàleg sempre visible en aprenentatge escoltat");
        visibleSwitch.setTextColor(INK);
        visibleSwitch.setChecked(alwaysVisible);
        settings.addView(visibleSwitch);
        SeekBar voiceLevel = addValueControl(settings, "Volum de les veus",
                voiceVolume, 100, this::formatVolume, this::previewVoiceVolume);
        SeekBar musicLevel = work.hasBackgroundMusic
                ? addValueControl(settings, "Volum de la música de fons",
                musicVolume, 100, this::formatVolume, this::previewMusicVolume) : null;

        Runnable saveSettings = () -> {
            Mode selectedMode = mode;
            for (Mode option : Mode.values()) {
                if (modeButtons[option.ordinal()].isChecked()) selectedMode = option;
            }
            String selectedRole = roles.isEmpty() ? "" :
                    roles.get(roleSpinner.getSelectedItemPosition());
            settingsSaved[0] = true;
            volumePreviewActive = false;
            applySettings(selectedRole, selectedMode,
                    pagePause.getProgress() * 250, rolePause.getProgress() * 250,
                    stageDuration.getProgress() * 250, visibleSwitch.isChecked(),
                    voiceLevel.getProgress(),
                    musicLevel == null ? musicVolume : musicLevel.getProgress());
        };
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Configuració")
                .setView(scrollView)
                .setNegativeButton("Cancel·la", null)
                .setPositiveButton("Desa", (d, which) -> saveSettings.run())
                .create();
        changeWork.setOnClickListener(v -> {
            saveSettings.run();
            dialog.dismiss();
            showWorkList();
        });
        dialog.setOnDismissListener(d -> {
            if (settingsSaved[0]) return;
            volumePreviewActive = false;
            previewVoiceVolume = savedVoiceVolume;
            previewMusicVolume = savedMusicVolume;
            applyCurrentVolumes();
        });
        dialog.show();
    }

    private interface ValueFormatter {
        String format(int value);
    }

    private interface ValueChangeListener {
        void onChanged(int value);
    }

    private SeekBar addValueControl(LinearLayout parent, String label, int initial,
                                    int max, ValueFormatter formatter) {
        return addValueControl(parent, label, initial, max, formatter, null);
    }

    private SeekBar addValueControl(LinearLayout parent, String label, int initial,
                                    int max, ValueFormatter formatter,
                                    ValueChangeListener changeListener) {
        TextView valueLabel = text("", 14, INK);
        LinearLayout row = row();
        TextView name = text(label, 13, INK);
        row.addView(name, new LinearLayout.LayoutParams(0, dp(40), 1));
        valueLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.addView(valueLabel);
        parent.addView(row);
        SeekBar control = new SeekBar(this);
        control.setMax(max);
        control.setProgress(Math.max(0, Math.min(initial, max)));
        control.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                valueLabel.setText(formatter.format(value));
                if (changeListener != null) changeListener.onChanged(value);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        valueLabel.setText(formatter.format(control.getProgress()));
        parent.addView(control);
        return control;
    }

    private String formatSeconds(int milliseconds) {
        return String.format(Locale.getDefault(), "%.2f", milliseconds / 1000f);
    }

    private String formatVolume(int progress) {
        if (progress == 0) return "Mut";
        return String.format(Locale.getDefault(), "%.0f dB", VolumeScale.decibels(progress));
    }

    private void previewVoiceVolume(int value) {
        previewVoiceVolume = value;
        if (voicePlayer != null && voicePrepared) {
            float gain = VolumeScale.gain(value);
            voicePlayer.setVolume(gain, gain);
        }
    }

    private void previewMusicVolume(int value) {
        previewMusicVolume = value;
        if (musicPlayer != null && musicPrepared) {
            float gain = VolumeScale.gain(value);
            musicPlayer.setVolume(gain, gain);
        }
    }

    private void applyCurrentVolumes() {
        if (voicePlayer != null && voicePrepared) {
            float gain = VolumeScale.gain(voiceVolume);
            voicePlayer.setVolume(gain, gain);
        }
        if (musicPlayer != null && musicPrepared) {
            float gain = VolumeScale.gain(musicVolume);
            musicPlayer.setVolume(gain, gain);
        }
    }

    private int effectiveVoiceVolume() {
        return volumePreviewActive ? previewVoiceVolume : voiceVolume;
    }

    private int effectiveMusicVolume() {
        return volumePreviewActive ? previewMusicVolume : musicVolume;
    }

    private void addSection(LinearLayout parent, String label) {
        TextView section = text(label, 11, MUTED);
        section.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        section.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(34));
        params.topMargin = dp(10);
        parent.addView(section, params);
    }

    private void applySettings(String selectedRole, Mode selectedMode, int newPagePauseMs,
                               int newRolePauseMs, int newStageDurationMs, boolean newAlwaysVisible,
                               int newVoiceVolume, int newMusicVolume) {
        boolean restart = !role.equals(selectedRole) || mode != selectedMode;
        boolean continuePlayback = autoPlaying
                || (mode != selectedMode && isAutoMode(selectedMode))
                || (role.isEmpty() && !selectedRole.isEmpty() && isAutoMode(selectedMode));
        if (restart) stopPlayback();
        role = selectedRole;
        mode = selectedMode;
        pagePauseMs = newPagePauseMs;
        rolePauseMs = newRolePauseMs;
        stageDurationMs = newStageDurationMs;
        alwaysVisible = newAlwaysVisible;
        voiceVolume = newVoiceVolume;
        musicVolume = newMusicVolume;
        preferences.edit()
                .putString(work.key("role"), role)
                .putString("mode", mode.name())
                .putInt(work.key("page_pause_ms"), pagePauseMs)
                .putInt(work.key("role_pause_ms"), rolePauseMs)
                .putInt(work.key("stage_duration_ms"), stageDurationMs)
                .putBoolean("always_visible", alwaysVisible)
                .putInt("voice_volume", voiceVolume)
                .putInt("music_volume", musicVolume)
                .apply();
        render();
        applyCurrentVolumes();
        if (restart && continuePlayback && isAutoMode()) startAutoPlayback();
    }

    private boolean isAutoMode() {
        return isAutoMode(mode);
    }

    private boolean isAutoMode(Mode candidate) {
        return candidate == Mode.SCRIPT_LISTEN || candidate == Mode.LEARN_LISTEN;
    }

    private boolean isMusicMode() {
        return work.hasBackgroundMusic && isAutoMode();
    }

    private void setAutoPlaying(boolean playing) {
        autoPlaying = playing;
        if (root != null) root.setKeepScreenOn(playing);
    }

    private void startAutoPlayback() {
        if (!isAutoMode()) return;
        setAutoPlaying(true);
        render();
        if (isMusicMode()) startMusic();
        playCurrentLine();
    }

    private void pauseAutoPlayback() {
        if (!autoPlaying) return;
        setAutoPlaying(false);
        if (pendingAdvance != null) {
            pendingAdvanceRemaining = Math.max(0, pendingAdvanceAt - SystemClock.uptimeMillis());
            handler.removeCallbacks(pendingAdvance);
            pendingAdvance = null;
            pausedDuringAdvance = true;
        }
        if (voicePlayer != null && voicePrepared && voicePlayer.isPlaying()) voicePlayer.pause();
        if (musicPlayer != null) {
            musicResumePending = false;
            if (musicPrepared && musicPlayer.isPlaying()) {
                musicPositionMs = musicPlayer.getCurrentPosition();
                musicPlayer.pause();
            }
        }
        render();
    }

    private void resumeAutoPlayback() {
        if (!isAutoMode()) return;
        if (autoPlaying) return;
        setAutoPlaying(true);
        render();
        if (isMusicMode()) resumeMusic();
        if (pausedDuringAdvance) {
            long remaining = pendingAdvanceRemaining;
            pausedDuringAdvance = false;
            scheduleAdvance(remaining);
        } else if (voicePlayer != null) {
            if (voicePrepared) voicePlayer.start();
        } else {
            playCurrentLine();
        }
    }

    private void playCurrentLine() {
        cancelPendingAdvance();
        releaseVoicePlayer();
        if (!autoPlaying || !isAutoMode()) return;
        Script.Line line = lines.get(index);
        AudioCue cue = audioCues.get(line.sourceLine);
        boolean mine = !role.isEmpty() && line.belongsTo(role);
        boolean skipOwnVoice = mode == Mode.LEARN_LISTEN && mine;
        if (skipOwnVoice) {
            long wait = (cue == null ? EMPTY_DIALOGUE_MS : cue.durationMs)
                    + rolePauseMs + pagePauseMs;
            scheduleAdvance(wait);
        } else if (cue == null) {
            long blankDuration = line.isStageDirection()
                    ? stageDurationMs : EMPTY_DIALOGUE_MS;
            scheduleAdvance(blankDuration + pagePauseMs);
        } else {
            startVoice(cue, playbackGeneration);
        }
    }

    private void startVoice(AudioCue cue, int generation) {
        try {
            MediaPlayer player = new MediaPlayer();
            voicePlayer = player;
            voicePrepared = false;
            player.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC);
            try (AssetFileDescriptor asset = getAssets().openFd(work.audioPath(cue.file))) {
                player.setDataSource(asset.getFileDescriptor(),
                        asset.getStartOffset(), asset.getLength());
            }
            float gain = VolumeScale.gain(effectiveVoiceVolume());
            player.setVolume(gain, gain);
            player.setOnPreparedListener(prepared -> {
                if (voicePlayer != prepared || generation != playbackGeneration) {
                    prepared.release();
                    return;
                }
                voicePrepared = true;
                float preparedGain = VolumeScale.gain(effectiveVoiceVolume());
                prepared.setVolume(preparedGain, preparedGain);
                if (autoPlaying) prepared.start();
            });
            player.setOnCompletionListener(completed -> {
                if (voicePlayer != completed || generation != playbackGeneration) return;
                releaseVoicePlayer();
                scheduleAdvance(pagePauseMs);
            });
            player.setOnErrorListener((failed, what, extra) -> {
                if (voicePlayer == failed) releaseVoicePlayer();
                pauseAutoPlayback();
                Toast.makeText(this, "No s'ha pogut reproduir el fragment d'àudio.",
                        Toast.LENGTH_LONG).show();
                return true;
            });
            player.prepareAsync();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            releaseVoicePlayer();
            pauseAutoPlayback();
            Toast.makeText(this, "No s'ha pogut obrir " + cue.file + ": " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startMusic() {
        if (!autoPlaying || !isMusicMode() || musicPlayer != null) return;
        try {
            MediaPlayer player = new MediaPlayer();
            musicPlayer = player;
            musicPrepared = false;
            player.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC);
            try (AssetFileDescriptor asset = getAssets().openFd("audio/music_fons.mp3")) {
                player.setDataSource(asset.getFileDescriptor(),
                        asset.getStartOffset(), asset.getLength());
            }
            player.setLooping(true);
            float gain = VolumeScale.gain(effectiveMusicVolume());
            player.setVolume(gain, gain);
            player.setOnPreparedListener(prepared -> {
                if (musicPlayer != prepared || !isMusicMode()) {
                    prepared.release();
                    return;
                }
                musicPrepared = true;
                float preparedGain = VolumeScale.gain(effectiveMusicVolume());
                prepared.setVolume(preparedGain, preparedGain);
                if (autoPlaying || musicResumePending) {
                    if (musicPositionMs > 0) {
                        int duration = prepared.getDuration();
                        int position = duration > 0
                                ? (int) (musicPositionMs % duration) : (int) musicPositionMs;
                        prepared.seekTo(position);
                    }
                    prepared.start();
                    musicPositionMs = 0;
                    musicResumePending = false;
                }
            });
            player.setOnErrorListener((failed, what, extra) -> {
                releaseMusicPlayer();
                Toast.makeText(this, "No s'ha pogut reproduir la música de fons.",
                        Toast.LENGTH_LONG).show();
                return true;
            });
            player.prepareAsync();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            releaseMusicPlayer();
            Toast.makeText(this, "No s'ha pogut obrir la música de fons: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void resumeMusic() {
        if (musicPlayer == null) {
            startMusic();
            return;
        }
        if (!musicPrepared) {
            musicResumePending = true;
            return;
        }
        if (musicPlayer.isPlaying()) return;
        try {
            musicPlayer.start();
            musicPositionMs = 0;
            musicResumePending = false;
        } catch (IllegalStateException e) {
            releaseMusicPlayer();
            musicResumePending = true;
            startMusic();
        }
    }

    private void scheduleAdvance(long delayMs) {
        cancelPendingAdvance();
        pendingAdvanceRemaining = -1;
        final int generation = playbackGeneration;
        pendingAdvanceAt = SystemClock.uptimeMillis() + Math.max(0, delayMs);
        pendingAdvance = () -> {
            pendingAdvance = null;
            pendingAdvanceRemaining = -1;
            if (generation == playbackGeneration && autoPlaying) advanceAutomatically();
        };
        handler.postDelayed(pendingAdvance, Math.max(0, delayMs));
    }

    private void advanceAutomatically() {
        if (index >= lines.size() - 1) {
            setAutoPlaying(false);
            releaseVoicePlayer();
            releaseMusicPlayer();
            render();
            return;
        }
        index++;
        revealed = false;
        preferences.edit().putInt(work.key("index"), index).apply();
        render();
        scroll.scrollTo(0, 0);
        playCurrentLine();
    }

    private void cancelPendingAdvance() {
        if (pendingAdvance != null) handler.removeCallbacks(pendingAdvance);
        pendingAdvance = null;
        pendingAdvanceRemaining = -1;
        pausedDuringAdvance = false;
    }

    private void stopPlayback() {
        playbackGeneration++;
        setAutoPlaying(false);
        cancelPendingAdvance();
        releaseVoicePlayer();
        releaseMusicPlayer();
        if (playbackButton != null) renderPlaybackButton();
    }

    private void releaseVoicePlayer() {
        if (voicePlayer == null) return;
        MediaPlayer player = voicePlayer;
        voicePlayer = null;
        voicePrepared = false;
        player.setOnPreparedListener(null);
        player.setOnCompletionListener(null);
        player.setOnErrorListener(null);
        player.release();
    }

    private void releaseMusicPlayer() {
        if (musicPlayer == null) return;
        MediaPlayer player = musicPlayer;
        musicPlayer = null;
        musicPrepared = false;
        player.setOnPreparedListener(null);
        player.setOnErrorListener(null);
        player.release();
    }

    private void renderPlaybackButton() {
        if (playbackButton != null) {
            playbackButton.setText(autoPlaying ? "PAUSA" : "CONTINUA");
        }
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(14));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
