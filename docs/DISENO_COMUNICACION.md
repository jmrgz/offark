# Diseño: fase 4, comunicar sin red (F6–F11)

> Estado: propuesta, 17 nov 2026. Investigación con fuentes enlazadas.
> **[?]** = no verificado, hay que comprobarlo en el código fuente o en un dispositivo real.
> Decisión de partida (ARQUITECTURA.md): sin hardware extra; sneakernet → Bitchat → Reticulum; Meshtastic solo opcional; **interoperar con protocolos existentes, no inventar uno**.
>
> **Actualización (nov 2026):** la red mesh automática (bloque 4: F8, F6f, F6g, F11) tiene su diseño en **[DISENO_MESH.md](DISENO_MESH.md)**. Cambia la recomendación de §4 y §5: enlace BLE propio (OAM) que lleva mensajes LXMF sin modificar, en vez de reimplementar Bitchat; Bitchat y Reticulum BLE pasan a fases de interoperabilidad.

## 0. Resumen: lo que cambia los planes

| # | Hallazgo | Impacto |
|---|---|---|
| 1 | **LXMF ya tiene "mensajes en papel"**: un mensaje LXMF cifrado se puede codificar como QR o como URI `lxm://…` para transporte analógico; Sideband lo abre ([LXMF README](https://github.com/markqvist/LXMF), [PyPI lxmf](https://pypi.org/project/lxmf/0.3.0)) | El **sneakernet v1 no necesita formato propio**: usar LXMF (QR `lxm://` + ficheros en el pendrive). Interopera desde el día 1 con Sideband/Columba y deja la fase Reticulum a medio hacer |
| 2 | Una **identidad Reticulum = X25519 (cifrar) + Ed25519 (firmar)**. Bitchat usa **los mismos tipos de clave**: Noise con Curve25519 + firma Ed25519 ([WHITEPAPER](https://github.com/permissionlesstech/bitchat/blob/main/WHITEPAPER.md)) | Un único par de claves por usuario en OffArk sirve para los tres transportes (direcciones distintas, mismas primitivas). Reutilizar la misma clave en dos protocolos: revisar [?] |
| 3 | **Licencias de Bitchat partidas**: iOS/macOS `permissionlesstech/bitchat` = **Unlicense** (dominio público); **Android `bitchat-android` = GPL-3.0** ([LICENSE.md](https://github.com/permissionlesstech/bitchat-android/blob/main/LICENSE.md); su README dice "public domain", el fichero dice GPL-3) | **No copiar código de bitchat-android** salvo que OffArk sea GPL-3. Implementar a partir del whitepaper + código Swift (dominio público) |
| 4 | El whitepaper de Bitchat (v2.0, 6 jul 2026) define cripto, TTL, fragmentación y courier, pero **no** los UUID BLE, anchos de campo ni codificación de filtros GCS | Interoperar a nivel de bytes exige leer el código Swift y probar contra la app real. Esfuerzo alto |
| 5 | **Reticulum y LXMF usan la "Reticulum License"**: MIT + 2 restricciones (no sistemas que puedan dañar personas; **no usarlo, ni indirectamente, para crear datasets de entrenamiento de IA/ML**) ([LICENSE](https://github.com/markqvist/Reticulum/blob/master/LICENSE), [LXMF](https://raw.githubusercontent.com/markqvist/LXMF/master/LICENSE)). No es una licencia OSI | Embeber la implementación Python (Chaquopy) arrastra esa licencia. Choca en espíritu con F20 (fine-tuning) solo si el software Reticulum se usa para crear el dataset [?] |
| 6 | Hay **ports Kotlin MPL-2.0**: `reticulum-kt` (API 26+, AutoInterface, TCP, BLE mesh, RNode…) y `LXMF-kt`, usados por la app **Columba** (MPL-2.0) ([reticulum-kt](https://github.com/torlando-tech/reticulum-kt), [LXMF-kt](https://github.com/torlando-tech/LXMF-kt), [Columba](https://github.com/torlando-tech/columba)). El autor avisa: "experimental", "casi totalmente generado por IA", "probablemente no deberías usarlo" | Camino nativo posible sin Python y con licencia compatible con cualquier licencia de OffArk, pero **requiere auditoría** antes de confiarle claves. Alternativa Rust: `Reticulum-rs` (MIT, sin LXMF ni Android confirmados) |
| 7 | **Reticulum por wifi necesita el permiso `INTERNET`**: en Android abrir cualquier socket (incluso UDP de red local) exige `INTERNET` ([Manifest.permission](https://developer.android.com/reference/android/Manifest.permission#INTERNET)). Además, con targetSdk ≥ 37 (Android 17) el tráfico de red local pide el permiso de ejecución **`ACCESS_LOCAL_NETWORK`** ([doc](https://developer.android.com/privacy-and-security/local-network-permission)) | **Rompe la política "sin INTERNET"** del app/README.md. Decisión del propietario: variante/flavor aparte o lanzar una app externa (Sideband/Columba) |
| 8 | **Escanear un QR sin permiso `CAMERA`** es posible: `ACTION_IMAGE_CAPTURE` abre la cámara del sistema y devuelve la foto, siempre que la app **no declare** `CAMERA` (si la declara y no está concedido → `SecurityException`) ([MediaStore](https://developer.android.com/reference/android/provider/MediaStore#ACTION_IMAGE_CAPTURE)). Desde Android 11 solo resuelve a cámaras preinstaladas ([cambios 11](https://developer.android.com/about/versions/11/behavior-changes-11#media-capture)). También: selector de fotos (sin permiso) y registrar `lxm://` para que el lector QR de la cámara del sistema abra OffArk | v1 sin `CAMERA`. Los **QR animados** (varios por segundo) sí necesitan cámara en vivo → `CAMERA`, opcional y separado |
| 9 | **Meshtastic `protobufs` = GPL-3.0** ([repo](https://github.com/meshtastic/protobufs)). El API BLE está documentado (servicio `6ba1b218-…`) ([client API](https://meshtastic.org/docs/development/device/client-api/)) | Generar código de los `.proto` puede contaminar con GPL-3 [?]. Para "solo opcional": lanzar la app Meshtastic, no integrarlo |
| 10 | `bitchat-android` declara **31 permisos** (incluido `INTERNET` para Nostr, `CAMERA`, `RECORD_AUDIO`, ubicación en segundo plano) ([manifest](https://github.com/permissionlesstech/bitchat-android/blob/main/app/src/main/AndroidManifest.xml)) | Nuestro adaptador implementa solo la malla BLE: sin Nostr, sin `INTERNET`. Ver §6 |

## 1. Arquitectura

Una **bandeja única** (F7) y varios **transportes** intercambiables. El mensaje es siempre un LXMF; el transporte solo lo mueve.

```
         UI: Bandeja · Contactos · "Estoy bien" · SOS · Tablón (F11)
                               │
                 MessageStore (commonMain, cifrado en reposo)
                 dedup por message-id · TTL · estado (pendiente/entregado/llevado)
                               │
     ┌──────────────┬──────────┴─────────┬───────────────┬──────────────┐
  QrTransport   UsbTransport       BitchatTransport  ReticulumTransport  (Meshtastic)
  (F6, sin       (F6, SAF,          (F8, BLE,         (F9, wifi local,   (F10, app
   permisos)      sin permisos)      Nearby devices)   INTERNET)          externa)
```

| Pieza | Dónde | Nota |
|---|---|---|
| `Identity` (X25519 + Ed25519) | `commonMain` interfaz, `androidMain` actual | Privadas cifradas con una clave AES-GCM del Keystore (como `SecurePlanStore`) |
| `LxmfCodec` (empaquetar, firmar, cifrar, `lxm://`) | `commonMain` puro Kotlin + cripto `expect` | Tests contra vectores generados con LXMF Python |
| `Transport` (`expect interface`) | uno por fichero | wasmJs: solo QR de prueba, "no disponible" para el resto |

## 2. Cripto en Android sin dependencias pesadas

| Opción | Qué da | Licencia / tamaño | Veredicto |
|---|---|---|---|
| Plataforma (Conscrypt / Keystore) | X25519 "limitado" desde **Android 14** ([Conscrypt](https://source.android.com/docs/core/ota/modular-system/conscrypt)); Keystore con Curve25519 según nivel de KeyMint [?]; Ed25519 no garantizado | 0 KB | ❌ con minSdk 26 no llega |
| **Bouncy Castle** (`bcprov`, API ligera) | X25519, Ed25519, AES-CBC/GCM, HMAC, HKDF, ChaCha20-Poly1305 | MIT ([licencia](https://www.bouncycastle.org/licence.html)); jar ~8 MB, tras R8 cientos de KB [?] | ✅ **Recomendada**: puro Java, cubre LXMF y Noise |
| Tink | X25519/Ed25519/AEAD de alto nivel | Apache-2.0 ([tink-java](https://github.com/tink-crypto/tink-java)); ~1–2 MB [?] | 🟡 API pensada para sus propios formatos, no para LXMF/Noise |
| libsodium (lazysodium) | Todo, nativo y rápido | MPL-2.0 [?]; `.so` por ABI ~1 MB [?] | 🟡 solo si hace falta rendimiento |

Primitivas de Reticulum: X25519 + Ed25519, HKDF, AES-CBC + HMAC-SHA256 ("Token"); el README de LXMF dice AES-128 y versiones recientes de RNS usan AES-256 [?] → fijar con vectores de prueba.

## 3. Sneakernet v1 (F6–F7)

### 3.1 Formato

| Campo | Valor | Fuente |
|---|---|---|
| Contenedor | Mensaje LXMF: destino 16 B + origen 16 B + firma Ed25519 64 B + payload msgpack `[timestamp, title, content, fields]`; ~111 B de sobrecarga | [LXMF](https://github.com/markqvist/LXMF) |
| Cifrado | Al destino (clave X25519 del contacto), como mensaje "paper" | idem |
| ID | SHA-256(destino + origen + payload) → **dedup** | idem |
| Texto en QR | URI `lxm://<base64url>` | idem; formato exacto: leer `LXMessage.py` [?] |
| Fichero en el USB | `OffArk/mensajes/<msgid-hex>.lxm` (bytes LXMF) | propio |

### 3.2 Tipos de mensaje (en `fields`)

| Tipo | Contenido | Interop |
|---|---|---|
| Texto | `content` | Cualquier cliente LXMF |
| **"Estoy bien"** (un toque) | `content` = "Estoy bien" localizado + campo propio en el rango custom de LXMF (`FIELD_CUSTOM_TYPE`/`DATA`) [?] | Otros clientes ven el texto |
| **SOS con posición** | `content` "SOS" + lat/lon/precisión/hora; usar `FIELD_TELEMETRY` como Sideband para que lo pinte en su mapa [?] | Verificar con Sideband |
| Tablón (F11) | Firmado, **sin cifrar** (o a un destino de grupo), con caducidad | §8 |

TTL: LXMF no tiene TTL de reenvío para papel; OffArk guarda `expires` en `fields` (por defecto 14 días; SOS 3 días [?]) y no reenvía caducados. El pendrive se limpia al leerlo.

### 3.3 Contactos por QR, en persona

| Paso | Detalle |
|---|---|
| Mostrar mi QR | `offark://c/<base64url(nombre, clave pública 64 B, hash LXMF)>` ~130 caracteres → QR v5–v7, se lee fácil |
| Leer el suyo | Cámara del sistema (`ACTION_IMAGE_CAPTURE` con `EXTRA_OUTPUT` para resolución completa) o selector de fotos → decodificar con ZXing. Sin permisos |
| Verificar | Huella corta (4 palabras o 8 dígitos) que ambos comparan en voz alta |
| Compatibilidad | Ver el formato de contacto de Sideband/Columba para aceptarlo también [?] |

### 3.4 Límites de QR

| Versión / ECC | Bytes (modo binario) |
|---|---|
| 40-L | 2 953 |
| 40-M | 2 331 |
| 25-M (fácil de leer desde papel) | ~ 1 000 [?] |

Fuente: [qrcode.com](https://www.qrcode.com/en/about/version.html).

- Mensaje corto ("Estoy bien", SOS): cabe en un QR. Objetivo ≤ ~1 KB.
- Más grande: **varios QR**. Estáticos numerados ("2/5"), leídos uno a uno sin permisos; o **animados** con fountain codes **BC-UR** ([spec](https://github.com/BlockchainCommons/Research/blob/master/papers/bcr-2020-005-ur.md); Java: [Hummingbird](https://github.com/sparrowwallet/hummingbird), licencia [?]) → exige `CAMERA`.
- Librería: **ZXing core** (Apache-2.0, [repo](https://github.com/zxing/zxing)), puro Java, generar y leer. zxing-cpp (Apache-2.0) solo si ZXing lee mal fotos. **No** Google code scanner (Play Services).

### 3.5 El pendrive como "mula"

```
OffArk/mensajes/
  <msgid>.lxm          mensajes cifrados (para cualquiera; solo el destinatario los abre)
  tablon/<msgid>.lxm   avisos firmados (F11)
```
- Al conectar: importar todo, dedup por ID, descifrar los míos, guardar los ajenos como "llevados" (cuota, p. ej. 50 MB [?]).
- Al exportar: copiar pendientes + llevados no caducados (`.part` + renombrar, como en DISENO_PENDRIVE).
- Metadatos: el destino (16 B) va en claro → quien lleva el pendrive ve quién escribe a quién (por hash). Aceptable en v1; avisar.

## 4. Bitchat (F8)

| Aspecto | Dato | Fuente |
|---|---|---|
| Repos | iOS/macOS [bitchat](https://github.com/permissionlesstech/bitchat) (Unlicense) · Android [bitchat-android](https://github.com/permissionlesstech/bitchat-android) (**GPL-3.0**) | §0 #3 |
| Spec | [WHITEPAPER.md](https://github.com/permissionlesstech/bitchat/blob/main/WHITEPAPER.md) v2.0 (jul 2026): suficiente para arquitectura, no para bytes | — |
| Cifrado | Noise **XX** (sesión en vivo, forward secrecy) y Noise **X** (sobre sellado para entrega diferida); Curve25519, ChaCha20-Poly1305, SHA-256; firma Ed25519 | whitepaper §3, §5 |
| ID de par | 8 primeros bytes de SHA-256(clave estática Noise) | §3 |
| Roles BLE | Cada móvil es **central y periférico** GATT a la vez | §2 |
| Relay / TTL | TTL 7 (5 en grafos densos); la firma excluye el TTL; dedup LRU 1 000 entradas / 5 min | §4.2 |
| Fragmentos | ~469 B, máx. 1 MiB | §4.4 |
| Store-and-forward | Gossip cada ~15 s con filtros GCS (ventana 6 h); "courier" sellado: máx. 16 KiB, vida 24 h, 4 copias | §6 |
| Nostr | Fallback por internet → **lo omitimos** | — |
| Android | minSdk 26; servicio en primer plano + escaneo adaptativo; Doze mata servicios en segundo plano ([README](https://cdn.jsdelivr.net/gh/permissionlesstech/bitchat-android@main/README.md)) | — |

Opciones:

| Opción | Esfuerzo | Licencia | Comentario |
|---|---|---|---|
| A. Reimplementar la malla BLE (Kotlin, desde whitepaper + Swift) | 8–12 sem | libre | Interop real con usuarios de Bitchat. Riesgo: protocolo cambia (v2 nueva) |
| B. Copiar módulos de bitchat-android | 4–6 sem | **OffArk pasa a GPL-3** | Decisión ligada a la licencia de OffArk (también libkiwix, fase 5) |
| C. Lanzar la app Bitchat (APK en el pendrive) y compartir texto | 1 sem | — | Sin integración en la bandeja |
| D. Usar el BLE mesh de reticulum-kt en vez de Bitchat | (en F9) | MPL-2.0 | Un solo protocolo, pero no habla con usuarios de Bitchat |

Recomendación: **C ya; A** cuando el sneakernet esté estable, con la cripto compartida (§2).

## 5. Reticulum / LXMF (F9)

| Aspecto | Dato |
|---|---|
| Licencia | Reticulum License (MIT + no daño + no datasets de IA). Ports MPL-2.0 no la heredan (implementan el protocolo); confirmar con asesoría [?] |
| Implementaciones | Python (referencia), [reticulum-kt](https://github.com/torlando-tech/reticulum-kt) + [LXMF-kt](https://github.com/torlando-tech/LXMF-kt) (MPL-2.0, experimental), [Reticulum-rs](https://github.com/BeechatNetworkSystemsLtd/Reticulum-rs) (MIT, TCP/serie, sin LXMF), LXMF-rs (FreeTAKTeam) [?] |
| Apps Android | [Sideband](https://github.com/markqvist/Sideband) (CC BY-NC-SA 4.0; binario redistribuible gratis; no en tiendas sin control de firma), [Columba](https://github.com/torlando-tech/columba) (MPL-2.0, Kotlin, backend Python vía Chaquopy o Kotlin) |
| AutoInterface | Descubrimiento IPv6 link-local + UDP, puertos **29716/42671**; sin router, DHCP ni internet; necesita un AP o switch compartido ([manual](https://reticulum.network/manual/interfaces.html)). En Android hay que tomar un `MulticastLock` [?]. Hotspot del móvil: funciona? [?] |
| Embeber Python | Chaquopy es libre desde 12.0.1 ([chaquo.com](https://chaquo.com/chaquopy/license/)); suma intérprete + RNS + cryptography: decenas de MB [?] |

| Opción | Esfuerzo | Permisos | Comentario |
|---|---|---|---|
| A. Lanzar Sideband/Columba (APK en el pendrive) y pasarle `lxm://` | 1 sem | ninguno en OffArk | Igual que Kiwix/OsmAnd. Como el formato ya es LXMF (§3), el mensaje fluye |
| B. reticulum-kt + LXMF-kt embebidos | 6–10 sem + auditoría | `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, FGS; `ACCESS_LOCAL_NETWORK` con target 37 | Integración completa en la bandeja |
| C. Chaquopy + RNS Python | 4–6 sem | igual que B | APK mucho más grande; licencia Reticulum |

## 6. Permisos por fase

| Fase | Permisos | Diálogo |
|---|---|---|
| Sneakernet (QR por foto, USB por SAF) | ninguno nuevo | — |
| SOS con posición | `ACCESS_FINE/COARSE_LOCATION` (ya existe, Herramientas → GPS) | sí, al usarlo |
| QR animado | `CAMERA` | sí; **declararlo rompe `ACTION_IMAGE_CAPTURE` si se deniega** → usar CameraX solo en ese flujo, foto por intent si no |
| Bitchat (BLE) | `BLUETOOTH_SCAN` (`neverForLocation`), `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`; `BLUETOOTH`/`BLUETOOTH_ADMIN` y `ACCESS_FINE_LOCATION` con `maxSdkVersion=30`; `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_CONNECTED_DEVICE`; `POST_NOTIFICATIONS` (13+) ([doc BLE](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)) | "Dispositivos cercanos" (12+); ubicación (8–11) |
| Reticulum embebido | `INTERNET` (instalación, sin diálogo), `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_LOCAL_NETWORK` (target ≥ 37), `NEARBY_WIFI_DEVICES` solo si creamos hotspot/Wi-Fi Direct | Red local (17+) |
| Meshtastic | lanzar app: ninguno. Integrado: `CompanionDeviceManager` evita escaneo y ubicación + `BLUETOOTH_CONNECT` | emparejado del sistema |

## 7. Meshtastic opcional (F10)

Mínimo útil: botón "Abrir Meshtastic" (APK en el pendrive) + compartir el texto del mensaje/SOS. Integración real (servicio BLE `6ba1b218-15a8-461f-9fa8-5dcae273eafd`, `toRadio`/`fromRadio`/`fromNum`, MTU 512, protobuf `mesh.proto`) solo si OffArk acepta GPL-3 o si se escribe el codec protobuf a mano desde la doc [?]. 3–4 sem.

## 8. Tablón local (F11)

Mensajes LXMF **firmados, sin cifrar**, con `expires` y categoría (agua, refugio, médico…). Viajan por todos los transportes: carpeta `tablon/` del USB, QR, Bitchat (canal público), Reticulum (destino de grupo o propagation node [?]). Riesgo de spam/bulos: mostrar firmante y "visto en persona" solo para contactos verificados por QR.

## 9. Plan por fases

| Paso | Entregable | Esfuerzo [?] | Permisos |
|---|---|---|---|
| 1 | Identidad + Bouncy Castle + `LxmfCodec` con vectores de LXMF Python | 2 sem | — |
| 2 | Contactos por QR (mostrar/leer por foto), huella, bandeja, "Estoy bien", SOS | 2–3 sem | — (+ ubicación al SOS) |
| 3 | `lxm://` (enviar QR y abrir con intent filter) + **prueba de interop con Sideband** | 1 sem | — |
| 4 | Pendrive `OffArk/mensajes/` + dedup + TTL + cuota de "llevados" | 1–2 sem | — |
| 5 | Lanzadores externos: Bitchat, Sideband/Columba, Meshtastic (APK en el pendrive) | 1 sem | — |
| 6 | Tablón (F11) por USB/QR | 1–2 sem | — |
| 7 | QR múltiples (estáticos) y animados BC-UR | 1–2 sem | `CAMERA` (opcional) |
| 8 | Adaptador Bitchat BLE nativo (opción A) | 8–12 sem | BLE + FGS |
| 9 | Reticulum embebido (opción B, tras auditoría) | 6–10 sem | `INTERNET`… |

## 10. Riesgos

| Riesgo | Prob. | Mitigación |
|---|---|---|
| El formato `lxm://` o la cripto de LXMF cambia | media | Vectores de prueba fijados por versión; interop test con Sideband |
| Error en nuestra cripto | media | Solo primitivas de librería; revisión externa antes de publicar F7 |
| Cámara del sistema no devuelve la foto o es de baja resolución | media | `EXTRA_OUTPUT` + selector de fotos como plan B |
| Bitchat cambia el protocolo (v2 reciente) | alta | Leer `version`; empezar por lanzador (C) |
| Android mata la malla BLE en segundo plano | alta | FGS `connectedDevice`, aviso de batería, expectativas claras |
| reticulum-kt con fallos (generado por IA, experimental) | alta | Auditoría o quedarse con la opción A (app externa) |
| Licencias: GPL-3 (bitchat-android, Meshtastic), Reticulum License, CC BY-NC-SA (Sideband) | media | Clean-room desde spec + código Unlicense/MPL; asesoría |
| Metadatos (hashes de destino en claro, ID BLE persistente en Bitchat) | media | Explicarlo en la UI; no prometer anonimato |
| SOS falso o bulos en el tablón | media | Firmas, contactos verificados, caducidad |

## 11. Pendiente de verificar

- [ ] Formato exacto de `lxm://` y del QR de contacto de Sideband/Columba.
- [ ] Cifrado actual de LXMF/RNS (AES-128 vs AES-256-CBC).
- [ ] `FIELD_TELEMETRY` y campos custom de LXMF para SOS / "Estoy bien".
- [ ] Tamaño real tras R8 de Bouncy Castle y ZXing.
- [ ] `ACTION_IMAGE_CAPTURE` en Samsung/Xiaomi/Pixel sin `CAMERA`; leer QR denso desde foto.
- [ ] Licencia de Hummingbird (BC-UR Java).
- [ ] UUID BLE y formato de cabecera de Bitchat (código Swift).
- [ ] AutoInterface sobre el hotspot de un móvil y `MulticastLock`.
- [ ] Si los ports MPL-2.0 heredan alguna obligación de la Reticulum License (asesoría).

## Decisiones para el propietario

| # | Decisión | Opciones | Recomendación |
|---|---|---|---|
| D1 | Formato del sneakernet | **LXMF paper (`lxm://`)** / formato propio | LXMF: interopera hoy con Sideband/Columba |
| D2 | Licencia de OffArk | permisiva (MIT/Apache) / GPL-3 | Condiciona copiar bitchat-android, Meshtastic y libkiwix (fase 5). Decidir junto |
| D3 | Permiso `INTERNET` para Reticulum | flavor aparte con `INTERNET` / lanzar Sideband/Columba / no hacerlo | Lanzar app externa primero; flavor aparte si se integra |
| D4 | Bitchat | reimplementar (A) / lanzar app (C) | C ya, A después |
| D5 | ¿Aceptar `CAMERA` para QR animados? | sí (opcional) / no (solo QR estáticos por foto) | No en v1 |
| D6 | Reticulum embebido | reticulum-kt (auditar) / Chaquopy / no | Esperar madurez; reevaluar en 6 meses |
| D7 | Reutilizar la misma clave X25519/Ed25519 en LXMF y Bitchat | misma / derivadas por protocolo | Derivadas de una semilla (HKDF con etiqueta) [?] |
| D8 | Metadatos y "llevados" en el pendrive | guardar mensajes ajenos (mula) / solo los míos | Mula con cuota y caducidad |
| D9 | Meshtastic | solo lanzar app / integrar (GPL-3) | Solo lanzar |
