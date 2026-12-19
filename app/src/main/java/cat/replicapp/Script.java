package cat.replicapp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Script {
    private static final Pattern LINE = Pattern.compile(
            "^([\\p{Lu}\\p{M}0-9 -]+?)\\s*(\\([^)]*\\))?:\\s*(.+)$");

    static final class Line {
        final int sourceLine;
        final String speaker;
        final String text;

        Line(int sourceLine, String speaker, String text) {
            this.sourceLine = sourceLine;
            this.speaker = speaker;
            this.text = text;
        }

        boolean isStageDirection() {
            return speaker.isEmpty();
        }

        boolean belongsTo(String role) {
            if (isStageDirection()) return false;
            for (String name : speaker.split(" I ")) {
                if (name.equals(role)) return true;
            }
            return false;
        }
    }

    static List<Line> read(Reader input) throws IOException {
        List<Line> lines = new ArrayList<>();
        BufferedReader reader = new BufferedReader(input);
        String raw;
        int sourceLine = 0;
        while ((raw = reader.readLine()) != null) {
            sourceLine++;
            raw = raw.trim();
            if (raw.isEmpty()) continue;
            Matcher match = LINE.matcher(raw);
            if (match.matches()) {
                String direction = match.group(2) == null ? "" : match.group(2) + " ";
                lines.add(new Line(sourceLine, match.group(1).trim(),
                        direction + match.group(3).trim()));
            } else {
                lines.add(new Line(sourceLine, "", raw));
            }
        }
        if (lines.isEmpty()) throw new IOException("El guió és buit.");
        return lines;
    }

    static int migrateDialogueIndex(List<Line> lines, int oldIndex) {
        int dialogueIndex = 0;
        int lastDialogue = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).isStageDirection()) {
                lastDialogue = i;
                if (dialogueIndex++ == oldIndex) return i;
            }
        }
        return lastDialogue;
    }

    static List<String> roles(List<Line> lines) {
        Set<String> names = new LinkedHashSet<>();
        for (Line line : lines) {
            if (line.isStageDirection()) continue;
            for (String name : line.speaker.split(" I ")) names.add(name);
        }
        return new ArrayList<>(names);
    }
}
