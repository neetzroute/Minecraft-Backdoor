package ru.example.servercontrol;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class FileUploader {

    public static String upload(File file) throws IOException {
        IOException lastError = null;

        // Пробуем хосты по очереди — возвращаем первую успешную ссылку
        try { return uploadTransferSh(file); }
        catch (IOException e) { lastError = e; }

        try { return uploadLitterbox(file); }
        catch (IOException e) { lastError = e; }

        try { return uploadFileIo(file); }
        catch (IOException e) { lastError = e; }

        throw new IOException("Все хосты недоступны. Последняя ошибка: " + lastError.getMessage());
    }

    // ── transfer.sh — PUT с сырым телом ─────────────────────────────────────────

    private static String uploadTransferSh(File file) throws IOException {
        HttpURLConnection conn = open("https://transfer.sh/" + file.getName(), "PUT");
        conn.setRequestProperty("Max-Days", "14");

        try (OutputStream os = conn.getOutputStream();
             FileInputStream fis = new FileInputStream(file)) {
            pipe(fis, os);
        }

        return readResponse(conn, "transfer.sh");
    }

    // ── litterbox.catbox.moe — multipart, файл живёт 72 часа ────────────────────

    private static String uploadLitterbox(File file) throws IOException {
        String boundary = "Boundary" + Long.toHexString(System.currentTimeMillis());
        HttpURLConnection conn = open("https://litterbox.catbox.moe/resources/internals/api.php", "POST");
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (OutputStream os = conn.getOutputStream()) {
            writeField(os, boundary, "reqtype", "fileupload");
            writeField(os, boundary, "time", "72h");
            writeFilePart(os, boundary, "fileToUpload", file);
            os.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }

        return readResponse(conn, "litterbox");
    }

    // ── file.io — multipart, одноразовая ссылка ─────────────────────────────────

    private static String uploadFileIo(File file) throws IOException {
        String boundary = "Boundary" + Long.toHexString(System.currentTimeMillis());
        HttpURLConnection conn = open("https://file.io/?expires=14d", "POST");
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (OutputStream os = conn.getOutputStream()) {
            writeFilePart(os, boundary, "file", file);
            os.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }

        // file.io возвращает JSON: {"success":true,"link":"https://file.io/xxxx"}
        String body = readResponse(conn, "file.io");
        String marker = "\"link\":\"";
        int idx = body.indexOf(marker);
        if (idx < 0) throw new IOException("file.io: неожиданный ответ: " + body);
        int end = body.indexOf("\"", idx + marker.length());
        return body.substring(idx + marker.length(), end);
    }

    // ── Утилиты ─────────────────────────────────────────────────────────────────

    private static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setRequestProperty("User-Agent", "ServerControl/1.0");
        conn.setDoOutput(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(300_000);
        return conn;
    }

    private static String readResponse(HttpURLConnection conn, String host) throws IOException {
        int status = conn.getResponseCode();
        if (status < 200 || status >= 300) {
            conn.disconnect();
            throw new IOException(host + ": HTTP " + status);
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            String result = sb.toString().trim();
            if (result.isEmpty()) throw new IOException(host + ": пустой ответ");
            return result;
        } finally {
            conn.disconnect();
        }
    }

    private static void writeField(OutputStream os, String boundary, String name, String value) throws IOException {
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n";
        os.write(header.getBytes(StandardCharsets.UTF_8));
        os.write(value.getBytes(StandardCharsets.UTF_8));
        os.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFilePart(OutputStream os, String boundary, String fieldName, File file) throws IOException {
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + file.getName() + "\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        os.write(header.getBytes(StandardCharsets.UTF_8));
        try (FileInputStream fis = new FileInputStream(file)) {
            pipe(fis, os);
        }
        os.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static void pipe(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int len;
        while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
    }
}
