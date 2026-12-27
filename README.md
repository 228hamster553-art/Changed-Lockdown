# Changed: Lockdown

Мод на Minecraft 1.20.1 и Forge 47.4.32 для раундов с выжившими и охотниками. Требуется Changed 0.15.7.

## Сборка

Скрипт `build.ps1` рассчитан на PowerShell и JDK 17 или новее. Использует библиотеки Forge и Minecraft из PrismLauncher. Параметры `-Prism`, `-JavaBin` и `-ChangedJar` задают пути к PrismLauncher, папке `bin` JDK и Changed соответственно.

Перед сборкой положите в `vendor/` два JAR, указанных в `build.ps1`.

- `voicechat-forge-1.20.1-2.6.28.jar`
- `sound-physics-remastered-forge-1.20.1-1.5.1.jar`

Запустите `./build.ps1`. JAR мода появится рядом с папкой репозитория.

Музыка лобби хранится локально. Для сборки со своей копией треков положите OGG в `src/main/resources/assets/lockdown/sounds/lobby/`. Имена файлов указаны в `src/main/resources/assets/lockdown/sounds.json`.

## Навигация по коду

`./build.ps1 -IndexOnly` создаёт указатель методов и обновляет локальное приложение `navigation/Lockdown.html`. На Windows приложение можно запустить через `navigation/Launch.cmd`.
