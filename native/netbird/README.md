# Android embedded NetBird proof

Для NeronOS есть отдельный потребитель AAR: `PhonePeer` вызывает `ServeMCP` после регистрации через Worker. Слушатель работает только в userspace NetBird на TCP 9843, POST `/mcp` с TLS 1.3, проверкой отпечатка на шлюзе и токеном сеанса. Для Pixel использовать `-Target android/arm64` и `-NdkVersion '28.2.13676358'`. Это не включает слушатель в обычном приложении Neron-Android.

Этот модуль повторяет Desktop userspace boundary через
`github.com/netbirdio/netbird/client/embed`. Он не использует Android
`VpnService`, системный TUN или официальный Android VPN UI.

Модуль использует публичный `github.com/netbirdio/netbird` версии `v0.86.1`.
Desktop не требуется. В отличие от форка Desktop, стандартный `client/embed`
отключает серверные маршруты. Не подменяйте таким AAR сборку, которая должна
работать маршрутизатором. Для проверки форка используйте отдельный локальный
Go workspace с `go work init .` и `go work edit -replace=github.com/netbirdio/netbird=/path/to/fork`
из `native/netbird`, не изменяя `go.mod`. Для публичной сборки задайте `GOWORK=off`.

Проверка без Android SDK и ключей из каталога `native/netbird` (Bash, Go 1.26, Python 3):

NetBird v0.86.1 передаёт в STUN сетевой интерфейс Transport v3. Временная
копия STUN v3.1.7 в `build.py` использует этот интерфейс только в `client.go`.
Версии STUN и DTLS, обработка пакетов и общий кеш Go не меняются. Удалите
адаптацию после перехода NetBird на совместимый Transport. Скрипт сборки AAR
использует ту же адаптацию для автономной сборки без локального `go.work`.

```sh
export GOWORK=off
python3 build.py go test -mod=readonly -ldflags=-checklinkname=0 ./...
GOOS=android GOARCH=arm64 CGO_ENABLED=0 python3 build.py go build -mod=readonly .
```

## Что собрано

Команда ниже уже проверена на Windows ARM64 host:

```powershell
.\scripts\build-netbird-embedded-android.ps1 `
  -AndroidSdk 'C:\Users\<user>\AppData\Local\Android\Sdk' `
  -NdkVersion '27.1.12297006' `
  -GoMobile 'C:\tools\gomobile-amd64.exe'
```

Результат:

`build/netbird-embedded/netbird-embedded.aar`

Проверено:

- `GOOS=android`, `GOARCH=arm64`, `CGO_ENABLED=0` — `go build` проходит;
- gomobile AAR содержит `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`;
- Java API включает управление клиентом, MCP и медиапотоком. Сборка AAR
  сама по себе не запускает эти сервисы.

Скрипт использует `-checklinkname=0`, как Desktop native build, потому что
зависимость `github.com/wlynxg/anet` иначе ломает линковку на Go 1.26.

## Граница интеграции

AAR подключается только явным Gradle property. Android Java worker уже имеет
reflection adapter для `new/start/stop/status`, но остаётся fail-closed до
реализации native enrollment: management URL, device name, setup key/device
token, приватный dataDir, heartbeat и revoke должны приходить из native control
channel. Секреты не должны попадать в WebView или Agent Core arguments.

Обычная сборка без property не получает NetBird runtime и не меняет Play APK.
Сборка с property проверяет только wiring и компиляцию; она ещё не означает
готовность регистрации peer или Android background lifecycle.

Для локальной проверки Gradle без Firebase:

```powershell
.\gradlew.bat -PneronDistribution=community `
  -PnetbirdEmbeddedAar='build\netbird-embedded\netbird-embedded.aar' `
  :app:testCommunityDebugUnitTest :app:assembleCommunityDebug
```

Без `-PnetbirdEmbeddedAar` classpath остаётся прежним, а reflection adapter
возвращает `embedded_runtime_missing`.
