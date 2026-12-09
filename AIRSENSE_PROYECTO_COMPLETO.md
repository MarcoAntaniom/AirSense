# AirSense — Documentación Integral del Proyecto

> Documento maestro: app Android, base de datos (Firebase RTDB + DataStore), APIs, autenticación, dominio, notificaciones, UI, auditoría de código y pruebas.
> Generado el 2026-12-03. Ver también `AIRSENSE_UI_DESIGN_SPEC.md` (especificación visual detallada).

---

## 1. Visión general

| Campo | Valor |
|---|---|
| Nombre | AirSense |
| Tipo | Monitor de calidad del aire interior/exterior (IoT) para cocinas profesionales y ambientes laborales |
| Normativa de referencia | D.S. 594 Chile (LPP, LPA, TGBH) y Normas Primarias de Calidad del Aire (MMA Chile) |
| `applicationId` / namespace | `com.example.airsense` |
| `versionCode` / `versionName` | 6 / `1.3.5 (beta)` |
| `minSdk` / `targetSdk` / `compileSdk` | 24 / 35 / 35 |
| Lenguaje / Java | Kotlin / Java 11 |
| UI | Vistas XML + ViewBinding, Material 3 (`Theme.Material3.DayNight.NoActionBar`) |
| Arquitectura | MVVM + Repositorios, `StateFlow` y corrutinas |
| Navegación | Jetpack Navigation (`nav_graph.xml`) + `BottomNavigationView` |
| Backend | Firebase Realtime Database (proyecto `airsense-c02fa`) + Firebase Auth (Google) |
| Hardware (fuente de datos) | Microcontrolador ESP8266 / WeMos D1 con DHT11 (temperatura/humedad) y sensor de gas MQ, que publica en Firebase por Wi-Fi |
| AGP / Gradle | AGP 9.0.1 / wrapper Gradle 9.1.0 |

> [!NOTE]
> El firmware del microcontrolador **no está en este repositorio**. La app solo consume lo que el dispositivo publica en Firebase.

---

## 2. Arquitectura del sistema

```mermaid
flowchart LR
    subgraph HW["Hardware IoT"]
        DHT["DHT11 temp/humedad"]
        MQ["Sensor gas MQ"]
        MCU["ESP8266 / WeMos D1"]
        DHT --> MCU
        MQ --> MCU
    end
    MCU -- "HTTP PUT Wi-Fi" --> RTDB[("Firebase Realtime Database\nairsense/actual.json\nairsense/historial.json")]
    subgraph APP["App Android"]
        REPO["SensorRepository\npolling 2500 ms"]
        VM["SharedAirSenseViewModel"]
        UI["Fragments: Home, Sensores,\nConsejos, Ajustes"]
        SVC["SensorMonitoringService\n(Foreground)"]
        NOTI["NotificationHelper"]
        DS[("DataStore\nairsense_user_prefs")]
        AUTH["AuthRepository\nCredential Manager + Firebase Auth"]
        WEATHER["WeatherRepository"]
    end
    RTDB -- "Retrofit GET" --> REPO
    REPO --> VM --> UI
    REPO --> SVC --> NOTI
    DS <--> VM
    AUTH --> UI
    OM["Open-Meteo\nForecast + Air Quality"] --> WEATHER
    GAQ["Google Air Quality API\n(opcional)"] --> WEATHER
    WEATHER --> VM
```

Flujo principal: el ESP8266 escribe en Firebase → `SensorRepository` consulta por REST cada 2,5 s → `HysteresisCalculator` determina el nivel → `AirSenseState` se expone al `SharedAirSenseViewModel` → los fragments renderizan. En paralelo, `SensorMonitoringService` ejecuta el mismo flujo en segundo plano y dispara notificaciones.

---

## 3. Estructura del repositorio (tras la limpieza)

