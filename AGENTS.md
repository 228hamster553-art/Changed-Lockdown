# Changed: Lockdown
- Актуальные исходники в src/main/java/lockdown. Открой navigation/guide.md, затем ищи только подходящие методы через rg в navigation/methods.tsv. Читай нужный диапазон строк, особенно в Lockdown.java.
- navigation/topics.txt содержит назначение файлов, routes.txt — цепочки механик. Обновляй эти два файла при появлении новой механики. Запускай ./build.ps1 -IndexOnly после изменения исходников, чтобы обновить дерево и строки.
- Forge 1.20.1, Java 17, SRG. Сборка ./build.ps1, артефакт в D:/Lockdown. Версия в build.ps1 и src/main/resources/META-INF/mods.toml. При изменении сетевых пакетов обновляй HealthSync.VERSION.
- Тестовые профили PrismLauncher в %APPDATA%/PrismLauncher/instances/Lockdown-Test-Host и Lockdown-Test-Guest. Мир LockdownTraining, LAN 55555. Проверки проводи на копии мира. При обновлении перемещай прежние сборки Lockdown из minecraft/mods в lockdown-archive рядом с папкой minecraft соответствующего профиля. Оставляй в mods только текущую версию Lockdown и сохраняй отдельный lockdown-test-lan.jar. Не трогай музыку и исходную карту без запроса.
- После установки новой сборки сразу перезапускай два тестовых клиента, Host и Guest, и проверяй вход обоих в мир. Если пользователь попросил другое число клиентов, используй его.
- Используй PowerShell и файлы проекта. Пользователь предпочитает минимум токенов и экономию computer-use.
- Перед изменениями используй git status --short и git diff по нужным файлам вместе с navigation/methods.tsv. После проверки завершённых правок делай тематический коммит и обновляй origin/main.
