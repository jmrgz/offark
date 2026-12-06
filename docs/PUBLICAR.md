# Publicar OffArk en Google Play

Borrador de todo lo que pide la consola de Google Play. Revisado el 1 dic 2026 contra el código (permisos del
`AndroidManifest.xml`, sin analítica ni anuncios, descargas solo a petición).

## 1. Ficha de la tienda (español; luego EN, FR, PT)

**Nombre (máx. 30):** `OffArk: supervivencia offline`

**Descripción breve (máx. 80):**

```text
Guías, mapas, herramientas y mensajes sin internet para cualquier emergencia.
```

**Descripción completa (máx. 4.000):**

```text
OffArk es tu kit de supervivencia en el móvil. Funciona sin internet, sin cuentas y sin anuncios.

QUÉ HACER CUANDO FALLA TODO
• ¿Sin luz, agua, internet o pagos? Te dice qué hacer ahora, o cómo prepararte si te han avisado de un corte.
• Más de 180 guías paso a paso: primeros auxilios, agua, fuego, refugio, evacuación, terremotos, inundaciones, apagones…
• Lectura fácil con pictogramas y lectura en voz alta.

HERRAMIENTAS QUE NO NECESITAN RED
• Linterna, SOS y Morse, metrónomo de RCP, brújula, GPS con coordenadas.
• Calculadoras de agua y raciones, podómetro, diario, despensa, pizarra y más.

MAPAS SIN CONEXIÓN
• Mapa del mundo incluido. Descarga tu zona con calles, relieve y curvas de nivel.
• Graba rutas, guarda puntos y busca sitios sin internet.

MENSAJES ENTRE MÓVILES CERCANOS
• Escribe a tu familia sin cobertura, por Bluetooth y wifi, con mensajes cifrados.

PACKS: BIBLIOTECAS ENTERAS EN TU BOLSILLO
• Wikipedia, manuales y libros para leer sin conexión, en el móvil, una tarjeta o un pendrive.
• IA local y traductor que funcionan en el propio móvil.
• Comparte OffArk y los packs con otros móviles sin internet.

TU PRIVACIDAD
• OffArk no recoge, no envía y no vende ningún dato. Tu plan familiar y tu ficha médica se guardan cifrados en tu móvil.
• Código abierto.

Las guías no sustituyen a la ayuda profesional: si hay servicios de emergencia disponibles, avísales.
```

**Categoría:** Herramientas (alternativa: Libros y obras de consulta). **Etiquetas:** emergencias, offline.
**Correo de soporte:** el del dueño aprobado para la ficha (el mismo que figura en la política de privacidad).
**Política de privacidad:** `https://jmrgz.github.io/offark/privacidad.html` (EN: `privacy.html`).

## 2. Seguridad de los datos (Data safety)

| Pregunta | Respuesta |
|---|---|
| ¿Recoge o comparte la app alguno de los tipos de datos de usuario requeridos? | **No** |
| ¿Los datos se cifran en tránsito? | No aplica (no se envían datos de usuario). Las descargas usan HTTPS |
| ¿Se pueden solicitar la eliminación de datos? | No aplica: no hay datos en servidores; se borran en el móvil (Borrar datos / desinstalar) |

Justificación (por si la piden): la ubicación, el plan, la ficha médica y los mensajes se procesan **solo en el
dispositivo** («processed only on device», Google no lo considera recogida). Los mensajes entre móviles van
cifrados de extremo a extremo y no pasan por servidores. Sin analítica, sin informes de fallos, sin anuncios.

## 3. Declaraciones de la consola

| Declaración | Respuesta |
|---|---|
| Anuncios | **No contiene anuncios** |
| Acceso a la app | Todo accesible sin cuenta ni credenciales |
| Clasificación de contenido | Cuestionario IARC: sin violencia, sin contenido sexual, sin apuestas; referencias médicas informativas |
| Público objetivo | 13+ (no dirigida a niños; evita la política de Familias) |
| App de salud | Declarar «información de salud/primeros auxilios» con aviso: no es un producto sanitario, no diagnostica |
| Noticias | No |
| Gobierno | No |
| Funciones financieras | No |

## 4. Permisos que Google revisa

| Permiso | Justificación (texto para la consola) |
|---|---|
| `ACCESS_FINE_LOCATION` (solo en primer plano) | Mostrar la posición en el mapa offline y la herramienta GPS, grabar rutas y añadir la posición a un SOS. Solo con la app abierta o durante una ruta que el usuario inicia (servicio en primer plano de tipo `location` con notificación). |
| `FOREGROUND_SERVICE_LOCATION` | Grabar la ruta que el usuario inicia, con notificación visible. Vídeo de demostración: grabar una ruta desde el mapa. |
| `FOREGROUND_SERVICE_DATA_SYNC` | Descargas de packs y mapas que el usuario inicia, con progreso en la notificación. |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Red de mensajes entre móviles cercanos (Bluetooth/wifi) mientras el usuario la tiene activada. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Solo si el usuario activa la red de mensajes sin internet: sin esto, Android corta la recepción con la pantalla apagada y los mensajes de emergencia no llegan. Se pide con explicación previa y se puede rechazar. |
| `RECORD_AUDIO` | Preguntar hablando a las guías, solo al pulsar el micrófono; reconocimiento en el dispositivo. |
| `ACTIVITY_RECOGNITION` | Podómetro. |
| Bluetooth / `NEARBY_WIFI_DEVICES` | Mensajes, juegos y compartir la app entre móviles cercanos sin internet. |

Sin `ACCESS_BACKGROUND_LOCATION`, sin `REQUEST_INSTALL_PACKAGES`, sin acceso a SMS, contactos ni almacenamiento.

## 5. Antes de subir

- [ ] Clave de firma propia creada **fuera del repositorio** (`~/.offark/signing.properties`), con copia de seguridad.
- [ ] Play App Signing: subir **nuestra** clave como clave de firma de la app, para que las APK de Play, GitHub
      Releases e IzzyOnDroid tengan la misma firma y se puedan actualizar entre sí al compartirlas.
- [ ] Versión final (`assembleRelease`/`bundleRelease`) probada en el móvil de pruebas.
- [ ] Capturas (teléfono, 4 idiomas) y gráfico de cabecera 1024×500.
- [x] Repositorio público y GitHub Pages activo (6 dic 2026): https://jmrgz.github.io/offark/privacidad.html