```
AirSense/
├── build.gradle.kts, settings.gradle.kts, gradle.properties, local.properties
├── firebase.json, .firebaserc            # config Firebase CLI (proveedor Google, proyecto airsense-c02fa)
├── AIRSENSE_UI_DESIGN_SPEC.md            # especificación UI/UX
├── AIRSENSE_PROYECTO_COMPLETO.md         # este documento
├── gradle/libs.versions.toml             # catálogo de versiones
├── Imagenes/                             # logotipo.png, cambio.jpeg (recursos de marca)
└── app/
    ├── build.gradle.kts, proguard-rules.pro, google-services.json
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/example/airsense/
        │   │   ├── MainActivity.kt
        │   │   ├── data/
        │   │   │   ├── UserPreferencesManager.kt
        │   │   │   ├── auth/AuthRepository.kt
        │   │   │   ├── models/ (AirQualityMetrics, AirQualityThresholds, AirSenseState, SensorConnectionSource, SensorDevice)
        │   │   │   ├── network/ (FirebaseSensorApiService, WeatherApiService, GoogleAirQuality{Request,Response}, OpenMeteo{Weather,AirQuality}Response)
        │   │   │   └── repository/ (SensorRepository, SensorsRepository, WeatherRepository)
        │   │   ├── domain/HysteresisCalculator.kt
        │   │   ├── notifications/ (NotificationHelper, SensorMonitoringService)
        │   │   ├── ui/ (SharedAirSenseViewModel; auth/, home/, onboarding/, recommendations/, sensors/, settings/)
        │   │   └── utils/PermissionHelper.kt
        │   └── res/ (layout, navigation, menu/bottom_nav_menu, values, values-night, drawable, mipmap…)
        ├── test/   (pruebas unitarias JVM)
        └── androidTest/ (pruebas instrumentadas)
```

### Dependencias (`app/build.gradle.kts` + `libs.versions.toml`)

| Grupo | Librería | Versión |
|---|---|---|
| AndroidX base | core-ktx / appcompat / constraintlayout / swiperefreshlayout | 1.12.0 / 1.6.1 / 2.1.4 / 1.1.0 |
| Material | material | 1.11.0 |
| Navegación | navigation-fragment-ktx / navigation-ui-ktx | 2.8.5 |
| Arranque | core-splashscreen | 1.0.1 |
| Persistencia | datastore-preferences | 1.1.1 |
| Ciclo de vida | lifecycle-viewmodel-ktx / runtime-ktx | 2.8.7 |
| Red | retrofit + converter-gson / okhttp logging-interceptor | 2.11.0 / 4.12.0 |
| Firebase | firebase-bom / firebase-auth | 33.9.0 |
| Credenciales | androidx.credentials (+ play-services-auth) / googleid | 1.3.0 / 1.1.1 |
| Plugins | com.android.application / com.google.gms.google-services | 9.0.1 / 4.4.2 |
| Tests | junit / androidx-junit / espresso-core | 4.13.2 / 1.1.5 / 3.5.1 |

---

## 4. Base de datos y persistencia

### 4.1 Firebase Realtime Database

| Dato | Valor |
|---|---|
| Project ID | `airsense-c02fa` |
| Project number | `1000484765239` |
| URL RTDB | `https://airsense-c02fa-default-rtdb.firebaseio.com` |
| Apps registradas en `google-services.json` | `com.example.airsense` y `airsense.cl` |
| Proveedor Auth | Google Sign-In (marca "AirSense") |

**Nodos consumidos por la app (REST, Retrofit):**

| Endpoint | Uso |
|---|---|
| `GET airsense/actual.json?auth=<token>` | Lectura en vivo (polling) |
| `GET airsense/historial.json?auth=&orderBy=&limitToLast=` | Historial (`fetchHistoryFromFirebase`, por defecto 30 registros) |

**Esquema JSON de `/airsense/actual.json`** (`FirebaseSensorResponse`):

| Campo JSON | Alias aceptados | Tipo | Default | Notas |
|---|---|---|---|---|
| `temperature` | `temperatura`, `temp` | Float | 0 | °C |
| `humidity` | `humedad`, `hum` | Float | 0 | % HR |
| `gasRaw` | — | Int | 0 | señal bruta ADC |
| `co` | — | Float | 0 | ppm |
| `ch2o` | — | Float | 0 | ppm |
| `co2` | — | Int | 0 | ppm CO₂ equivalente |
| `aqi` | — | Int | 0 | índice |
| `timestamp` | — | Long | 0 | contador del dispositivo |
| `epoch` | — | Long? | null | segundos Unix; si `> 1_000_000_000` se usa `epoch*1000` como marca de tiempo, si no `System.currentTimeMillis()` |

**Resolución del token de autenticación** (`SensorRepository.resolveAuthToken`): primero el token manual guardado en DataStore (`firebase_auth`), si está vacío se usa el ID token de Firebase Auth del usuario. Si la respuesta es HTTP 401 con token, se reintenta sin token.

