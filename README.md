# Check OBD (преди Odit OBD)

Леко Android приложение за диагностика по OBD2 с адаптер MUCAR BT200 (и други ELM327
съвместими): чете и изтрива грешки, данни на живо, VIN, модули по CAN и K-line. Без реклами.

- `ObdScanner/` — приложението (Kotlin, Jetpack Compose). Описание и история на версиите:
  [ObdScanner/README.md](ObdScanner/README.md).
- `odit-data/` — обновяеми таблици (кодове на грешки, VIN правила, адреси на модули). Приложението
  ги взима от клона `main` на това хранилище.
- `.github/workflows/` — компилира APK при всяка промяна (артефакт `CheckOBD-apk`) и публикува всяка нова версия в Releases.
