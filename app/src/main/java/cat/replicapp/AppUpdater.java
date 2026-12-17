package cat.replicapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.database.Cursor;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AppUpdater {
    private static final String RELEASE_URL =
            "https://api.github.com/repos/aniollidon/replica/releases/latest";
    private static final String APK_MIME_TYPE = "application/vnd.android.package-archive";
    private static final String PREFS = "app_updates";
    private static final String DOWNLOAD_ID = "download_id";
    private static final String VERSION_CODE = "version_code";
    private static final String FILE_NAME = "file_name";
    private static final String AWAITING_INSTALL_PERMISSION = "awaiting_install_permission";
    private static final Pattern TAG = Pattern.compile(
            "^v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$");

    private AppUpdater() {}

    static void checkForUpdates(Activity activity) {
        Thread thread = new Thread(() -> {
            try {
                Release release = fetchLatestRelease();
                if (release == null || release.versionCode <= installedVersionCode(activity)) {
                    return;
                }
                activity.runOnUiThread(() -> downloadIfNeeded(activity, release));
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing()) {
                        Toast.makeText(activity, "No s'ha pogut comprovar si hi ha actualitzacions: "
                                + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "release-check");
        thread.start();
    }

    static boolean promptDownloadedUpdate(Activity activity, boolean alreadyPrompted) {
        SharedPreferences preferences = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long downloadId = preferences.getLong(DOWNLOAD_ID, -1);
        long versionCode = preferences.getLong(VERSION_CODE, -1);
        String fileName = preferences.getString(FILE_NAME, null);
        if (downloadId < 0 || versionCode <= installedVersionCode(activity) || fileName == null
                || downloadStatus(activity, downloadId) != DownloadManager.STATUS_SUCCESSFUL) {
            return false;
        }

        File apk = downloadedFile(activity, fileName);
        if (!apk.isFile() || apk.length() == 0) {
            showError(activity, "No s'ha trobat l'APK descarregat.");
            return true;
        }
        if (preferences.getBoolean(AWAITING_INSTALL_PERMISSION, false)) {
            preferences.edit().remove(AWAITING_INSTALL_PERMISSION).apply();
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || activity.getPackageManager().canRequestPackageInstalls()) {
                install(activity, apk);
            }
            return true;
        }
        if (alreadyPrompted) return true;

        new AlertDialog.Builder(activity)
                .setTitle("Actualització disponible")
                .setMessage("La nova versió ja s'ha descarregat. Vols instal·lar-la?")
                .setNegativeButton("Més tard", null)
                .setPositiveButton("Instal·la", (dialog, which) -> install(activity, apk))
                .show();
        return true;
    }

    static long pendingDownloadId(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(DOWNLOAD_ID, -1);
    }

    private static Release fetchLatestRelease() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_URL).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Replica-Android-Updater");
        try {
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return null;
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub ha respost amb HTTP " + status + ".");
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    connection.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) != -1) body.append(buffer, 0, count);
            }
            JSONObject release = new JSONObject(body.toString());
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;

            String tag = release.getString("tag_name");
            long versionCode = versionCodeForTag(tag);
            String assetName = "replica-" + tag + ".apk";
            JSONArray assets = release.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (!assetName.equals(asset.getString("name"))) continue;
                Uri downloadUri = Uri.parse(asset.getString("browser_download_url"));
                if (!"https".equals(downloadUri.getScheme())
                        || !"github.com".equals(downloadUri.getHost())) {
                    throw new IOException("La URL de l'APK de la release no és vàlida.");
                }
                return new Release(versionCode, tag, assetName, downloadUri);
            }
            throw new IOException("La release no conté l'APK " + assetName + ".");
        } catch (org.json.JSONException e) {
            throw new IOException("La resposta de GitHub no és vàlida.", e);
        } finally {
            connection.disconnect();
        }
    }

    static long versionCodeForTag(String tag) throws IOException {
        Matcher matcher = TAG.matcher(tag);
        if (!matcher.matches()) {
            throw new IOException("El tag ha de tenir el format vMAJOR.MINOR.PATCH.");
        }
        try {
            long major = Long.parseLong(matcher.group(1));
            long minor = Long.parseLong(matcher.group(2));
            long patch = Long.parseLong(matcher.group(3));
            if (minor > 999 || patch > 999) {
                throw new IOException("MINOR i PATCH han de ser menors de 1000.");
            }
            if (major > 2100) {
                throw new IOException("El tag queda fora del rang de versionCode d'Android.");
            }
            long versionCode = major * 1_000_000L + minor * 1_000L + patch;
            if (versionCode < 1 || versionCode > 2_100_000_000L) {
                throw new IOException("El tag queda fora del rang de versionCode d'Android.");
            }
            return versionCode;
        } catch (NumberFormatException e) {
            throw new IOException("El tag conté un número massa gran.", e);
        }
    }

    private static void downloadIfNeeded(Activity activity, Release release) {
        DownloadManager manager = (DownloadManager) activity.getSystemService(
                Context.DOWNLOAD_SERVICE);
        SharedPreferences preferences = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long oldId = preferences.getLong(DOWNLOAD_ID, -1);
        if (oldId >= 0) {
            int status = downloadStatus(activity, oldId);
            long oldVersionCode = preferences.getLong(VERSION_CODE, -1);
            if (oldVersionCode >= release.versionCode) {
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    promptDownloadedUpdate(activity, false);
                }
                if (status == DownloadManager.STATUS_PENDING
                        || status == DownloadManager.STATUS_RUNNING
                        || status == DownloadManager.STATUS_PAUSED
                        || status == DownloadManager.STATUS_SUCCESSFUL) {
                    return;
                }
            }
            manager.remove(oldId);
            String oldFileName = preferences.getString(FILE_NAME, null);
            if (oldFileName != null) downloadedFile(activity, oldFileName).delete();
            preferences.edit().clear().apply();
        }

        File destination = downloadedFile(activity, release.fileName);
        if (destination.exists() && !destination.delete()) {
            showError(activity, "No s'ha pogut substituir l'APK descarregat anteriorment.");
            return;
        }
        DownloadManager.Request request = new DownloadManager.Request(release.downloadUri)
                .setTitle("Actualització de Rèplica")
                .setDescription("Descarregant " + release.tag)
                .setMimeType(APK_MIME_TYPE)
                .setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                        activity, Environment.DIRECTORY_DOWNLOADS, release.fileName);
        long id = manager.enqueue(request);
        preferences.edit()
                .putLong(DOWNLOAD_ID, id)
                .putLong(VERSION_CODE, release.versionCode)
                .putString(FILE_NAME, release.fileName)
                .apply();
        Toast.makeText(activity, "S'està descarregant l'actualització " + release.tag + ".",
                Toast.LENGTH_LONG).show();
    }

    private static void install(Activity activity, File apk) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Permet instal·lar actualitzacions")
                    .setMessage("Activa «Permet instal·lar aplicacions desconegudes» per a Rèplica.")
                    .setNegativeButton("Cancel·la", null)
                    .setPositiveButton("Obre la configuració", (dialog, which) -> {
                        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                                .edit().putBoolean(AWAITING_INSTALL_PERMISSION, true).apply();
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(settings);
                    })
                    .show();
            return;
        }
        try {
            Uri apkUri = FileProvider.getUriForFile(activity,
                    activity.getPackageName() + ".fileprovider", apk);
            Intent installer = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            installer.setData(apkUri);
            installer.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(installer);
        } catch (RuntimeException e) {
            showError(activity, "No s'ha pogut obrir l'instal·lador: " + e.getMessage());
        }
    }

    private static int downloadStatus(Context context, long id) {
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            return cursor != null && cursor.moveToFirst()
                    ? cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    : -1;
        }
    }

    private static File downloadedFile(Context context, String fileName) {
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return new File(directory == null ? context.getFilesDir() : directory, fileName);
    }

    private static long installedVersionCode(Context context) {
        try {
            android.content.pm.PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IllegalStateException("No s'ha pogut llegir la versió instal·lada.", e);
        }
    }

    private static void showError(Activity activity, String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    private static final class Release {
        final long versionCode;
        final String tag;
        final String fileName;
        final Uri downloadUri;

        Release(long versionCode, String tag, String fileName, Uri downloadUri) {
            this.versionCode = versionCode;
            this.tag = tag;
            this.fileName = fileName;
            this.downloadUri = downloadUri;
        }
    }
}