**Host:** se usa el valor por defecto salvo que en DataStore (`firebase_host`) haya otro distinto.

### 4.2 Jetpack DataStore (`airsense_user_prefs`)

| Clave | Tipo | Default | Propósito |
|---|---|---|---|
| `is_first_run` | Boolean | true | Mostrar onboarding |
| `theme_mode` | String | SYSTEM | `SYSTEM`/`LIGHT`/`DARK` |
| `dark_mode` | Boolean | — | Compatibilidad con versiones previas (migración al leer) |
| `notifications_enabled` | Boolean | true | Alertas activas |
| `use_fahrenheit` | Boolean | false | Unidad de temperatura |
| `cached_telemetry` | String (JSON) | "" | Última lectura (caché clima) |
| `last_notified_timestamp` | Long | 0 | Cooldown persistente |
| `last_notified_level` | String | GOOD | Nivel de la última alerta |
| `threshold_warning_ppm` | Int | 800 | Umbral precaución CO₂ |
| `threshold_danger_ppm` | Int | 1000 | Umbral peligro CO₂ |
| `threshold_max_temp` | Double | 35.0 | Temp. máxima |
| `threshold_min_humidity` | Int | 30 | HR mínima |
| `threshold_max_humidity` | Int | 70 | HR máxima |
| `firebase_host` | String | URL por defecto | Host RTDB |
| `firebase_auth` | String | "" | Token manual |

---

## 5. APIs y capa de red

### 5.1 `FirebaseSensorApiService`
- Retrofit + Gson + OkHttp con `HttpLoggingInterceptor` nivel `BODY`.
- Timeouts de conexión y lectura: 4000 ms.
- `SensorRepository.pollTelemetryStream()`: bucle cada `POLLING_INTERVAL_MS = 2500` ms en `Dispatchers.IO`; un `Channel.CONFLATED` permite refresco inmediato (`requestImmediateRefresh()`).
- Errores traducidos a mensajes: HTTP 401 → "Permiso denegado… Reglas de Firebase"; otros HTTP → "Error HTTP n"; `UnknownHostException` → "Sin conexión a Internet"; nodo vacío → "Base de datos vacía".
- Estados: lectura válida (`isValidDht11Reading`) → `AirSenseState.ActiveValid`; si no → `AirSenseState.Stale` con última métrica válida y motivo.

### 5.2 `WeatherApiService` / `WeatherRepository`
| Servicio | Endpoint |
|---|---|
| Open-Meteo clima | `GET https://api.open-meteo.com/v1/forecast` (`temperature_2m, relative_humidity_2m, weather_code, wind_speed_10m`) |
| Open-Meteo calidad del aire | `GET https://air-quality-api.open-meteo.com/v1/air-quality` (`european_aqi, us_aqi, pm2_5, pm10, carbon_monoxide, sulphur_dioxide`) |
| Google Air Quality (opcional) | `POST https://airquality.googleapis.com/v1/currentConditions:lookup?key=` (solo si se pasa `googleApiKey`) |

Fusión de datos: AQI = Google → Open-Meteo US → EU → 35; PM2.5 = Google → Open-Meteo → 8.0. Coordenadas por defecto: Santiago (-33.45, -70.66). Si todas las fuentes fallan se devuelve `Result.failure`. Caché offline: `saveCachedMetrics` / `getCachedMetrics` (JSON Gson en DataStore). Categorías AQI: ≤50 Excelente, ≤100 Moderada, ≤150 Dañina para grupos sensibles, ≤200 Mala, >200 Peligrosa.

> [!WARNING]
> `WeatherRepository` rellena CO, CH₂O, CO₂ y gasRaw con valores constantes (2.5 / 0.04 / 450 / 210) porque las APIs externas no los proveen.

---

## 6. Autenticación, seguridad y permisos

