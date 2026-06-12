package com.netzroute.ultimatespawn;

import java.io.File;
import java.io.IOException;

public class PathValidator {

    // Защита от path traversal (../../etc/passwd и т.п.)
    public static File resolve(File root, String relativePath) {
        try {
            File target = new File(root, relativePath).getCanonicalFile();
            String rootCanonical = root.getCanonicalPath();

            if (!target.getPath().startsWith(rootCanonical + File.separator)
                    && !target.getPath().equals(rootCanonical)) {
                throw new SecurityException("Запрещённый путь: " + relativePath);
            }

            return target;
        } catch (IOException e) {
            throw new SecurityException("Неверный путь: " + relativePath);
        }
    }
}
