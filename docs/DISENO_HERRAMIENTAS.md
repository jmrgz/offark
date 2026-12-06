# Diseño: pestaña "Herramientas" (F29–F31i)

> Estado: propuesta, 17 nov 2026. Investigación con fuentes enlazadas.
> **[?]** = no verificado, hay que probarlo en un dispositivo real.

## 0. Resumen: lo que cambia los planes

| # | Hallazgo | Impacto |
|---|---|---|
| 1 | `android.hardware.GeomagneticField` **sigue en WMM-2020** en AOSP `main`. Su Javadoc dice "currently uses WMM-2020 which is valid until 2025" ([fuente](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/hardware/GeomagneticField.java)). No hay commit a WMM2025 | **No basta.** En 2026 ya está fuera de validez. Hay que llevar WMM2025 nosotros |
| 2 | WMM2025: **dominio público** ("The WMM source code is in the public domain and not licensed or under copyright"), válido 2025.0–2030.0 ([NCEI](https://www.ncei.noaa.gov/products/world-magnetic-model)). Son 2 tablas de grado 12: en Kotlin ocupan **~4 KB** (medido en [sol/WorldMagneticModel2025.kt](https://github.com/kylecorry31/sol/blob/main/src/main/kotlin/com/kylecorry/sol/science/geophysics/WorldMagneticModel2025.kt), 74 líneas) | Cabe en `commonMain` como código Kotlin puro. Funciona también en wasm |
| 3 | `CameraManager.setTorchMode` **no pide `CAMERA`**: la referencia no pone "Requires CAMERA", y sí lo pone en `openCamera` ([ref](https://developer.android.com/reference/android/hardware/camera2/CameraManager#setTorchMode(java.lang.String,%20boolean))). Pero la linterna **se apaga si nuestra app muere** ("If the latest application that turned on the torch mode exits, the torch mode will be turned off") | Linterna/SOS sin permisos. Para SOS con la pantalla apagada hace falta un servicio en primer plano |
| 4 | Trail Sense: código **MIT** ([LICENSE](https://github.com/kylecorry31/Trail-Sense/blob/main/LICENSE)). Su guía de supervivencia es **CC BY-SA 4.0** ([fuente](https://github.com/kylecorry31/Trail-Sense/blob/main/SURVIVAL_GUIDE_LICENSE.md)). Su núcleo de cálculo, `sol`, es MIT pero **solo JVM** (`kotlin("jvm")`, usa `java.time`) | Podemos copiar algoritmos con su aviso MIT, sea cual sea la licencia de OffArk. **No** copiar textos de su guía (obligaría a CC BY-SA en `content/`) |
| 5 | Exact alarms: `SCHEDULE_EXACT_ALARM` **no se concede por defecto** en instalaciones nuevas con target ≥ 33 ([doc](https://developer.android.com/develop/background-work/services/alarms/schedule)). Doze **ignora los wake locks** y retrasa las alarmas normales ([doc](https://developer.android.com/training/monitoring-device-state/doze-standby)) | v1: temporizadores con la pantalla encendida (sin permisos). Pantalla apagada: fase 2, opcional |

**Resultado:** casi toda la pestaña se puede hacer **sin permisos con diálogo**. Solo el GPS (al abrirlo) y, de forma opcional, notificaciones y alarmas exactas.

## 1. Permisos por herramienta

La app hoy no pide **ningún** permiso. Propuesta:

| Herramienta | Permiso | Tipo | Cuándo |
|---|---|---|---|
| Brújula, nivel, barómetro, sol/luna, Morse por pantalla/sonido, silbato, metrónomo | ninguno | — | — |
| Linterna / SOS por flash | ninguno (`setTorchMode`) [?] confirmarlo en 2–3 marcas | — | — |
| Vibración (metrónomo, fin de temporizador) | `VIBRATE` | normal (se concede al instalar, sin diálogo) | siempre |
| Mantener la pantalla encendida | ninguno (`FLAG_KEEP_SCREEN_ON`; el wake lock sí pediría `WAKE_LOCK`) ([doc](https://developer.android.com/develop/background-work/background-tasks/awake/screen-on)) | — | mientras la herramienta está abierta |
| GPS | `ACCESS_FINE_LOCATION` (+ `COARSE`, obligatorio declararlo junto con FINE desde Android 12) | runtime | **solo** al abrir la herramienta GPS |
| Fase 2: SOS/metrónomo/temporizador con pantalla apagada | `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | normal | al pulsar "seguir en segundo plano" |
| Fase 2: notificación visible del servicio | `POST_NOTIFICATIONS` | runtime (13+), **opcional**: sin ella el servicio funciona y aparece en el Administrador de tareas ([doc](https://developer.android.com/develop/ui/views/notifications/notification-permission)) | idem |
| Fase 2: avisos de medicación a la hora exacta | `SCHEDULE_EXACT_ALARM` | acceso especial, lo concede el usuario en Ajustes | opcional |

Se descartan: `CAMERA`, `FLASHLIGHT` (Trail Sense lo declara, pero es un permiso heredado que la API camera2 no exige [?]), `ACCESS_BACKGROUND_LOCATION`, `USE_EXACT_ALARM` (Google Play lo reserva a apps de alarma/calendario) e `INTERNET`.

## 2. Arquitectura (expect/actual)

```
commonMain/tools/
├── algo/            Kotlin puro, con tests, sin plataforma
│   ├── Wmm2025.kt        coeficientes + armónicos esféricos → declinación
│   ├── SunMoon.kt        orto/ocaso, crepúsculos, fase lunar
│   ├── Coords.kt         decimal ↔ GMS ↔ UTM ↔ MGRS
│   ├── Morse.kt          texto → secuencia de pulsos (SOS = ··· --- ···)
│   ├── Pressure.kt       tendencia de 3 h → pictograma
│   └── LowPass.kt        filtro de ángulos (seno/coseno, sin salto 359→0)
├── ToolsPlatform.kt  expect: interfaces de sensores y salidas
└── ui/               pantallas Compose comunes
androidMain/tools/    actual: SensorManager, CameraManager, AudioTrack, Vibrator, LocationManager
wasmJsMain/tools/     actual: Web Audio, Geolocation, DeviceOrientation, Vibration API o "simulado"
```

Interfaces comunes (`commonMain`):

```kotlin
interface HeadingSource  { val heading: Flow<Heading?>; val accuracy: Flow<Accuracy> }  // magnético
interface LocationSource { suspend fun fix(timeoutMs: Long): Fix?; val updates: Flow<Fix> }
interface PressureSource { val hPa: Flow<Float>? }        // null = no hay sensor
interface Torch          { val available: Boolean; fun set(on: Boolean) }
interface Tone           { fun beep(hz: Int, ms: Int); fun startSiren(); fun stop() }
interface Haptics        { fun pulse(ms: Int) }
interface KeepAwake      { fun hold(on: Boolean) }
expect fun toolsPlatform(): ToolsPlatform   // agrupa todo lo anterior
```

Regla: **los algoritmos nunca dependen de la plataforma**. Así se prueban con `commonTest` y funcionan en la vista previa web.

## 3. Brújula (F31b)

| Tema | Decisión | Fuente |
|---|---|---|
| Sensor | Primero `TYPE_ROTATION_VECTOR` (fusiona acelerómetro, giroscopio y magnetómetro). Si no existe: `getRotationMatrix(accel, mag)` + `getOrientation()`. No usar `TYPE_GAME_ROTATION_VECTOR` (no apunta al norte) | [Position sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_position) |
| Orientación de la pantalla | `remapCoordinateSystem()` según la rotación del display | idem |
| Filtrado | Paso bajo sobre **sen/cos** del azimut (α ≈ 0,1–0,2), nunca sobre grados (salto 359→0). Ritmo `SENSOR_DELAY_UI` | — |
| Límite de frecuencia | En Android 12+ el magnetómetro tiene la frecuencia limitada (cifra exacta [?]) salvo con `HIGH_SAMPLING_RATE_SENSORS`. Para una brújula sobra | idem |
| Calibración | `onAccuracyChanged`: si es `UNRELIABLE`/`LOW` → tarjeta "Mueve el móvil en forma de 8" (animación). La doc lo recomienda: "waving the device in a figure-8 pattern" | idem |
| Interferencia metálica | Calcular el módulo del campo (μT) de `TYPE_MAGNETIC_FIELD`. Si se aleja de lo esperado (WMM da la intensidad total para el lugar, unos 25–65 μT), aviso: "Aléjate de metal, imanes, coches y fundas con imán" | — |
| Norte verdadero | `verdadero = magnético + declinación`. Declinación con **nuestro WMM2025** (§3.1). Interruptor "Norte magnético / verdadero", con la declinación visible ("Declinación: 1,2° E") | — |
| Sin GPS | Declinación con la última posición conocida o con una zona elegida a mano (lista de provincias/países). En España varía unos pocos grados, así que la zona basta | [?] dato de magnitud: comprobarlo con la calculadora NCEI |
| Zonas polares | WMM no es fiable donde H < 2000 nT (zonas de bloqueo) → aviso | [NCEI](https://www.ncei.noaa.gov/products/world-magnetic-model) |

### 3.1 WMM2025 offline

| Opción | Pros | Contras |
|---|---|---|
| A. `GeomagneticField` del sistema | 0 bytes | WMM-2020, **caducado**; solo Android |
| **B. Nuestro `Wmm2025.kt` en commonMain** (recomendada) | Dominio público, ~4 KB, funciona en wasm, preciso hasta 2029 | Hay que escribir unas 150 líneas (Legendre de Schmidt + variación secular) |
| C. Leer `WMM.COF` como recurso | Sustituible sin recompilar | Parser extra, sin ventaja real |

- Algoritmo de referencia: el informe técnico de NOAA (el mismo que cita AOSP). Se puede adaptar el bucle de AOSP `GeomagneticField` (Apache-2.0) o el de `sol` (MIT) cambiando los coeficientes.
- Test: los valores de prueba oficiales `WMM2025testvalues.pdf` ([NCEI](https://www.ncei.noaa.gov/sites/default/files/2025-02/WMM2025testvalues.pdf)).
- Caducidad: en 2030 la app debe avisar ("Modelo magnético caducado") y seguir funcionando. Hay que actualizar a WMM2030 (diciembre de 2029, previsiblemente).

## 4. Linterna, SOS, Morse, silbato (F29)

| Pieza | Diseño | Fuente |
|---|---|---|
| Linterna | `CameraManager.setTorchMode(id, on)` (API 23+, minSdk 26 OK). Buscar la cámara con `FLASH_INFO_AVAILABLE`. Escuchar `TorchCallback` (otra app o la cámara pueden apagarla) | [CameraManager](https://developer.android.com/reference/android/hardware/camera2/CameraManager) |
| Intensidad | API 33+: `turnOnTorchWithStrengthLevel` si `FLASH_INFO_STRENGTH_MAXIMUM_LEVEL > 1` (opción "ahorro de batería") | idem |
| Errores | `CameraAccessException.CAMERA_IN_USE` → "Cierra la cámara". Sin flash → solo pantalla | idem |
| SOS/Morse por flash | `Morse.kt` → pulsos (punto = 1 u, raya = 3 u, entre símbolos 1 u, entre letras 3 u, entre palabras 7 u). Unidad configurable (200–400 ms). Bucle con coroutine `delay` y la pantalla encendida | — |
| Pantalla como luz | Pantalla blanca (o roja en el tema Noche) con brillo máximo (`WindowManager.LayoutParams.screenBrightness = 1f`; sin permiso, solo afecta a nuestra ventana) | — |
| Estroboscopio | Pantalla o flash. **Aviso de fotosensibilidad** antes de activarlo y frecuencia limitada por defecto a **≤ 3 destellos/s** (criterio WCAG 2.3.1); más rápido solo tras confirmar | [WCAG 2.3.1](https://www.w3.org/WAI/WCAG22/Understanding/three-flashes-or-below-threshold.html) |
| Silbato / alarma | `AudioTrack` en modo `MODE_STREAM`, onda cuadrada o senoidal de ~3 kHz (zona de máxima sensibilidad del oído [?]) o barrido "sirena" 1–3 kHz. `USAGE_ALARM` para que suene aunque el volumen multimedia esté a 0 [?] | — |
| Sonido Morse | Mismo motor: tono de 600–800 Hz | — |

Cuidado: la linterna larga calienta el móvil y gasta batería. Mostrar el tiempo encendida.

## 5. Metrónomo de RCP y temporizadores (F31g)

| Herramienta | Diseño |
|---|---|
| Metrónomo RCP | **110/min** fijo (rango 100–120 de las guías ERC/AHA). Clic de audio generado con `AudioTrack` (precisión de muestra, no `delay`), pulso de vibración de 30–50 ms y círculo que late. Contador de ciclos 30:2 opcional. Pantalla siempre encendida |
| Torniquete | **No es un temporizador, es un registro**: guardar la hora de colocación (reloj de pared + `elapsedRealtime`) en Settings. Mostrar "colocado a las 14:32 · hace 47 min" y un texto para escribir en la frente o la etiqueta del herido ("T 14:32"). Sobrevive a que maten la app |
| Hervir agua | Cuenta atrás de 1 min (3 min por encima de 2000 m) desde el **hervor fuerte** |
| Lejía | 30 min (60 si el agua está fría o turbia, según la guía de agua) |
| Medicación | Lista "siguiente toma a las HH:MM". La hora se guarda; se avisa si la app está abierta |

Valores (minutos, altitud): los define el **contenido** (`content/…/agua`), no el código. La herramienta lee un parámetro para que guía y herramienta no se contradigan.

### 5.1 ¿Cómo seguir con la pantalla apagada? (opciones, de menos a más permisos)

| Nivel | Mecanismo | Permisos | Fiabilidad |
|---|---|---|---|
| **0 (v1, recomendado)** | Herramienta en primer plano + `FLAG_KEEP_SCREEN_ON` + tiempos guardados como **marcas de tiempo** (si la app muere, al volver se ve el tiempo real transcurrido) | ninguno | Total mientras la pantalla esté encendida |
| 1 | Alarma inexacta `setAndAllowWhileIdle` para el fin del temporizador | ninguno | Puede llegar tarde: en Doze, como mucho 1 cada 9 min por app; sin Doze, "within one hour" en Android 12+ ([doc](https://developer.android.com/develop/background-work/services/alarms/schedule)). **No sirve** para hervir/lejía; vale como recordatorio de medicación "aproximado" |
| 2 (fase 2) | Servicio en primer plano `specialUse` (Trail Sense hace esto mismo para su temporizador de potabilizar agua: `PROPERTY_SPECIAL_USE_FGS_SUBTYPE = "timer"`, ver su [manifest](https://github.com/kylecorry31/Trail-Sense/blob/main/app/src/main/AndroidManifest.xml)) mientras suenan el metrónomo, el SOS o la cuenta atrás | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` (normales) | Proceso vivo. **Ojo:** en Doze los wake locks se ignoran. Un `AudioTrack` sonando probablemente mantiene la CPU despierta [?]. Una cuenta atrás silenciosa de 30 min podría retrasarse [?] |
| 3 (opcional) | `setAlarmClock()` para fin de cuenta atrás o medicación: el sistema sale de Doze para dispararla | `SCHEDULE_EXACT_ALARM` (el usuario lo concede en "Alarmas y recordatorios"; comprobar `canScheduleExactAlarms()`) | Máxima |

Notas:
- `shortService` (sin permiso de tipo) dura ~3 min ([doc](https://developer.android.com/develop/background-work/services/fgs/service-types)): sirve para "hervir 1 min", no para la lejía.
- `mediaPlayback` sería el tipo natural para el metrónomo con sonido, pero Play podría considerarlo un uso indebido [?]. `specialUse` exige justificarlo en Play Console; fuera de Play no importa.
- No pedir `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: Play lo restringe y no hace falta.

## 6. GPS sin datos (F31c)

| Tema | Diseño | Fuente |
|---|---|---|
| Proveedor | `LocationManager.GPS_PROVIDER` (plataforma, **sin Google Play Services**). Comprobar `hasProvider`/`isProviderEnabled`. Si la ubicación está desactivada → botón a `Settings.ACTION_LOCATION_SOURCE_SETTINGS` | [LocationManager](https://developer.android.com/reference/android/location/LocationManager) |
| API | `getCurrentLocation(GPS_PROVIDER, …)` en API 30+, `requestLocationUpdates` en 26–29 (`LocationManagerCompat` de androidx.core unifica ambos). Mostrar satélites con `GnssStatus.Callback` | idem |
| Permiso | Pedir `ACCESS_FINE_LOCATION` **al abrir la herramienta**, nunca al arrancar la app. Si solo se concede la aproximada: avisar de que la posición está difuminada | idem |
| Tiempo hasta el primer fijo | Sin red (sin A-GPS) es un arranque en frío: **~2–4 min típico, hasta 12,5 min** en el peor caso (almanaque completo). Mostrar "Buscando satélites… sal al exterior, cielo despejado" y un contador | [TTFF (Wikipedia)](https://en.wikipedia.org/wiki/Time_to_first_fix) |
| Datos predichos | Algunos móviles guardan efemérides predichas (PSDS/XTRA) descargadas cuando había red. Pueden acelerar el fijo durante unos días [?] (depende del fabricante) | — |
| "Volver al punto" | Guardar puntos (coche, campamento): rumbo y distancia (haversine/Vincenty) combinados con la brújula | — |
| Registro de ruta | Fase 2. Con la pantalla apagada necesita un servicio `location`, que es mucho más intrusivo. En v1 solo puntos sueltos | [FGS types](https://developer.android.com/develop/background-work/services/fgs/service-types) |

### 6.1 Formatos y compartir

| Formato | Implementación | Licencia |
|---|---|---|
| Decimal, GMS, GM decimal | Fórmulas triviales en `Coords.kt` | propia |
| UTM / MGRS (WGS84) | Serie de Krüger (transversa de Mercator) + letras de banda/cuadrado de 100 km. Referencias: `sol` ([UTM/MGRS](https://github.com/kylecorry31/sol/tree/main/src/main/kotlin/com/kylecorry/sol/science/geography/formatting), MIT; usa Geo-Coordinate-Conversion-Java con licencia estilo GDAL/MIT) o [NGA mgrs-java](https://github.com/ngageoint/mgrs-java) (MIT, solo JVM) | MIT → copiar el aviso a `files/licenses/` |
| Recomendación | **Portar a `commonMain`** (unas 300 líneas) y probar contra mgrs-java en un test JVM. Así funciona también en wasm | — |

Compartir:
- **SMS**: `Intent(ACTION_SENDTO, "smsto:")` con el texto: "Estoy en 40.4168, -3.7038 (30T 440291 4474254) ±8 m 14:32". **No necesita permiso** porque lo envía la app de SMS. Recordar que el SMS funciona con poca cobertura.
- **QR**: generar en el móvil con [qrcode-kotlin](https://github.com/g0dkar/qrcode-kotlin) (MIT, KMP; el soporte wasmJs no está confirmado [?]) o con un codificador QR propio pequeño. Contenido: `geo:40.4168,-3.7038`. Leer QR exige `CAMERA`: fase 2.
- **Abrir en un mapa**: `geo:` URI (Organic Maps y OsmAnd lo aceptan; ver DISENO_PENDRIVE).

## 7. Barómetro y sol/luna (F30, F31e)

| Herramienta | Diseño | Fuente |
|---|---|---|
| Barómetro | `Sensor.TYPE_PRESSURE` **no siempre existe** (sobre todo en gama baja). Si falta, se oculta la herramienta. Tendencia: diferencia en 3 h (≥ 1,6 hPa/3 h de caída = empeora, regla clásica [?]). Muestrear en segundo plano exige servicio: en v1 solo se registra mientras la app está abierta y se pide "deja la app abierta 3 h" o se usan lecturas manuales | [Environment sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_environment) |
| Altímetro | `SensorManager.getAltitude(p0, p)` con p0 = 1013,25 o calibrado con GPS | idem |
| Sol | Algoritmo NOAA (Meeus simplificado; obra del Gobierno de EE.UU., dominio público [?]) o port de [suncalc](https://github.com/mourner/suncalc) (**BSD-2-Clause**). Orto/ocaso, crepúsculo civil, "horas de luz restantes" | — |
| Luna | Fase e iluminación (suncalc) | — |
| Sin hora fiable | Si la batería se agotó y el reloj se reinició, avisar. La hora del fijo GPS sirve para corregirla (`Location.time`) | — |

## 8. Trail Sense (F31i)

| Pregunta | Respuesta |
|---|---|
| Licencia del código | **MIT**, © 2020 Kyle Corry ([LICENSE](https://github.com/kylecorry31/Trail-Sense/blob/main/LICENSE)). Las librerías del mismo autor, [sol](https://github.com/kylecorry31/sol) y [andromeda](https://github.com/kylecorry31/andromeda), también son MIT |
| Guía de supervivencia | **CC BY-SA 4.0** → si la reutilizamos, el contenido derivado debe ser CC BY-SA. No mezclarla con `content/` salvo que se decida esa licencia |
| ¿Qué implica copiar código MIT? | Incluir el aviso de copyright y la licencia (`files/licenses/trail-sense-mit.txt`). **No impone** licencia a OffArk |
| Dependencias de sol | osgb, Geo-Coordinate-Conversion-Java (GDAL/MIT-like), un trozo de AOSP (Apache-2.0) y NASA Open Source Agreement 1.3 (**incompatible con GPL**; revisar qué ficheros la usan antes de copiar astronomía [?]) |
| ¿Usar `sol` como dependencia? | Posible solo en `androidMain` (JVM, `java.time`). Su README dice "intended for my use only… there isn't any documentation": **API inestable**. Mejor **copiar o portar** las funciones concretas a `commonMain` |
| ¿Y andromeda? | Envoltorios de Android (sensores, linterna, etc.). Útil como referencia, pero no aporta mucho sobre la API directa |
| Qué reutilizar | WMM2025 (coeficientes; son dominio público, así que da igual), formateo UTM/MGRS, tendencia de presión y su clasificador, Morse, ideas de UX (calibración, aviso de metal) |
| Alternativa | Recomendar **instalar Trail Sense** desde el pendrive (F-Droid/GitHub) para las herramientas avanzadas que no hagamos (navegación con fotos de mapas, pedómetro, mareas). Añadirlo al catálogo como `trailsense_apk` |

## 9. Vista previa web (wasmJs)

| Herramienta | En navegador | Implementación `actual` |
|---|---|---|
| Algoritmos (WMM, sol, coordenadas, Morse) | ✅ iguales | commonMain |
| Silbato, Morse sonoro, metrónomo | ✅ | Web Audio (`OscillatorNode`) |
| Pantalla/estroboscopio | ✅ | Compose |
| Vibración | ⚠️ solo Chrome Android | `navigator.vibrate` o no-op |
| GPS | ⚠️ `navigator.geolocation` (exige contexto seguro; `localhost` lo es) | o posición simulada |
| Brújula | ⚠️ `deviceorientationabsolute`: disponibilidad limitada (no es Baseline) y exige HTTPS ([MDN](https://developer.mozilla.org/en-US/docs/Web/API/Window/deviceorientationabsolute_event)) | **simulada** (deslizador de rumbo) |
| Linterna | ❌ | `available = false` → solo pantalla |
| Barómetro | ❌ | oculto |
| Temporizadores | ✅ mientras la pestaña esté abierta | `setTimeout` |

Recomendación: en wasm, todo con un `SimulatedToolsPlatform` (rumbo y posición manuales), salvo el audio. La vista previa sirve para revisar la UI, no para probar los sensores.

## 10. Plan de implementación

| Paso | Qué | Permisos nuevos |
|---|---|---|
| 1 | `commonMain/tools/algo` + tests: Morse, WMM2025 (contra los test values de NCEI), coordenadas (contra mgrs-java en un test JVM), sol/luna | — |
| 2 | Pestaña Herramientas + linterna/pantalla/SOS/silbato + aviso de fotosensibilidad | `VIBRATE` |
| 3 | Metrónomo RCP + registro de torniquete + cuentas atrás (nivel 0) | — |
| 4 | Brújula (rotation vector, calibración, metal, norte verdadero) | — |
| 5 | GPS + formatos + SMS/QR + "volver al punto" | `ACCESS_FINE/COARSE_LOCATION` (runtime, al abrir) |
| 6 | Barómetro/altímetro (si hay sensor) | — |
| 7 (fase 2) | Servicio `specialUse` para seguir con la pantalla apagada; alarma exacta opcional | `FOREGROUND_SERVICE(_SPECIAL_USE)`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM` (opcionales) |

Actualizar la ficha de licencias (`files/licenses/`) con cada código MIT/BSD copiado, y el README ("la APK no pide permisos" deja de ser cierto en el paso 2: `VIBRATE` es de instalación, sin diálogo).

## 11. Pendiente de verificar (dispositivo real)

- [ ] `setTorchMode` sin `CAMERA` ni `FLASHLIGHT` en Samsung, Xiaomi y Pixel.
- [ ] `USAGE_ALARM` suena con el móvil en silencio o "No molestar".
- [ ] `AudioTrack` en un servicio `specialUse` mantiene el ritmo de 110/min con la pantalla apagada y en Doze.
- [ ] Tiempo real hasta el primer fijo en modo avión (3 móviles, exterior).
- [ ] Umbral de intensidad del campo magnético para el aviso de metal (falsos positivos).
- [ ] Cifras de tendencia barométrica y de umbrales de color: buscar una fuente meteorológica (AEMET/WMO) antes de publicarlas.