- **`AuthRepository`**: `CredentialManager` + `GetGoogleIdOption` (client ID web `default_web_client_id`) → `GoogleAuthProvider.getCredential` → `FirebaseAuth.signInWithCredential`. Expone `currentUser`, `authStateFlow`, `getValidIdToken()` y `signOut()` (también limpia el estado de Credential Manager). Maneja cancelación y ausencia de cuentas.
- **Enrutado inicial (`MainActivity`)**: primera ejecución → `OnboardingFragment`; si no, sin usuario Firebase → `LoginFragment`; si hay sesión → Inicio.
- **Permisos (Manifest)**: INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, CHANGE_NETWORK_STATE, CHANGE_WIFI_STATE, ACCESS_FINE/COARSE_LOCATION, POST_NOTIFICATIONS, BLUETOOTH/BLUETOOTH_ADMIN (≤API 30), BLUETOOTH_CONNECT, BLUETOOTH_SCAN, NEARBY_WIFI_DEVICES, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE.
- **`PermissionHelper`**: ubicación siempre; Bluetooth connect/scan desde API 31; notificaciones y Wi-Fi cercano desde API 33.
- Manifest: `usesCleartextTraffic="true"`, `allowBackup="true"`.

> [!CAUTION]
> Observaciones de seguridad detectadas (no modificadas): (1) `usesCleartextTraffic=true` no es necesario porque todo el tráfico usa HTTPS; (2) el logging OkHttp en nivel `BODY` expone tokens `?auth=` en logcat; (3) `google-services.json` con API key está versionado (práctica habitual en Android, pero conviene restringir la key en Google Cloud); (4) `isMinifyEnabled=false` en release.

---

## 7. Lógica de dominio y normativa

### 7.1 Modelos
- **`AirQualityMetrics`**: `aqi, aqiStatus, temperature, humidity, gasRaw, co, ch2o, co2, pm25, pm10, so2, timestamp, lastUpdated, isMawCalibrated`, con adaptadores (`temperatureCelsius`, `humidityPercentage`, `co2Ppm`, `pm25Ug`) y validadores `isValidDht11Reading()` (-10..80 °C, 0..100 %) y `isValidMqReading()` (CO₂ 0..10000).
- **`AirQualityLevel`**: `EXCELLENT, MODERATE, UNHEALTHY_SENSITIVE, UNHEALTHY, HAZARDOUS`.
- **`AirSenseState`** (sealed): `Connecting`, `WarmingUp(remainingSeconds)`, `ActiveValid(metrics, level)`, `Stale(lastValidMetrics, reason)`.
- **`SensorConnectionSource`**: `NONE`, `FIREBASE_CLOUD`.
- **`SensorDevice`**: `id, name, type, batteryLevel, isOnline, lastReading, referenceRange, description`.

### 7.2 Umbrales (`AirQualityThresholds`)

| Parámetro | Precaución | Peligro / Emergencia | Fuente |
|---|---|---|---|
| CO (ppm) | 15 | 40 | D.S. 594 LPP |
| CH₂O (ppm) | 0.10 | 0.30 | D.S. 594 LPA |
| CO₂ (ppm) | 800 (óptimo máx.) | 1000 | Alarma de ventilación |
| Temperatura (°C) | 24.5 | 26.7 | TGBH trabajo moderado |
| PM2.5 (µg/m³) | 38 | 170 | MMA Chile |
| PM10 (µg/m³) | 150 | 500 | MMA Chile |
| SO₂ (µg/m³) | 150 | 350 | MMA Chile |
| Humedad (%) | 30–70 (ajustable) | — | confort |

`isValid()` exige umbrales de aviso < peligro y humedad mín < máx ≤ 100.

### 7.3 `HysteresisCalculator`
Banda del 5 % (`hysteresisFactor = 0.05`) para evitar parpadeo de niveles. `calculateMetricsLevel` evalúa todas las métricas: si alguna supera su umbral de peligro → `HAZARDOUS` (se mantiene hasta bajar de 95 % del umbral); si supera alguna de precaución → `UNHEALTHY_SENSITIVE`; si no → `EXCELLENT`. `calculateLevel(currentPpm…)` es la variante solo por ppm (usada en tests).

### 7.4 `SensorsRepository`
Sanea dispositivos (lecturas `NaN`/`null` o batería fuera de 0..100 → offline) y métricas (NaN/fuera de rango → 22.4 °C, HR 0..100, negativos → 0). Genera 7 sensores: `sns_01` AQI, `sns_02` CO, `sns_03` CH₂O, `sns_04` CO₂, `sns_05` Temperatura, `sns_06` Humedad, `sns_07` Material particulado (PM2.5; PM10 y SO₂ en la descripción). Los niveles de batería mostrados son valores fijos de presentación, no telemetría real.

---

## 8. Notificaciones y monitoreo en segundo plano

