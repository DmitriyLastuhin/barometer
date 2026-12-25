package com.noillicedert.davlenie;

/**
 * Пороги изменения давления в гПа.
 *
 * Трёхчасовое изменение — барометрическая тенденция, стандартный интервал
 * метеонаблюдений. Часовой порог нужен, чтобы заметить резкое изменение раньше.
 */
public enum Sensitivity {
    HIGH("high", 3.0, 1.0, 1.5, 0.6),
    STANDARD("standard", 4.0, 1.5, 2.0, 0.8),
    STRONG("strong", 6.0, 2.0, 4.0, 1.5);

    public final String key;
    public final double critical3h;
    public final double critical1h;
    public final double watch3h;
    public final double watch1h;

    Sensitivity(String key, double critical3h, double critical1h,
                double watch3h, double watch1h) {
        this.key = key;
        this.critical3h = critical3h;
        this.critical1h = critical1h;
        this.watch3h = watch3h;
        this.watch1h = watch1h;
    }

    public static Sensitivity fromKey(String key) {
        if (key != null) {
            for (Sensitivity s : values()) {
                if (s.key.equals(key)) {
                    return s;
                }
            }
        }
        return STANDARD;
    }
}
