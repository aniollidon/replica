package cat.replicapp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class Work {
    final String id;
    final String title;
    final boolean hasAudio;
    final boolean hasBackgroundMusic;

    Work(String id, String title, boolean hasAudio, boolean hasBackgroundMusic) {
        this.id = id;
        this.title = title;
        this.hasAudio = hasAudio;
        this.hasBackgroundMusic = hasBackgroundMusic;
    }

    String scriptPath() {
        return "works/" + id + "/guio.txt";
    }

    String audioIndexPath() {
        return "works/" + id + "/audio/index.json";
    }

    String audioPath(String file) {
        return "works/" + id + "/audio/" + file;
    }

    String key(String name) {
        return id + "." + name;
    }

    interface AudioCheck {
        boolean exists(String path);
    }

    static List<Work> parse(String json, AudioCheck audioCheck) throws IOException {
        List<Work> works = new ArrayList<>();
        try {
            JSONArray array = new JSONObject(json).getJSONArray("works");
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                String id = item.getString("id");
                Work work = new Work(id, item.getString("title"), false,
                        item.optBoolean("backgroundMusic", false));
                works.add(new Work(id, work.title, audioCheck.exists(work.audioIndexPath()),
                        work.hasBackgroundMusic));
            }
        } catch (JSONException e) {
            throw new IOException("La llista d'obres no és vàlida.", e);
        }
        if (works.isEmpty()) throw new IOException("No hi ha cap obra.");
        return works;
    }
}