- **`NotificationHelper`**: canal `airsense_alerts_channel` (importancia por defecto), ID 1001 (alerta) y 1002 (prueba). Cooldown 15 min (`DEFAULT_COOLDOWN_MILLIS`), se ignora si el nivel empeora (`AlertLevel`: GOOD ≤50, MODERATE ≤100, UNHEALTHY ≤200, HAZARDOUS). Hay versión con estado en memoria (`sendFriendlyThresholdAlertIfNeeded`) y persistente en DataStore (`sendAlertWithPersistentCooldown`). `shouldSendAlert` dispara si CO, CH₂O, CO₂, temperatura (<18 o >24.5), humedad (<30 o >60), PM2.5, PM10, SO₂ o AQI>50 superan límites. Mensajes empáticos/normativos por métrica.
- **`SensorMonitoringService`**: servicio en primer plano (`foregroundServiceType=connectedDevice`, `START_STICKY`), canal `airsense_monitoring_service_channel`, ID 2001. Observa `SensorRepository.observeSensorState`, actualiza la notificación persistente y envía alertas con cooldown persistente en DataStore (`sendAlertWithPersistentCooldown`) cuando el nivel es `UNHEALTHY_SENSITIVE`, `UNHEALTHY` o `HAZARDOUS`. Se inicia desde `MainActivity` si el permiso de notificaciones está concedido.

---

## 9. Interfaz de usuario

```mermaid
flowchart TD
    START((Inicio)) --> R{"MainActivity\nrouter"}
    R -- "primera vez" --> ONB[OnboardingFragment]
    R -- "sin sesión" --> LOG[LoginFragment]
    ONB --> HOME
    LOG --> HOME
    R -- "sesión activa" --> HOME[navigation_home]
    HOME <--> SENS[navigation_sensors]
    HOME <--> REC[navigation_recommendations]
    HOME <--> SET[navigation_settings]
    SENS --> DET["SensorDetailFragment\n(BottomSheet)"]
    SET -- "cerrar sesión" --> LOG
```

| Pantalla | Contenido principal |
|---|---|
| **Onboarding** | 3 diapositivas (ViewPager2); al terminar marca `is_first_run=false` |
| **Login** | Botón "Continuar con Google"; avisos por cancelación / sin cuenta / error |
| **Inicio** | Jerarquía: 1) nivel de gas (CO₂, CO, CH₂O, Raw) 2) gauge AQI 0–300 3) recomendación rápida 4) tarjetas temperatura/humedad. Sin conexión: valores enmascarados con `--` |
| **Sensores** | Tarjetas AQI/CO₂/Temp/HR + grilla de 7 dispositivos; pull-to-refresh; detalle en bottom sheet |
| **Consejos** | Recomendación prioritaria dinámica según umbrales + tarjetas informativas |
| **Ajustes** | Cuenta/cerrar sesión, notificaciones y prueba, tema (Sistema/Claro/Oscuro), °C/°F, permisos |

- `MainActivity`: toolbar con píldora "EN VIVO/OFFLINE", barra inferior oculta en login/onboarding/detalle, aplica tema desde DataStore.
- **`SharedAirSenseViewModel`** (activity-scoped): `airSenseState`, `airQualityMetrics`, `sensors`, `thresholds`, `isConnected`, `connectionSource`, `selectedSensor`; acciones `refreshTelemetry`, `selectSensor`, y utilidades (`updateThresholds`, `testFirebaseConnection`, `fetchHistory`, `fetchRealtimeWeather`).
- **Diseño**: colores claro `#0C4B59` (primario), `#149B93` (secundario), `#F2A027` (acento), semáforo AQI verde `#10B981` / ámbar `#F59E0B` / rojo `#EF4444`; modo oscuro con variantes (`values-night`). Detalle completo en `AIRSENSE_UI_DESIGN_SPEC.md`.

---

## 10. Auditoría, limpieza y pruebas

### 10.1 Código eliminado (sin referencias activas o roto)

