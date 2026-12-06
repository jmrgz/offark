# Prueba de la red mesh con móviles reales (M0)

> Para hacer **cuando coincidas con la familia**. Preparación ~15 min, pruebas juntos ~20 min y prueba larga de 3 a 24 h (los móviles se usan con normalidad).
> Necesita la **versión de prueba** de OffArk con la pantalla **"Diagnóstico mesh"** (se prepara en la fase M0, ver [DISENO_MESH.md](DISENO_MESH.md) §8).
> Solo mensajes de prueba: no escribas nada personal.

## ⭐ Versión fácil (lo único imprescindible)

> Si solo tienes un rato con alguien que tenga Android, haz **solo esto**. La app hace la prueba sola y lo apunta todo.

1. **Instala** `offark-mesh-prueba.apk` en los 2 móviles y en cada uno pulsa **Mensajes → "Probar la mesh"**. La app pide los permisos y te dice qué tocar en ese móvil para que no la cierre.
2. **Dejad los móviles juntos** (en la misma casa) el tiempo que podáis: 10 minutos, una tarde o un día. Usadlos con normalidad.
3. Al acabar, en cada móvil: **"Guardar informe"**. Se guarda en Mi kit (o se comparte como archivo). Tráemelo.

Nada más. Todo lo de abajo es **opcional**, por si un día hay tiempo y ganas.

---

## Qué quiero saber

| # | Pregunta | Por qué importa |
|---|---|---|
| 1 | ¿Los móviles se encuentran solos, también con la pantalla apagada? | Si no, la mesh no sirve en el bolsillo |
| 2 | ¿A qué distancia llegan los mensajes? | Saber qué esperar en la calle o en casa |
| 3 | ¿Funciona la mula (A → B → C)? | Es la gracia de la mesh |
| 4 | ¿Cuánta batería gasta en un día? | Objetivo: ≤ 5 % al día |
| 5 | ¿La marca del móvil (Samsung, Xiaomi…) la cierra a escondidas? | Cada fabricante es distinto |

## 0. Qué hace falta

| Qué | Detalle |
|---|---|
| 📱 **2 o 3 móviles Android** | Mejor de **marcas distintas** (Samsung, Xiaomi, Pixel, Motorola, Oppo…). Android 8 o superior |
| 🔌 Cargadores | Para la prueba larga |
| 💾 La APK de prueba | `offark-mesh-prueba.apk`: te la dejo en **Mi kit** (pendrive o tarjeta) o se pasa por cable |
| ⏱️ Tiempo | 15 min de preparación + 20 min juntos + 3–24 h dejando los móviles en uso normal |
| 📝 Esta hoja | Impresa o abierta en otro móvil, para apuntar |

## 1. Instalar (≈ 5 min por móvil)

1. Pasa `offark-mesh-prueba.apk` al móvil y ábrela. Si lo pide, permite **"Instalar apps de origen desconocido"** solo para el gestor de archivos.
2. Abre OffArk → **Mensajes** → **Activar la red mesh**.
3. Acepta los permisos: **Dispositivos cercanos** (Bluetooth) y **Notificaciones**.
4. Debe aparecer una notificación fija: **"OffArk mesh activa"**. ✅ Apunta si sale.
5. **Quita las restricciones de batería** a OffArk (es lo más importante):

| Marca | Dónde |
|---|---|
| **Samsung** | Ajustes → Aplicaciones → OffArk → Batería → **Sin restricciones**. Además: Ajustes → Batería → Límites de uso en segundo plano → que OffArk **no** esté en "Apps en suspensión" |
| **Xiaomi / Redmi / POCO** | Ajustes → Aplicaciones → OffArk → Ahorro de batería → **Sin restricciones**. Y en Seguridad → Permisos → **Inicio automático** activado |
| **Huawei / Honor** | Ajustes → Batería → Inicio de aplicaciones → OffArk → **Gestionar manualmente** y activar las 3 opciones |
| **Oppo / Realme / OnePlus** | Ajustes → Batería → OffArk → **Permitir actividad en segundo plano** |
| **Pixel / Motorola / otros** | Ajustes → Aplicaciones → OffArk → Batería → **Sin restricciones** |

