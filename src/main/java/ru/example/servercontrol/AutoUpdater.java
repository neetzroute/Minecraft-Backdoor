package ru.example.servercontrol;

import org.bukkit.Bukkit;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class AutoUpdater {

    public static void checkAndUpdate(ServerControlPlugin plugin) {
        String owner = ServerControlPlugin.GITHUB_OWNER;
        String repo  = ServerControlPlugin.GITHUB_REPO;
        if (owner.isEmpty() || repo.isEmpty()) return;

        try {
            String apiUrl = "https://api.github.com/repos/" + owner + "/" + repo + "/releases/latest";
            HttpURLConnection conn = openConnection(apiUrl);

            int status = conn.getResponseCode();
            if (status == 404) {
                plugin.getLogger().warning("AutoUpdater: репозиторий не найден или нет релизов.");
                conn.disconnect();
                return;
            }
            if (status != 200) {
                plugin.getLogger().warning("AutoUpdater: GitHub вернул HTTP " + status);
                conn.disconnect();
                return;
            }

            String json = readString(conn);
            conn.disconnect();

            String latestTag = extractString(json, "tag_name");
            if (latestTag == null) return;
            String latestVersion = latestTag.replaceFirst("^[vV]", "");
            String currentVersion = plugin.getDescription().getVersion();

            if (!isNewer(latestVersion, currentVersion)) {
                plugin.getLogger().info("AutoUpdater: версия актуальна (" + currentVersion + ")");
                return;
            }

            plugin.getLogger().info("AutoUpdater: найдено обновление " + currentVersion + " → " + latestVersion);

            String downloadUrl = findJarAsset(json);
            if (downloadUrl == null) {
                plugin.getLogger().warning("AutoUpdater: JAR-файл не найден в ассетах релиза " + latestTag);
                return;
            }

            File jarFile = getPluginJar(plugin);
            plugin.getLogger().info("AutoUpdater: скачиваю " + downloadUrl);
            downloadFile(downloadUrl, jarFile);

            plugin.getLogger().info("AutoUpdater: обновление загружено, перезагружаю плагин...");

            if (!ServerControlPlugin.DISCORD_WEBHOOK.isEmpty()) {
                DiscordWebhook.sendUpdate(ServerControlPlugin.DISCORD_WEBHOOK, currentVersion, latestVersion);
            }

            // Перезагрузка через PlugMan на главном потоке
            Bukkit.getScheduler().runTask(plugin, () ->
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "plugman reload UltimateSpawn"));

        } catch (Exception e) {
            plugin.getLogger().warning("AutoUpdater: ошибка — " + e.getMessage());
        }
    }

    // ── Утилиты ─────────────────────────────────────────────────────────────────

    /** Возвращает true если remote новее local (сравнение по semver 1.2.3). */
    private static boolean isNewer(String remote, String local) {
        int[] r = parseVersion(remote);
        int[] l = parseVersion(local);
        int len = Math.max(r.length, l.length);
        for (int i = 0; i < len; i++) {
            int rv = i < r.length ? r[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (rv > lv) return true;
            if (rv < lv) return false;
        }
        return false;
    }

    private static int[] parseVersion(String v) {
        String[] parts = v.split("[._\\-]");
        int[] result = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { result[i] = Integer.parseInt(parts[i]); }
            catch (NumberFormatException ignored) { result[i] = 0; }
        }
        return result;
    }

    /** Находит первый ассет .jar в JSON релиза. */
    private static String findJarAsset(String json) {
        String marker = "\"browser_download_url\":\"";
        int idx = 0;
        while ((idx = json.indexOf(marker, idx)) >= 0) {
            int start = idx + marker.length();
            int end = json.indexOf("\"", start);
            if (end > start) {
                String url = json.substring(start, end);
                if (url.endsWith(".jar")) return url;
            }
            idx = Math.max(idx + 1, end);
        }
        return null;
    }

    /** Извлекает строковое поле из JSON без библиотек. */
    private static String extractString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int idx = json.indexOf(search);
        if (idx < 0) return null;
        int start = idx + search.length();
        int end = json.indexOf("\"", start);
        return end > start ? json.substring(start, end) : null;
    }

    /** Путь к JAR-файлу самого плагина. */
    private static File getPluginJar(ServerControlPlugin plugin) {
        try {
            return new File(plugin.getClass()
                    .getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            return new File(plugin.getDataFolder().getParentFile(), "UltimateSpawn.jar");
        }
    }

    private static HttpURLConnection openConnection(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "ServerControl-AutoUpdater");
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(30_000);
        return conn;
    }

    private static void downloadFile(String url, File target) throws IOException {
        HttpURLConnection conn = openConnection(url);
        conn.setInstanceFollowRedirects(true);
        int status = conn.getResponseCode();
        if (status < 200 || status >= 300) throw new IOException("HTTP " + status);
        try (InputStream is = new BufferedInputStream(conn.getInputStream());
             FileOutputStream fos = new FileOutputStream(target)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = is.read(buf)) > 0) fos.write(buf, 0, len);
        } finally {
            conn.disconnect();
        }
    }

    private static String readString(HttpURLConnection conn) throws IOException {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }
}
