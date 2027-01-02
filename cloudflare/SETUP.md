# Changed: Lockdown 0.21.0

## Первое развёртывание

1. В Cloudflare подключите бесплатный Workers Free и зарегистрируйте поддомен workers.dev. Создайте API Token для своего аккаунта с правами Workers Scripts Edit и D1 Edit. Скопируйте Account ID.
2. Для переноса профилей до первого запуска Worker остановите старый сервис и выполните в корне проекта на ПК с Node.js 22.23 или новее:

   ```powershell
   npm ci
   npx wrangler login
   node cloudflare/import.mjs D:/Lockdown/public-online-test/config.json --remote
   ```

   Импорт создаёт D1 и таблицу, если их ещё нет. Он читает файлы рейтинга и магазина по путям из старого конфига и пропускает уже существующие записи. Сохраняет балансы, покупки и роли. Старые токены и сессии исключены. Для нового сервиса без переноса пропустите этот шаг.

3. В [настройках Actions](https://github.com/228hamster553-art/Changed-Lockdown/settings/secrets/actions) добавьте секрет репозитория `CLOUDFLARE_API_TOKEN`. На вкладке Variables добавьте `CLOUDFLARE_ACCOUNT_ID`. Разрешите Actions запись в репозиторий для ветки `cloudflare-endpoint`.
4. В [Lockdown Worker](https://github.com/228hamster553-art/Changed-Lockdown/actions/workflows/worker.yml) нажмите **Run workflow** для main. Workflow проверяет сервис, разворачивает Worker и публикует адрес после проверки `/health`. Следующие изменения сервиса в main запускают обновление автоматически.

## Проверка

Запустите клиент с Forge 47.4.32, Changed 0.15.7 и Lockdown 0.21.0 под официальным аккаунтом Java Edition. e4mc уже находится внутри Lockdown. Проверьте профиль и создайте публичную комнату. После сообщения об успешной публикации откройте каталог со второго аккаунта. При закрытии комнаты проверьте, что она исчезла.

Владелец панели — 228HAMSTER553. Для рейтингового подбора подтвердите хоста в разделе «Матчи и рейтинг». Старый офлайн-профиль 12312 сохраняется в базе, но не может пройти проверку Java Edition.

Лимиты бесплатного тарифа указаны в документации [Workers](https://developers.cloudflare.com/workers/platform/limits/), [Durable Objects](https://developers.cloudflare.com/durable-objects/platform/pricing/) и [D1](https://developers.cloudflare.com/d1/platform/pricing/).