Guía completa por fabricante: [dontkillmyapp.com](https://dontkillmyapp.com).

6. **Añadir contactos entre todos**: en cada móvil, Mensajes → *Mi QR de contacto*, y los demás lo escanean. Llamad a los móviles **A**, **B** y **C**.
7. Apunta en la tabla del final: marca, modelo, versión de Android y **batería inicial (%)**.

## 2. Pruebas juntos (≈ 20 min)

> En cada prueba, mira la pantalla **Diagnóstico mesh** (Mensajes → ⋮ → Diagnóstico): móviles vistos, último contacto y mensajes pasados.

| # | Prueba | Cómo | Qué apuntar |
|---|---|---|---|
| **T1** | Se encuentran | A y B a 1 m, pantallas encendidas | Segundos hasta que pone "1 móvil cerca" |
| **T2** | Pantalla apagada | Bloquea A y B y déjalos en la mesa 2 min. Luego, desde C, escribe a A; vuelve a bloquear C | ¿Le llega a A sin tocarlo? ¿Cuánto tarda la notificación? |
| **T3** | Distancia | A se queda quieto. B se aleja: 5 · 10 · 20 · 30 · 50 m. En cada parada, A envía "prueba 5 m", etc. Repite **dentro de casa** y **en la calle** | Hasta qué distancia llega cada uno |
| **T4** | **Mula** A → B → C | C se va lejos (otra planta, la calle o con el Bluetooth apagado). A escribe a C con B al lado. Luego B va hasta donde está C | ¿Le llega a C a través de B? ¿A ve después "🤝 lo lleva 1" y, al volver B, "✅ entregado"? |
| **T5** | Muchos mensajes | En Diagnóstico → **"Enviar 50 de prueba"** de A a B | Segundos hasta que B tiene los 50 |

## 3. Prueba larga (3–24 h)

1. Comprueba que los móviles tienen **la batería por encima del 80 %** y **sin cargar**.
2. Úsalos con normalidad: bolsillo, mesa, pantalla apagada. Mejor si están **cerca a ratos** (en la misma casa).
3. Al final, en cada móvil apunta:
   - **Batería** final (%) y horas transcurridas.
   - **Ajustes → Batería → Uso por app → OffArk** (% del total).
   - ¿Sigue la notificación **"OffArk mesh activa"**?
   - En **Diagnóstico**: encuentros, mensajes pasados y si hubo cortes.
4. En Diagnóstico → **"Guardar informe"** → se guarda un archivo en Mi kit (pendrive o tarjeta). Tráemelo, o mándame una foto de la pantalla.

## 4. Hoja de resultados

| | Móvil A | Móvil B | Móvil C |
|---|---|---|---|
| Marca y modelo | | | |
| Versión de Android | | | |
| Restricción de batería quitada (sí/no) | | | |
| Notificación "mesh activa" (sí/no) | | | |
| T1: segundos hasta verse | | | |
| T2: llega con pantalla apagada (sí/no, segundos) | | | |
| T3: distancia máx. dentro de casa (m) | | | |
| T3: distancia máx. en la calle (m) | | | |
| T4: mula funcionó (sí/no) · ✅ al remitente (sí/no) | | | |
| T5: segundos para 50 mensajes | | | |
| Batería inicio → fin (%) · horas | | | |
| % de batería de OffArk (Ajustes) | | | |
| ¿Sigue activa al final? (sí/no) | | | |
| Notas (cortes, avisos raros…) | | | |

## 5. Al terminar

- Puedes **dejar OffArk instalada** (la mesh se apaga en Mensajes → Desactivar) o desinstalarla.
- Con los resultados decidimos el **modo por defecto** (Normal si gasta ≤ 5 %/día; Ahorro si no) y los avisos por fabricante.

## Qué tiene que traer la versión de prueba (para M0)

> ✅ **Hecho** (rama `feat/mesh-ble`). Se genera con `./gradlew :composeApp:meshTestApk -Poffark.meshTest=true` → `composeApp/build/outputs/mesh-prueba/offark-mesh-prueba.apk` (versión `0.1.0-mesh-prueba`, firmada con la clave de depuración). Ver `app/README.md` → "Mesh".

| Pieza | Para qué |
|---|---|
| Botón **"Probar la mesh"**: pide permisos, guía de batería de esa marca y **prueba automática** (se buscan, se envían mensajes de prueba entre ellos, miden distancia por señal, batería y cortes) | Versión fácil: el usuario no apunta nada |
| Pantalla **Diagnóstico mesh**: móviles vistos, último contacto, mensajes pasados, cortes del servicio | Medir T1–T5 sin herramientas |
| Botón **"Enviar 50 de prueba"** | T5 |
| **"Guardar informe"** (JSON en Mi kit: modelo, Android, eventos, batería) | Traer los datos sin internet |
| Guía de batería **por marca** dentro de la app | Paso 1.5 sin tener que buscar |
| Nombre de archivo fijo `offark-mesh-prueba.apk` y versión visible | Saber qué se probó |
