package com.noillicedert.davlenie;

/** Правила выбора обновления, не зависящие от Android. */
final class UpdatePolicy {
    static final long RETRY_MS = 3L * 24L * 60L * 60L * 1000L;

    private UpdatePolicy() {
    }

    static boolean isNewer(int remoteVersionCode, int currentVersionCode) {
        return remoteVersionCode > currentVersionCode;
    }

    static boolean sameSha(String first, String second) {
        if (first == null || second == null) {
            return false;
        }
        String a = first.trim();
        String b = second.trim();
        return !a.isEmpty() && a.equalsIgnoreCase(b);
    }

    static boolean validSha256(String value) {
        if (value == null) {
            return false;
        }
        String text = value.trim();
        if (text.length() != 64) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean hex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    /**
     * После скачивания и передачи APK установщику тот же файл не загружается
     * автоматически повторно три суток: например, если пользователь отменил
     * установку. Ручная проверка это ограничение не учитывает.
     */
    static boolean shouldSuppressAutomatic(String manifestSha, String lastSha,
                                           long lastShaAt, long now) {
        if (!sameSha(manifestSha, lastSha)) {
            return false;
        }
        long age = now - lastShaAt;
        return age >= 0L && age < RETRY_MS;
    }
}
