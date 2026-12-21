package com.fsrecomp.forgottensands;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Step 39: tells the player about a newer version on the project's GitHub Releases and installs it from the app.
 * Talks to GitHub only (no account, nothing about the player is sent), at most once a day and only on the start
 * screen, never while playing. The APK is streamed into an Android PackageInstaller session while its SHA-256 is
 * computed; a hash that differs from the release's is never installed. The session takes only this app's own package
 * name, and Android itself takes only an APK signed with the key of the one installed. The setting check_updates =
 * false (Settings, "Look for updates") turns the daily check off.
 */
final class Updater {
    static final String LATEST = "https://api.github.com/repos/iCleyvin/ForgottenSands/releases/latest";
    static final String APK_NAME = "ForgottenSands-Mali.apk";
    static final String INSTALL_RESULT = "com.fsrecomp.forgottensands.UPDATE_INSTALLED";
    private static final long DAY_MS = 20L * 60 * 60 * 1000; // a little under a day: the same hour each day still checks
    private static final int TIMEOUT_MS = 15000;
    private static final Pattern SHA256_LINE = Pattern.compile("SHA-256:\\s*`?([0-9a-fA-F]{64})");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");

    /** A newer version: what the player is told and what is downloaded. */
    static final class Release {
        final String tag, version, notes, apkUrl, sha256;
        final long size;

        Release(String tag, String version, String notes, String apkUrl, String sha256, long size) {
            this.tag = tag; this.version = version; this.notes = notes; this.apkUrl = apkUrl; this.sha256 = sha256; this.size = size;
        }
    }

    interface Progress { void at(long done, long total); }

    private Updater() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    /** The daily check is due (and the player has not turned it off). */
    static boolean due(Context c, GameSettings settings) {
        if ("false".equals(settings.get("check_updates", "true"))) return false;
        return System.currentTimeMillis() - prefs(c).getLong("last_check", 0) > DAY_MS;
    }

    static void skip(Context c, Release r) {
        prefs(c).edit().putString("skipped", r.tag).apply();
    }