| Elemento | Motivo |
|---|---|
| `app/src/test/.../qa/AirSenseSimQaFaultInjectionTest.kt` | Referenciaba clases inexistentes; **rompía la compilación de todos los tests** |
| `firmware-sim/` (secrets.h, qa_fault_injection_sim.cpp, WOKWI_QA_SCENARIOS.md) | Restos incompletos: faltaban `main.ino`, `diagram.json`, `wokwi.toml`, `airsense_contract.h` |
| `data/network/LocalSensorApiService.kt` | Solo un `typealias` obsoleto sin usos |
| `ui/main/MainPagerAdapter.kt`, `ui/main/AirSenseSharedViewModel.kt` | Clase vacía deprecada y `typealias` sin usos |
| `ui/home/HomeViewModel.kt`, `HomeUiState.kt` | ViewModel legacy reemplazado por `SharedAirSenseViewModel` |
| `ui/sensors/SensorsViewModel.kt`, `SensorsUiState.kt` | Ídem |
| `data/SecureStorageManager.kt` | Sin usos |
| `data/bluetooth/*` + `ChecksumValidatorTest.kt` | Subsistema Bluetooth simulado, nunca conectado a la app |
| `res/menu/menu_main.xml` | Plantilla sin referencias |
| `ExampleUnitTest.kt` | Test de plantilla (2+2) |
| Dependencias `biometric`, `security-crypto` y plugin `navigation-safeargs` | Sin usos / no aplicado |

### 10.2 Correcciones aplicadas
- `SettingsFragment`: eliminado `sharedViewModel` sin uso y el collector vacío de umbrales; `setupUnitToggleListener()` se registra una sola vez (antes se reasignaba en cada emisión).
- `NotificationHelper`: errata "Confort Ambient" → "Ambiental"; mensaje de temperatura alta incoherente ("ha bajado… o superado") corregido.
- `SensorMonitoringService`: ahora alerta también en `UNHEALTHY_SENSITIVE` (único nivel de aviso que emite `HysteresisCalculator`; antes el servicio solo alertaba en peligro máximo, dejando sin aviso el nivel de precaución).

### 10.3 Código con utilidad limitada (conservado, a decidir)
- `SharedAirSenseViewModel.updateThresholds / testFirebaseConnection / fetchHistory / fetchRealtimeWeather / updateMetrics` y `UserPreferencesManager.saveFirebaseConfig`: la UI actual no los invoca (la pantalla de ajustes ya no tiene formulario de Firebase ni de umbrales).
- `WeatherRepository`, `WeatherApiService`, modelos Google/Open-Meteo: solo accesibles vía `fetchRealtimeWeather` (sin llamadas) y tests.
- `SensorRepository.fetchHistoryFromFirebase`: sin consumidor en UI.
- `HysteresisCalculator.calculateLevel` y estados `WarmingUp`/`UNHEALTHY`/`MODERATE`: solo se usan en tests; `calculateMetricsLevel` nunca emite `MODERATE` ni `UNHEALTHY`.
- Strings de `strings.xml` de versiones anteriores (hogar/clima) sin uso probable.
- `AirQualityMetrics.isMawCalibrated`, `isValidMqReading`, `SensorConnectionSource`, campos de batería ficticios.

### 10.4 Pruebas

| Suite | Tipo | Cubre |
|---|---|---|
| `SensorRepositoryTest` | Unitaria | Estados Active/Stale, epoch, test directo, historial ordenado |
| `SensorsRepositoryTest` (nueva) | Unitaria | Sanitización de sensores/métricas y generación de 7 sensores en °C/°F |
| `HysteresisCalculatorTest` | Unitaria | Banda de histéresis |
| `NotificationHelperTest` | Unitaria | Niveles, reglas de envío, textos |
| `WeatherRepositoryTest` | Unitaria | Categorías AQI y parseo |
| `ExampleInstrumentedTest`, `NotificationModuleInstrumentedTest` | Instrumentadas | Package y canal de notificaciones (requieren dispositivo; no ejecutadas) |

**Resultado de la verificación posterior a los cambios:** ver sección 11.

---

## 11. Resultado de verificación

Comando: `gradlew.bat testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL** (1m 16s).

| Suite | Tests | Fallos |
|---|---|---|
| SensorRepositoryTest | 5 | 0 |
| SensorsRepositoryTest | 7 | 0 |
| HysteresisCalculatorTest | 4 | 0 |
| NotificationHelperTest | 10 | 0 |
| WeatherRepositoryTest | 2 | 0 |
| **Total** | **28** | **0** |

El APK debug se generó correctamente. Antes de la limpieza, `testDebugUnitTest` no compilaba (error en `AirSenseSimQaFaultInjectionTest.kt`).
