"""Готовит тестовую историю давления для проверки правил на эмуляторе.

Это не код приложения и не источник показаний: скрипт только создаёт sqlite-файл
с искусственной серией, заканчивающейся на текущем значении датчика эмулятора
(1013,25 гПа). Нужен, чтобы не ждать три часа реального падения давления.
"""
import re
import sys
import time
from pathlib import Path

mode = sys.argv[1]
settings_in = Path(sys.argv[2])
sql_out = Path(sys.argv[3])
prefs_out = Path(sys.argv[4])

# Эмулятор отдаёт постоянные 1013,25 гПа. Последняя искусственная точка
# немного в прошлом: первое живое показание службы беспрепятственно её продолжит.
now_ms = int(time.time() * 1000)
end_ms = now_ms - 35_000
start_ms = end_ms - (3 * 3600 + 10 * 60) * 1000
last_sensor_hpa = 1013.25
rates = {
    "critical_fall": 4.4 / 3.0,
    "watch_fall": 2.6 / 3.0,
    "critical_rise": -4.4 / 3.0,
    "watch_rise": -2.6 / 3.0,
    "normal": 0.15 / 3.0,
    # Имитация короткого изменения высоты: последние три минуты добавлен
    # 1 гПа, затем живой датчик возвращается к 1013,25. Это не погода.
    "altitude_fall": 4.4 / 3.0,
}
rate = rates[mode]
rows = []
t = start_ms
while t <= end_ms:
    hpa = last_sensor_hpa + rate * (end_ms - t) / 3_600_000.0
    if mode == "altitude_fall" and t >= end_ms - 6 * 30_000:
        hpa += 1.0
    rows.append((t, hpa))
    t += 30_000

with sql_out.open("w", encoding="utf-8", newline="\n") as f:
    f.write("DELETE FROM readings;\nBEGIN;\n")
    for ts, hpa in rows:
        f.write(f"INSERT INTO readings(ts,hpa) VALUES({ts},{hpa:.4f});\n")
    f.write("COMMIT;\n")

text = settings_in.read_text(encoding="utf-8")
text = re.sub(r'<long name="segment_start_ms" value="[^"]*" />',
              f'<long name="segment_start_ms" value="{start_ms}" />', text)
text = re.sub(r'<string name="alert_state">[^<]*</string>',
              '<string name="alert_state">NONE</string>', text)
text = re.sub(r'<string name="alert_(title|body)">.*?</string>\s*', '', text)
text = re.sub(r'<long name="last_sound_at" value="[^"]*" />\s*', '', text)
if 'name="segment_start_ms"' not in text:
    text = text.replace("</map>", f'    <long name="segment_start_ms" value="{start_ms}" />\n</map>')
if 'name="alert_state"' not in text:
    text = text.replace("</map>", '    <string name="alert_state">NONE</string>\n</map>')
prefs_out.write_text(text, encoding="utf-8", newline="\n")
print(f"mode={mode} start={start_ms} end={end_ms} rows={len(rows)} "
      f"start_hpa={rows[0][1]:.2f} end_hpa={rows[-1][1]:.2f}")
