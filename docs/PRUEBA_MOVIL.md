# Prueba en el móvil real (móvil de pruebas), 20 nov 2026

Lista para probar en el móvil lo que se ha unido a `main` el 17, 18 y 19 de noviembre. Va **por prioridad**:
primero lo que importa para la seguridad. Marca cada casilla ☐ → ☑ y apunta lo raro al lado.

**Qué hace falta para algunas pruebas:**

| Marca | Qué necesitas |
|---|---|
| **[2 móviles]** | Un segundo móvil Android con OffArk |
| **[pendrive]** | Pendrive USB-C (u OTG) con la carpeta de Mi kit |
| **[SD]** | Tarjeta microSD puesta en el móvil |
| **[PC]** | El ordenador con el zip de "Preparar Mi kit desde el PC" |
| **[noche]** | Cielo despejado de noche |
| **[fuera]** | Salir a la calle unos minutos (GPS) |

Tiempo total aproximado: **2 h 30 min** (1 h 10 min solo con la prioridad 1).

---

## 0. Antes de empezar (10 min)

1. Carga el móvil por encima del 50 %. Activa **Opciones de desarrollador → Depuración USB** y enchúfalo al PC.
2. En el PC, compila el APK (si no está): `cd app` y `gradlew --max-workers=2 :composeApp:assembleDebug`.
3. Lanza la prueba automática: doble clic en `tools\device\smoke.cmd` (o en Git Bash `tools/device/smoke.sh`).
   - Acepta en el móvil el aviso "¿Permitir depuración USB?".
   - El script **instala encima** (nunca desinstala ni borra tus datos), abre las pantallas clave y saca capturas en
     `%USERPROFILE%\OffArk-prueba\capturas\<fecha-hora>\`. Al final mira `resumen.txt`: **Cierres: no** y **ANR: no**.
   - Si dice "firmado con otra clave": no desinstales; lanza `smoke.cmd --no-install` para probar la versión que ya tienes.
   - Para verlo sin móvil: `smoke.cmd --dry-run`.
4. Pon el móvil en **modo avión** con wifi y Bluetooth apagados para todo lo que no diga lo contrario.

- ☐ El script termina, `resumen.txt` sin cierres ni ANR y las capturas se ven bien (≈ 19 capturas).

---

## Prioridad 1: seguridad y lo esencial (≈ 70 min)

### 1.1 Primeros auxilios y Lectura fácil (8 min)
- ☐ **Haz:** Inicio → Primeros auxilios → *Hemorragias graves*. **Ves:** los pasos completos, letra legible, sin cortes.
- ☐ **Haz:** toca el botón **Lectura fácil** arriba de la guía. **Ves:** cada paso en una tarjeta con dibujo (solo donde encaja), más espacio.
- ☐ **Haz:** toca un paso. **Ves/oyes:** lo lee en voz alta. Vuelve a tocar *Lectura fácil* para dejarlo como estaba.
- ☐ **Haz:** abre *RCP adulto* y *Posición lateral de seguridad* con Lectura fácil. **Ves:** los dibujos nuevos (OpenMoji) correctos, ninguno que confunda.

### 1.2 Pregunta a OffArk hablando (6 min)
- ☐ **Haz:** Inicio → *Pregunta a OffArk* → micrófono → di "¿cómo paro una hemorragia?". **Ves:** el texto reconocido y una respuesta sacada de las guías.
- ☐ **Haz:** botón de escuchar la respuesta. **Oyes:** la respuesta en voz alta.
- ☐ **En modo avión:** si el móvil no tiene voz sin conexión, **ves** un aviso claro de qué hacer (no un error técnico).
- ☐ **Haz:** lo mismo desde *Buscar* (micrófono). **Ves:** la búsqueda con lo que dijiste.

### 1.3 Mapa: que no se quede en blanco, lugares útiles y buscar (12 min)
- ☐ **Haz:** abre *Mapa*. **Ves:** el mapa del mundo y tu zona, sin pantalla en blanco.
- ☐ **Haz:** guarda un punto (mantén pulsado) y vuelve al mapa. **Ves:** el mapa sigue dibujado (antes se quedaba en blanco).
- ☐ **Haz:** Capas → *Lugares útiles* (Salud, Farmacias, Agua potable…). **Ves:** iconos en tu zona; toca uno → tarjeta con nombre, distancia y "Ir hacia allí".
- ☐ **Haz:** lupa del mapa → busca tu calle, un pueblo cercano y unas coordenadas (p. ej. `40.4168, -3.7038`). **Ves:** resultados sin red y el mapa va allí.
- ☐ **Haz:** *Lo más cercano*. **Ves:** hospital/farmacia más cercanos con distancia.

### 1.4 Grabar mi ruta [fuera] (10 min + paseo)
- ☐ **Haz:** Mapa → Capas → **Grabar mi ruta** (el botón debe verse sin buscarlo). Acepta la ubicación "mientras se usa".
- ☐ **Ves:** notificación "Grabando tu ruta · km · puntos"; camina 5 min con la pantalla apagada.
- ☐ **Haz:** Pausar / Seguir desde la notificación y luego Parar. **Ves:** la ruta dibujada, con el tramo nuevo tras la pausa, y guardada en *Mis rutas*.

### 1.5 Mapas en la tarjeta SD y tamaños [SD] (15 min)
- ☐ **Haz:** Mi kit → Descargar mapa → elige una zona pequeña. **Ves:** el tamaño estimado antes de descargar (cuadra con lo descargado ± 20 %).
- ☐ **Haz:** elige guardar en la **tarjeta SD**. **Ves:** que se descarga ahí y se copia en Mi kit.
- ☐ **Haz:** abre el mapa de esa zona. **Ves:** se mueve con fluidez (MapLibre leyendo de la SD), sin cuadros vacíos al hacer zoom.

### 1.6 Errores en lenguaje sencillo (6 min)
- ☐ **Haz:** con Mi kit en el pendrive [pendrive], quita el pendrive a mitad de una copia. **Ves:** "Se ha quitado el pendrive" (o parecido) y *Más información* con el detalle.
- ☐ **Haz:** intenta descargar algo en modo avión. **Ves:** "Sin conexión" en llano, no un código.

### 1.7 Prueba de humo general (13 min)
- ☐ Recorre las pestañas *Inicio, Mapa, Herramientas, Mi kit* y vuelve atrás con el gesto: nada se cierra solo.
- ☐ Gira el móvil en una guía y en el mapa: no se pierde lo que estabas viendo.
- ☐ Apaga y enciende la pantalla dentro de la app: vuelve al mismo sitio (con el PIN si lo tienes activado).

---

## Prioridad 2: compartir, bibliotecas, traductor (≈ 60 min)

### 2.1 Recibir de otro móvil con la pantalla apagada [2 móviles] (10 min)
- ☐ **Haz:** móvil A: Mi kit → Compartir OffArk → compartir un mapa o una biblioteca por wifi local. Móvil B (móvil de pruebas): **Recibir**, escribe la dirección o haz foto al código.
- ☐ **Haz:** apaga la pantalla del móvil de pruebas durante la recepción. **Ves:** notificación con el progreso, sigue recibiendo; al encender, termina bien.
- ☐ **Haz:** corta el wifi un momento. **Ves:** reintenta solo y continúa (no empieza de cero).

### 2.2 Mensajes largos en varios QR [2 móviles] (10 min)
- ☐ **Haz:** Mensajes → escribe un mensaje largo (varios párrafos) → QR. **Ves:** varios QR numerados "1/N, 2/N…".
- ☐ **Haz:** con el otro móvil, foto a cada QR (en cualquier orden). **Ves:** "faltan X de N" y al final el mensaje completo.

### 2.3 Traductor (Android 9+, procesador de 64 bits) (10 min)
- ☐ **Haz:** Mi kit → descargar el par español–inglés (necesita internet una vez o el pendrive). Luego Herramientas → *Traducir*.
- ☐ **Haz:** en modo avión, traduce "Necesito agua potable y un médico". **Ves:** traducción en pocos segundos.
- ☐ **Ves:** si el móvil no es compatible, un aviso claro (no un cierre).

### 2.4 Bibliotecas: Wikipedia, búsqueda en el texto, PDF y ZIM partidos [pendrive] (15 min)
- ☐ **Haz:** abre la biblioteca de Wikipedia (médica) → busca por título "hipotermia". **Ves:** el artículo dentro de OffArk, con imágenes y enlaces que funcionan.
- ☐ **Haz:** busca **en el texto** una frase (p. ej. "agua de lluvia"). **Ves:** resultados con trozo del texto, en menos de unos segundos.
- ☐ **Haz:** abre una colección de libros PDF (nudos, agua…) → busca por título. **Ves:** portada de la colección y el PDF se abre; la 2.ª búsqueda es casi instantánea.
- ☐ **Haz:** pon un ZIM partido (`.zimaa`, `.zimab`…) en Mi kit. **Ves:** aparece como **un solo libro** y se lee entero.

### 2.5 La preparación del índice sigue sola (10 min + espera)
- ☐ **Haz:** en una biblioteca grande, *Preparar la búsqueda en el texto*. A la mitad, **cierra la app** (desde recientes).
- ☐ **Ves:** al rato sigue sola (notificación) o al volver a abrir OffArk continúa donde iba, no desde cero.
- ☐ **Haz:** reinicia el móvil a mitad. **Ves:** tras reiniciar continúa (máx. 6 h al día en segundo plano).

### 2.6 Preparar Mi kit desde el PC [PC] [pendrive] (15 min)
- ☐ **Haz:** descomprime el zip del PC y doble clic en `preparar-kit.cmd`. Elige el pendrive y el pack *Esencial*.
- ☐ **Ves:** la consola en llano (Packs, tamaño, progreso) y, al acabar, la carpeta de Mi kit en el pendrive.
- ☐ **Haz:** enchufa el pendrive al móvil de pruebas → Mi kit. **Ves:** OffArk reconoce el kit (mapas, bibliotecas) sin errores.

---

## Prioridad 3: el resto (≈ 25 min)

### 3.1 Pizarra: compartir y Mis pizarras (5 min)
- ☐ **Haz:** Herramientas → *Pizarra* → dibuja, añade una etiqueta y muévela → Compartir. **Ves:** la hoja de compartir del sistema con la imagen.
- ☐ **Haz:** guarda la pizarra. **Ves:** aparece en *Mi plan → Mis pizarras* y se abre desde ahí.
- ☐ **Ves:** los pictogramas nuevos (herramientas, cuchillo, tormenta, inundación, sol/placa solar, documentos…) en *Pictogramas*.

### 3.2 Mapa de estrellas [noche] (10 min)
- ☐ **Haz:** de noche, Herramientas → *Estrellas*; apunta el móvil al cielo. **Ves:** el cielo se mueve con la brújula y señala la **Estrella Polar** (en el hemisferio sur, la Cruz del Sur).
- ☐ **Haz:** abre también la *Brújula* y compara. **Ves:** el norte del mapa de estrellas y el de la brújula coinciden (± unos grados).

### 3.3 Ajustes → Licencias (3 min)
- ☐ **Haz:** Inicio → Ajustes → baja hasta *Licencias* → **Textos completos de las licencias**. **Ves:** cada licencia completa (Apache, MIT, BSD, MPL, OFL, CC BY-SA, ODbL…), se lee y se cierra bien.

### 3.4 Títulos largos en inglés (7 min)
- ☐ **Haz:** Ajustes → Idioma → **English**. Recorre Inicio, Herramientas, Mi kit, Ajustes y la red entre móviles.
- ☐ **Ves:** ningún título cortado o encima de otro (sobre todo "phone-to-phone network"). Haz captura de lo que se vea mal.
- ☐ Opcional: vuelve a lanzar `smoke.cmd --no-install` en inglés para tener las capturas en los dos idiomas. Luego vuelve a **Español**.

---

## Si algo falla

- Haz una captura (o deja que la saque el script) y apunta: pantalla, qué tocaste, qué esperabas.
- Si la app se cierra: vuelve a lanzar `smoke.cmd --no-install`; el `logcat-cierres.txt` de la carpeta de capturas trae el motivo.
- **Nunca** desinstales la app ni borres sus datos para probar: tus datos (Mi plan, mensajes, puntos) viven ahí.
