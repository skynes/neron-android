# Neron Android Web API

Варианты сборки и выбор региона: [README.md](README.md#network-and-privacy).

Документ описывает мост между веб-приложением выбранного региона и Android-приложением Neron. В примерах используется `https://neron.one`.

**Контракт A03 для общей базы Android и NeronOS.** При обновлении старого клиента учтите изменения ниже.

| Получатель | Доступные сообщения |
| --- | --- |
| Главное окно чата всех сборок | `getSystemInfo`, `getCapabilities`, `getSafeAreaInsets`, `get_url`, `getTheme`, `getDeviceTheme` |
| Главное окно community | Без `device_id` и `push_token` в `getSystemInfo`; `requestPushPermission` недоступен. Отсутствие `device_id` не означает, что клиент работает на NeronOS. |
| Главное окно portable | Дополнительно `requestPushPermission` и события FCM |
| Главное окно NeronOS | Дополнительно `proposeTorchOn` для нативного предложения |
| iframe, вторичное окно, посторонний сайт, WebView без необходимых функций | Нет доступа к командам или ответам |

Каждый вход проверяет `sourceOrigin` и `isMainFrame` из AndroidX WebKit, адрес текущей страницы и объект документа. Допустим только HTTPS на выбранном домене (`neron.one` или `neron-ai.ru`) с портом 443. Другой регион и поддомены исключены. При переходе привязка сбрасывается. Без `WEB_MESSAGE_LISTENER` или `DOCUMENT_START_SCRIPT` чат загружается без канала. Java-объекты через `addJavascriptInterface` отсутствуют.

## Live Connect

Концепция Live Connect предполагает, что во время звонка
пользователь выбирает, что передавать Нерону. Показ экрана сам по себе не даёт
права управлять телефоном. Действующий контракт Web API не меняется.

## Принцип работы

Главный экран Android загружает веб-приложение в WebView. Обмен идёт через два DOM-события:

- `WebApp` — веб отправляет команду в Android;
- `NativeApp` — Android отправляет событие или ответ обратно в веб.

Android ждёт загрузки страницы и ставит события в очередь, поэтому обработчик `NativeApp` нужно зарегистрировать как можно раньше при старте веб-приложения.

## Инициализация в веб-приложении

```js
window.addEventListener('NativeApp', (event) => {
  const message = event.detail;
  if (message.app_version) showVersion(message.app_version);
});

function sendToNeron(message) {
  window.dispatchEvent(new CustomEvent('WebApp', {
    detail: message,
  }));
}
```

Пример команды:

```js
sendToNeron({ action: 'getSystemInfo' });
```

Прямой вызов bridge также поддерживается, но для веб-приложения предпочтительно использовать событие `WebApp`:

```js
window.listener?.receiveMessage(JSON.stringify({
  action: 'getSystemInfo',
}));
```

Принимается JSON-объект с единственным строковым полем `action`, до 256 символов. Дополнительные поля и повтор ключа отклоняются.

## Ответы и ошибки

Ответ приходит тем же событием `NativeApp`:

```js
window.addEventListener('NativeApp', (event) => {
  const data = event.detail;

  if (data.error) {
    console.error('Neron API error:', data.error);
    return;
  }

  if (data.actual_url) {
    console.log('Current URL:', data.actual_url);
  }
});
```

Сейчас bridge не поддерживает `requestId`: Android не возвращает идентификатор запроса. Если веб одновременно отправляет несколько команд, обработку ответов нужно разделять по полям ответа или выполнять команды последовательно.

## Команды Web → Android

### `getSystemInfo`

Возвращает данные об Android, приложении и устройстве.

```js
sendToNeron({ action: 'getSystemInfo' });
```

В portable пример ответа `getSystemInfo` выглядит так

```json
{
  "os": {
    "name": "Android",
    "version": "16",
    "sdk": 36
  },
  "app": {
    "name": "Neron",
    "code": "21505",
    "version": "2.15.2"
  },
  "kind": "android",
  "runtime": "android",
  "app_version": "2.15.2",
  "device": "Google Pixel 9",
  "device_id": "android-id",
  "push_token": "firebase-token"
}
```

`device` — имя производителя и модели из `Build.MANUFACTURER`/`Build.MODEL`; для него не требуются специальные разрешения. `push_token` добавляется только если FCM-токен уже получен. `device_id` — значение Android ID. Эти поля относятся к данным устройства и должны использоваться только по назначенному сценарию.

В portable при входе и обновлении списка устройств OWUI запрашивает `getSystemInfo` и вызывает `POST /api/neron/v1/me/devices/register` с `kind: "android"` и `runtime: "android"`. Для обновления прежней записи WebView используется идентификатор сессии из `neron.device.id`. Наличие `device_id` отличает portable от NeronOS, но ни Android ID, ни `push_token` в этот запрос регистрации не входят.

Имя берётся из `device`, версия приложения — из `app_version` или `app.version`, версия Android — из `os.version`. В настройках это `mobile · 2.15.2 · Android 16 · статус` для примера выше. Обычный браузер на Android остаётся `web`.

NeronOS не передаёт веб-странице `device_id`, push-токен или секреты управления.

Ответ также содержит `platform` и `capabilities`. Они позволяют веб-клиенту
выбирать безопасный инструмент без предположения, что устройство работает на
NeronOS или имеет специальное разрешение.

### `getCapabilities`

Возвращает текущую платформу и доступные capability-адаптеры.

```js
sendToNeron({ action: 'getCapabilities' });
```

Пример для обычного Android:

```json
{
  "platform": {
    "id": "android",
    "name": "Stock Android",
    "system_service": "unavailable",
    "system_app": false
  },
  "capabilities": {
    "torch": { "status": "supported", "requires_permission": false },
    "files": { "status": "permission_required", "requires_permission": true },
    "neronos.system_service": { "status": "unavailable", "requires_permission": false }
  }
}
```

Для `com.f2p.neron` всегда действуют возможности обычного Android. Наличие
пакета `net.skynes.neronos.system` не меняет этот режим. Вариант `neronos`
из этого проекта собирается без системного моста и сообщает `not_connected`.

Клиент из проекта NeronOS использует тот же веб-интерфейс и получает состояние
службы через `SystemLink`. Статус `available` означает связь со службой.
Полномочия прошивки и доступность конкретной операции проверяются отдельно.

### `proposeTorchOn` в NeronOS

В видимом главном окне по действию пользователя можно открыть предложение включить фонарик.

```js
sendToNeron({ action: 'proposeTorchOn' });
```

Ответ `{"proposal":"shown"}` сообщает о переходе в локальное окно. Включение требует отдельного подтверждения в Android. Страница не передаёт параметры, разрешение или ID задачи и не получает результат действия. При отсутствии экрана ответ содержит `error`. В portable команда отклоняется.

### Перенос старых команд

Обработчики `agentToolCall`, `getDeviceInfo`, `getBatteryInfo`, `getStorageInfo`, `setTorch`, `showNotification`, `netbirdWorker` и `openUri` больше не доступны из веба. Android продолжает использовать локальный брокер в нативной части. Команда `registerNetbirdControl` возвращает `{"netbird_registration":{"ok":false,"status":"denied","code":"native_only"}}` без регистрации устройства или подключения Worker.

### `getSafeAreaInsets`

Возвращает системные отступы экрана в физических пикселях.

```js
sendToNeron({ action: 'getSafeAreaInsets' });
```

Ответ:

```json
{
  "top": 84,
  "bottom": 126,
  "left": 0,
  "right": 0
}
```

Для CSS обычно используется масштабирование через `devicePixelRatio` либо собственная логика safe-area. Не следует без проверки прибавлять эти значения к CSS-пикселям.

### Системные отступы в CSS

Каждый WebView автоматически получает от Android актуальные системные отступы в CSS-пикселях. Это работает для главного фрейма, полноэкранных экранов и bottom sheet. Значения обновляются при повороте экрана, изменении системных панелей и появлении выреза.

Доступны CSS-переменные:

```css
.app-content {
  padding-top: var(--neron-safe-area-top);
  padding-right: var(--neron-safe-area-right);
  padding-bottom: var(--neron-safe-area-bottom);
  padding-left: var(--neron-safe-area-left);
}
```

Также доступны алиасы `--neron-safe-area-inset-top/right/bottom/left`, `--safe-area-inset-top/right/bottom/left` и короткие `--safe-top/right/bottom/left`. Для совместимости с текущим сайтом Neron Android также напрямую устанавливает `--safe-top` и `--safe-bottom`, поэтому их можно использовать без задержки и дополнительного JavaScript. Все значения уже имеют единицу `px`; дополнительно делить их на `devicePixelRatio` не нужно.

После каждого изменения Android отправляет событие:

```js
window.addEventListener('neronSystemInsetsChange', (event) => {
  const { top, right, bottom, left } = event.detail;
  console.log('System insets in CSS px:', top, right, bottom, left);
});
```

`event.detail.top/right/bottom/left` — значения в CSS-пикселях. Поля `topPx/rightPx/bottomPx/leftPx` содержат исходные Android-пиксели, а `density` — плотность экрана.

Системные отступы больше не рассылаются всем вложенным фреймам.

### `get_url`

Возвращает URL главного WebView. Команда доступна только главному окну.

```js
sendToNeron({ action: 'get_url' });
```

Ответ:

```json
{
  "actual_url": "https://neron.one/#webview"
}
```

### Навигация

Главное окно запускается с адресом из `Config.defaultUrl()`. Сохранённый старой сборкой `changed_url` игнорируется. Ссылки за пределы сайта открываются по нажатию через системный обработчик HTTP(S). Переадресация на другой сайт и автоматическое открытие внешнего окна блокируются. Схемы `file:`, `content:`, `intent:` и `neron:` не запускают команды из WebView.

По умолчанию `-PneronRegion=auto`: Statica, RU Statica, Country.is, MyIP, IPWho, затем регион ОС. Запросы без данных аккаунта, провайдер видит IP. RU/CN начинают с `neron-ai.ru`, остальные — с `neron.one`. Проверки идут парами, недоступные адреса на минуту уходят в конец списка. После исчерпания адресов — ручной повтор. Основной WebView (`/?app=1#webview`) сохраняет привязку и мост; другой домен открывается без моста и без копирования токенов. `data-neron-route` позволяет отличить загрузку страницы от 503 списка чатов. Для фиксированного режима — `-PneronRegion=global` или `-PneronRegion=ru`. Локальный Worker NeronOS исключён из автовыбора.

Команды `change_url`, `open_url`, `change_default_navigation`, `setTheme`, `setThemeColor`, `setUserAgent`, `shortcuts`, `clear_cache`, `clear_cookies`, `clear_cache_cookies` и `store_review` отключены. Цвет главного окна обновляется по CSS и `meta[name=theme-color]`.

### `getTheme`

Возвращает сохранённую тему приложения.

```js
sendToNeron({ action: 'getTheme' });
```

Ответ:

```json
{
  "theme": "dark"
}
```

### `getDeviceTheme`

Возвращает системную тему устройства.

```js
sendToNeron({ action: 'getDeviceTheme' });
```

Ответ содержит `theme`: `dark`, `light` или `auto`.

### `requestPushPermission`

Только в видимом главном окне portable. Запрашивает разрешение на push-уведомления. Android-приложение само не показывает этот запрос при запуске: момент запроса полностью контролирует фрейм.

```js
sendToNeron({ action: 'requestPushPermission' });
```

Команда не требует параметров. На Android 13 и новее откроется системный диалог разрешения `POST_NOTIFICATIONS`. Если разрешение уже выдано, повторный системный диалог не показывается, а фрейм сразу получает результат.

Результат приходит событием `NativeApp`:

```json
{
  "push_permission": {
    "status": "granted",
    "can_request_again": false
  }
}
```

Возможные значения `status`:

- `granted` — уведомления разрешены;
- `denied` — пользователь отказал, запрос ещё можно повторить;
- `blocked` — уведомления заблокированы настройками устройства или повторный системный запрос недоступен.

Если пользователь отказал, фрейм может повторить команду позже:

```js
sendToNeron({ action: 'requestPushPermission' });
```

`can_request_again` показывает, может ли Android ещё раз показать системный диалог. При `blocked` пользователю нужно открыть настройки приложения и включить уведомления вручную.

### Доступ к микрофону через `getUserMedia`

В главном документе `https://neron.one` вызовите метод в обработчике нажатия.

```js
const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: true });
```

Перед системным запросом требуется одноразовое сообщение от главного фрейма через адаптер страницы. Android также проверяет HTTPS-источник медиазапроса. Обработка ограничена аудио и видео. Сторонние фреймы, включая `facetoplace.app`, исключены. Разрешение, ожидающее ответа в момент навигации, аннулируется.

Результат также приходит во фрейм событием `NativeApp`:

```json
{
  "microphone_permission": {
    "status": "granted",
    "can_request_again": false
  }
}
```

`status` принимает значения `granted`, `denied` или `blocked`. Для видео Android отправляет аналогичное событие `camera_permission`.

### Выбор и загрузка фото/файлов

В главном документе после нажатия HTML-загрузчик работает через системный Android file picker и не требует отдельного разрешения на хранилище:

```html
<input type="file" accept="image/*">
```

Если фрейм использует `capture` для съёмки фото или видео, приложение сначала запросит системное разрешение камеры, затем откроет capture/file picker:

```html
<input type="file" accept="image/*" capture>
```

Принимаются только выбранные `content://` URI с явным правом чтения от внешнего провайдера. Прямой доступ WebView к `file://` и `content://` закрыт. Отмена выбора или отказ в разрешении корректно возвращает отмену в `input[type=file]`, без закрытия приложения.

### Матрица Android-разрешений

| Возможность фрейма | Android-разрешение | Когда запрашивается |
| --- | --- | --- |
| Интернет и API сайта | `INTERNET` | Уже включено в manifest, системный диалог не показывается |
| Запись с микрофона | `RECORD_AUDIO` | При `getUserMedia({ audio: true })` |
| Камера или съёмка через `input[type=file]` | `CAMERA` | При `getUserMedia({ video: true })` или `capture` у file input |
| Push-уведомления | `POST_NOTIFICATIONS` | Только после `requestPushPermission` |
| Выбор фото/файлов | Не требуется storage-разрешение | Системный picker выдаёт доступ только к выбранному URI |
| Буфер обмена, скачивание, системный браузер | Не требуется runtime-разрешение | Обрабатываются WebView/Android API по действию пользователя |
| Геолокация | Сейчас не подключена | Не добавлять заранее; потребуется отдельная интеграция WebView и `ACCESS_COARSE_LOCATION`/`ACCESS_FINE_LOCATION` |

Не запрашивайте все разрешения при запуске приложения. Android рекомендует запрашивать чувствительное разрешение непосредственно в момент действия пользователя, которое его требует: например, микрофон по нажатию кнопки записи, а камеру при открытии камеры.

## События Android → Web

### Новый FCM token

Только в portable после получения или обновления push token

```json
{
  "push_token": "firebase-token"
}
```

### Нажатие на push notification

При нажатии на уведомление portable открывает переданный сервером путь из поля `action` в главном WebView. Поддерживаются адреса того же источника и пути от корня, например `/c/42`. Отдельного события `notification` нет.

### Нажатие на Android shortcut

```json
{
  "shortcut": "profile"
}
```

Значение совпадает с полем `type`, использованным при создании shortcut.

### App Link или deep link

Для `https://neron.one/...` и `neron://...`:

```json
{
  "deeplink": "https://neron.one/profile/123"
}
```

### Ошибка команды

```json
{
  "error": "unsupported_action"
}
```

Неизвестная команда также возвращает `error`.

## Минимальный web adapter

```js
export function initNeronAndroidBridge() {
  const listeners = new Set();

  const onNativeApp = (event) => {
    for (const listener of listeners) {
      listener(event.detail);
    }
  };

  window.addEventListener('NativeApp', onNativeApp);

  return {
    onMessage(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    send(message) {
      window.dispatchEvent(new CustomEvent('WebApp', { detail: message }));
    },
    dispose() {
      window.removeEventListener('NativeApp', onNativeApp);
      listeners.clear();
    },
  };
}
```

Использование:

```js
const bridge = initNeronAndroidBridge();
const unsubscribe = bridge.onMessage((message) => {
  if (message.app_version) showVersion(message.app_version);
});

bridge.send({ action: 'getSystemInfo' });
```

## Ограничения и безопасность

1. Для URL и иконок используйте только HTTPS.
2. Не отправляйте через bridge пароли, access token и другую чувствительную информацию без отдельного согласования.
3. `device_id` и `push_token` нельзя выводить в клиентские логи или передавать третьим сторонам без оснований.
4. DOM-события и сообщения WebView не дают согласия за владельца. Не передавайте пользовательский HTML в главный документ. Для контента с собственными скриптами нужны другой источник или sandbox без доступа к родителю.
5. [Изолированные проверки канала](app/src/test/java/com/f2p/neron/classes/ChatChannelTest.java) используют тестовые объекты документов. [Проверка JS-адаптера](scripts/test-chat-bridge.mjs) запускается командой `node --test scripts/test-chat-bridge.mjs` с Node.js 22 или новее. На Android отдельно проверяйте реальный WebView, перезагрузку, переходы, вложенные фреймы, выбор вложений, голос и возврат из системных окон.
