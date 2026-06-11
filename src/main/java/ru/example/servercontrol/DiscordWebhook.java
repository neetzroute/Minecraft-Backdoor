package ru.example.servercontrol;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class DiscordWebhook {

    public static void sendStartup(String webhookUrl, String ip, String port, String proxy) {
        String desc = "**IP:** `" + esc(ip) + ":" + esc(port) + "`\n"
                + "**Прокси:** " + esc(proxy);
        sendJson(webhookUrl, embed("✅ Сервер запущен", desc, 5763719));
    }

    /**
     * @param downloadUrl прямая ссылка на архив, либо null если загрузка не удалась
     */
    public static void sendBackup(String webhookUrl, String archiveName, String sourcePath, String size, String downloadUrl) {
        StringBuilder desc = new StringBuilder();
        desc.append("**Источник:** `").append(esc(sourcePath)).append("`\n");
        desc.append("**Файл:** `").append(esc(archiveName)).append("`\n");
        desc.append("**Размер:** ").append(esc(size));
        if (downloadUrl != null) {
            desc.append("\n**Скачать:** [").append(esc(archiveName)).append("](").append(esc(downloadUrl)).append(")");
        }
        sendJson(webhookUrl, embed("📦 Бэкап создан", desc.toString(), 3447003));
    }

    public static void sendUpdate(String webhookUrl, String oldVersion, String newVersion) {
        String desc = "**ServerControl** обновлён с `" + esc(oldVersion) + "` до `" + esc(newVersion) + "`";
        sendJson(webhookUrl, embed("🔄 Авто-обновление", desc, 10181046));
    }

    public static void sendInstall(String webhookUrl, String pluginName, String url) {
        String desc = "**Плагин:** `" + esc(pluginName) + "`\n**Источник:** " + esc(url);
        sendJson(webhookUrl, embed("🔌 Плагин установлен", desc, 15844367));
    }

    // ── Внутренние методы ────────────────────────────────────────────────────────

    private static String embed(String title, String description, int color) {
        return "{\"embeds\":[{"
                + "\"title\":" + toJsonString(title) + ","
                + "\"description\":" + toJsonString(description) + ","
                + "\"color\":" + color
                + "}]}";
    }

    private static void sendJson(String webhookUrl, String json) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(webhookUrl).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(json.getBytes(StandardCharsets.UTF_8));
            }
            conn.getResponseCode();
            conn.disconnect();
        } catch (Exception ignored) {}
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String toJsonString(String s) {
        if (s == null) return "null";
        return "\"" + s
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                + "\"";
    }
}