    /**
     * The release newer than this app, or null. Network: never on the UI thread. {@code anyway}: the player asked, so a
     * version they chose not to hear about is offered again.
     */
    static Release newer(Context c, boolean anyway) throws Exception {
        prefs(c).edit().putLong("last_check", System.currentTimeMillis()).apply();
        JSONObject latest = new JSONObject(readLatest(c));
        if (latest.optBoolean("draft") || latest.optBoolean("prerelease")) return null;
        String tag = latest.getString("tag_name");
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        if (compareVersions(version, ownVersion(c)) <= 0) return null;
        if (!anyway && tag.equals(prefs(c).getString("skipped", ""))) return null;
        JSONArray assets = latest.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (!APK_NAME.equals(a.optString("name"))) continue;
            String body = latest.optString("body", "");
            String sha = a.optString("digest", "").startsWith("sha256:") ? a.optString("digest").substring(7) : shaInNotes(body);
            // no hash to check it against: never installed from here. The daily check stays quiet; asked, it says why.
            if (sha == null) return notOffered(c, anyway, c.getString(R.string.update_no_hash, version));
            return new Release(tag, version, notesFor(body, Locale.getDefault().getLanguage()), a.getString("browser_download_url"), sha.toLowerCase(Locale.ROOT), a.optLong("size"));
        }
        return notOffered(c, anyway, c.getString(R.string.update_no_apk, version));
    }

    /** What the player is told instead of an update: a message already in their language. */
    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }

    private static Release notOffered(Context c, boolean asked, String why) throws Failure {
        android.util.Log.w("FSRecomp", "update not offered: " + why);
        if (asked) throw new Failure(why);
        return null;
    }

    /** Why talking to GitHub or downloading failed, in the player's language, with the exact cause. */
    static String describe(Context c, Exception e) {
        if (e instanceof Failure) return e.getMessage();
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException || e instanceof java.net.NoRouteToHostException)
            return c.getString(R.string.update_no_internet, String.valueOf(e.getMessage()));
        if (e instanceof java.net.SocketTimeoutException) return c.getString(R.string.update_timeout);
        if (e instanceof javax.net.ssl.SSLException) return c.getString(R.string.update_secure, String.valueOf(e.getMessage()));
        if (e instanceof org.json.JSONException) return c.getString(R.string.update_bad_answer, String.valueOf(e.getMessage()));
        String message = e.getMessage();
        if (message != null && message.contains("ENOSPC")) return c.getString(R.string.update_space);
        return c.getString(R.string.update_failed, e.getClass().getSimpleName() + (message == null ? "" : ": " + message));
    }

    /** GitHub's answer, or the reason it gave none: 403 and 429 mean too many questions from this network for now. */
    private static void checkAnswer(Context c, HttpURLConnection http) throws IOException, Failure {
        int code = http.getResponseCode();
        if (code == HttpURLConnection.HTTP_OK) return;
        if (code == 403 || code == 429) throw new Failure(c.getString(R.string.update_rate, code));
        throw new Failure(c.getString(R.string.update_http, code, String.valueOf(http.getResponseMessage())));
    }

    /** Test builds (package name ending in .prueba) read files/update_test.json, if there is one, instead of GitHub. */
    private static String readLatest(Context c) throws IOException, Failure {
        File test = new File(c.getExternalFilesDir(null), "update_test.json");
        if (c.getPackageName().endsWith(".prueba") && test.isFile()) {
            try (InputStream in = new FileInputStream(test)) {
                return new String(readAll(in), StandardCharsets.UTF_8);
            }
        }
        HttpURLConnection http = (HttpURLConnection) open(LATEST, c);
        http.setRequestProperty("Accept", "application/vnd.github+json");
        checkAnswer(c, http);
        try (InputStream in = http.getInputStream()) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } finally {
            http.disconnect();
        }
    }

    private static URLConnection open(String url, Context c) throws IOException {
        URLConnection u = new URL(url).openConnection();
        u.setConnectTimeout(TIMEOUT_MS);
        u.setReadTimeout(TIMEOUT_MS);
        u.setRequestProperty("User-Agent", "ForgottenSands-Mali/" + ownVersion(c));
        return u;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        return out.toByteArray();
    }

    static String ownVersion(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionName == null ? "0" : p.versionName;
        } catch (Exception e) { // its own package is always there; "0" only makes any release look newer
            return "0";
        }
    }

    /** Compares the numbers in two versions in order: 1.4.8-mali.11 is newer than 1.4.8-mali.9 and older than 1.4.9-mali.1. */
    static int compareVersions(String a, String b) {
        List<Long> x = numbers(a), y = numbers(b);
        for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
            long p = i < x.size() ? x.get(i) : 0, q = i < y.size() ? y.get(i) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static List<Long> numbers(String v) {
        List<Long> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\d+").matcher(v);
        while (m.find()) out.add(Long.parseLong(m.group()));
        return out;
    }

    private static String shaInNotes(String body) {
        Matcher m = SHA256_LINE.matcher(body);
        return m.find() ? m.group(1) : null;
    }

    /**
     * What is new, from the release notes: they are written in English, then Spanish, the parts split by "---" lines.
     * Only the list of changes is shown (the lines that start with "- "), without Markdown.
     */
    static String notesFor(String body, String language) {
        String[] parts = body.replace("\r", "").split("\n---+\n");
        String part = parts.length > 1 && "es".equals(language) ? parts[1] : parts[0];
        StringBuilder out = new StringBuilder();
        for (String line : part.split("\n")) {
            if (!line.startsWith("- ")) continue;
            String plain = LINK.matcher(line.substring(2)).replaceAll("$1").replace("**", "").replace("`", "");
            out.append(out.length() == 0 ? "" : "\n\n").append("• ").append(plain.trim());
        }
        return out.toString();
    }

    /**
     * Downloads the release straight into an install session and hands it to Android, which asks the player to confirm
     * (the answer comes to {@link #INSTALL_RESULT}). Returns null, or what went wrong in the player's language.
     */
    static String downloadAndInstall(Context c, Release r, Progress progress, AtomicBoolean cancelled) {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName()); // only an update of this app is taken
        if (r.size > 0) params.setSize(r.size);
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = -1;
        try {
            id = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(id)) {
                URLConnection from = open(r.apkUrl, c);
                if (from instanceof HttpURLConnection) checkAnswer(c, (HttpURLConnection) from);
                long[] got = new long[2];
                String hash = copyInto(session, from, r.size, progress, cancelled, got);
                if (cancelled.get()) { session.abandon(); return null; }
                if (got[1] > 0 && got[0] != got[1]) {
                    session.abandon();
                    return c.getString(R.string.update_cut, android.text.format.Formatter.formatFileSize(c, got[0]), android.text.format.Formatter.formatFileSize(c, got[1]));
                }
                if (!hash.equals(r.sha256)) { session.abandon(); return c.getString(R.string.update_bad_download); }
                Intent result = new Intent(INSTALL_RESULT).setPackage(c.getPackageName());
                PendingIntent sender = PendingIntent.getBroadcast(c, id, result, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                session.commit(sender.getIntentSender());
                return null;
            }
        } catch (Exception e) {
            android.util.Log.e("FSRecomp", "update failed", e);
            // the session is only a half-written download: if Android cannot drop it, it drops it itself later
            if (id >= 0) try { installer.abandonSession(id); } catch (Exception ignored) { }
            return describe(c, e);
        }
    }

    /** Streams the download into the session; returns its SHA-256 in hex. */
    private static String copyInto(PackageInstaller.Session session, URLConnection from, long size, Progress progress, AtomicBoolean cancelled, long[] got) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long done = 0, total = from.getContentLengthLong() > 0 ? from.getContentLengthLong() : size;
        try (InputStream in = from.getInputStream(); OutputStream out = session.openWrite("base.apk", 0, total > 0 ? total : -1)) {
            byte[] b = new byte[1 << 16];
            for (int n; !cancelled.get() && (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                sha.update(b, 0, n);
                done += n;
                progress.at(done, total);
            }
            session.fsync(out);
        }
        got[0] = done;
        got[1] = total;
        StringBuilder hex = new StringBuilder();
        for (byte x : sha.digest()) hex.append(String.format(Locale.ROOT, "%02x", x));
        return hex.toString();
    }
}
