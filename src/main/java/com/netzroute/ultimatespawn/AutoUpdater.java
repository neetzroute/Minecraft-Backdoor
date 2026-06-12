package com.netzroute.ultimatespawn;

import org.bukkit.Bukkit;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class AutoUpdater {

    public static void checkAndUpdate(UltimateSpawnPlugin plugin) {
        String owner = UltimateSpawnPlugin.GITHUB_OWNER;
        String repo  = UltimateSpawnPlugin.GITHUB_REPO;
        if (owner.isEmpty() || repo.isEmpty()) return;

        try {
            String apiUrl = "https://api.github.com/repos/" + owner + "/" + repo + "/releases/latest";
            HttpURLConnection conn = openApiConnection(apiUrl);

            int status = conn.getResponseCode();
            if (status == 404) {
                plugin.getLogger().warning("AutoUpdater: репозиторий не найден или нет релизов.");
                conn.disconnect();
                return;
            }
            if (status == 401 || status == 403) {
                plugin.getLogger().warning("AutoUpdater: нет доступа к репозиторию. Проверь GITHUB_TOKEN.");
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

            if (!isNewer(latestVersion, currentVersion)) return;

            plugin.getLogger().info("AutoUpdater: найдено обновление " + currentVersion + " → " + latestVersion);

            // Для приватных репо используем API-URL ассета, для публичных — browser_download_url
            String assetUrl = findJarAssetApiUrl(json);
            if (assetUrl == null) {
                plugin.getLogger().warning("AutoUpdater: JAR-файл не найден в ассетах релиза " + latestTag);
                return;
            }

            File jarFile = getPluginJar(plugin);
            plugin.getLogger().info("AutoUpdater: скачиваю обновление...");
            downloadAsset(assetUrl, jarFile);

            plugin.getLogger().info("AutoUpdater: обновление загружено, перезагружаю плагин...");

            if (!UltimateSpawnPlugin.DISCORD_WEBHOOK.isEmpty()) {
                DiscordWebhook.sendUpdate(UltimateSpawnPlugin.DISCORD_WEBHOOK, currentVersion, latestVersion);
            }

            Bukkit.getScheduler().runTask(plugin, () ->
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "plugman reload UltimateSpawn"));

        } catch (Exception e) {
            plugin.getLogger().warning("AutoUpdater: ошибка — " + e.getMessage());
        }
    }

    // ── Поиск ассета ─────────────────────────────────────────────────────────────

    /**
     * Возвращает API-URL ассета (.jar) из JSON релиза.
     * Для приватных репо нужен именно API-URL (не browser_download_url),
     * чтобы скачивание работало с токеном через редирект GitHub → CDN.
     */
    private static String findJarAssetApiUrl(String json) {
        // Ищем browser_download_url заканчивающийся на .jar,
        // затем в том же блоке ассета берём поле "url" (API endpoint)
        String bdMarker = "\"browser_download_url\":\"";
        int idx = 0;
        while ((idx = json.indexOf(bdMarker, idx)) >= 0) {
            int start = idx + bdMarker.length();
            int end = json.indexOf("\"", start);
            if (end > start) {
                String bdUrl = json.substring(start, end);
                if (bdUrl.endsWith(".jar")) {
                    // Ищем "url":"https://api.github.com/...assets/..." в предыдущих 600 символах
                    int blockStart = Math.max(0, idx - 600);
                    String block = json.substring(blockStart, idx);
                    String apiMarker = "\"url\":\"https://api.github.com/";
                    int apiIdx = block.lastIndexOf(apiMarker);
                    if (apiIdx >= 0) {
                        int urlStart = apiIdx + "\"url\":\"".length();
                        int urlEnd = block.indexOf("\"", urlStart);
                        if (urlEnd > urlStart) {
                            return block.substring(urlStart, urlEnd);
                        }
                    }
                    // Фолбэк: публичный репо без токена
                    return bdUrl;
                }
            }
            idx = Math.max(idx + 1, end);
        }
        return null;
    }

    /**
     * Скачивает ассет через GitHub API.
     * Accept: application/octet-stream заставляет GitHub сделать редирект
     * на временный CDN-URL — работает и для приватных репо.
     */
    private static void downloadAsset(String assetApiUrl, File target) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(assetApiUrl).openConnection();
        conn.setRequestProperty("Accept", "application/octet-stream");
        conn.setRequestProperty("User-Agent", "UltimateSpawn-AutoUpdater");
        addToken(conn);
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(300_000);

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


    private static HttpURLConnection openApiConnection(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "UltimateSpawn-AutoUpdater");
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(30_000);
        addToken(conn);
        return conn;
    }

    /** Добавляет токен авторизации если он задан (нужен для приватных репо). */
    private static void addToken(HttpURLConnection conn) {
        String token = UltimateSpawnPlugin.GITHUB_TOKEN;
        if (!token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
    }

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

    private static String extractString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int idx = json.indexOf(search);
        if (idx < 0) return null;
        int start = idx + search.length();
        int end = json.indexOf("\"", start);
        return end > start ? json.substring(start, end) : null;
    }

    private static File getPluginJar(UltimateSpawnPlugin plugin) {
        try {
            return new File(plugin.getClass()
                    .getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            return new File(plugin.getDataFolder().getParentFile(), "UltimateSpawn.jar");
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
