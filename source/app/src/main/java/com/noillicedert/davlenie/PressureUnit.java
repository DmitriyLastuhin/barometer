package com.noillicedert.davlenie;

/**
 * Единицы показа давления. Барометр Android всегда отдаёт гектопаскали (гПа),
 * поэтому в этой единице хранятся история и пороги. На экран значение
 * пересчитывается в выбранную пользователем единицу.
 *
 * По умолчанию для России — миллиметры ртутного столба.
 */
public enum PressureUnit {
    MMHG("mmhg", R.string.unit_mmhg_short, R.string.unit_mmhg_spoken),
    HPA("hpa", R.string.unit_hpa_short, R.string.unit_hpa_spoken);

    /** Ровно столько миллиметров ртутного столба в одном гектопаскале. */
    public static final double MMHG_PER_HPA = 0.750061683;

    public final String key;
    public final int shortLabelRes;
    public final int spokenLabelRes;

    PressureUnit(String key, int shortLabelRes, int spokenLabelRes) {
        this.key = key;
        this.shortLabelRes = shortLabelRes;
        this.spokenLabelRes = spokenLabelRes;
    }

    /** Переводит значение или изменение из гПа (единицы датчика) в выбранную единицу. */
    public double fromHpa(double hpa) {
        return this == MMHG ? hpa * MMHG_PER_HPA : hpa;
    }

    /**
     * Округлится ли изменение до «0,0» при показе с одним знаком. Решение о
     * знаке «Плюс/Минус» нужно принимать уже после перевода в единицы экрана,
     * иначе малые изменения в гПа дают «Минус 0,0 мм рт. ст.».
     */
    public boolean roundsToZeroTenths(double deltaHpa) {
        return Math.round(Math.abs(fromHpa(deltaHpa)) * 10.0) == 0L;
    }

    /** Обратный перевод нужен для проверок и будущего ввода порогов. */
    public double toHpa(double value) {
        return this == MMHG ? value / MMHG_PER_HPA : value;
    }

    public static PressureUnit fromKey(String key) {
        if (key != null) {
            for (PressureUnit unit : values()) {
                if (unit.key.equals(key)) {
                    return unit;
                }
            }
        }
        return MMHG;
    }
}
