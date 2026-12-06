# Catálogo firmado (F37, diseño, 18 nov 2026)

**Estado: pendiente de decisión del propietario** (custodia de la clave). No hay código todavía.

## Por qué

Hoy `files/kit/catalog.json` va **dentro del APK**: lo protege la firma del propio APK y no hace falta
nada más. La firma del catálogo solo tiene sentido cuando la app **descargue catálogos nuevos** sin
actualizar la app (fuentes que cambian de sitio, réplicas nuevas, firmas de APK nuevas). Ese catálogo
descargado dice de dónde bajar y con qué firma comparar los APK: si alguien lo cambiara, podría colar
otra fuente y otra firma. Por eso, antes de usar un catálogo descargado, la app debe comprobar que lo
firmó OffArk.

## Propuesta

| Pieza | Propuesta |
|---|---|
| Algoritmo | **Ed25519** (firma de 64 bytes; la app ya trae BouncyCastle para LXMF: `Ed25519Signer`) |
| Ficheros | `catalog.json` + `catalog.json.sig` (firma en base64 de los bytes exactos del JSON) |
| Dentro del catálogo | `catalog_version` (entero, solo sube) y `generated` (fecha). La app **rechaza** un catálogo con versión ≤ que la que ya tiene (evita que le devuelvan uno viejo con fuentes ya retiradas) |
| Clave pública | En el código de la app (`KitCatalogs`), con **dos** ranuras: la actual y una de repuesto, para poder rotar sin quedarse fuera |
| Clave privada | **Nunca en el repo ni en el PC de trabajo en claro.** Opciones abajo |
| Firmar | `node tools/sign-catalog.mjs --key <ruta fuera del repo>` (usa `node:crypto`, sin dependencias): lee `catalog.json`, escribe `catalog.json.sig`. Por definir si se firma en local o en CI |
| Verificar | En `org.offark.app.kit`, antes de `KitCatalog.parse`: firma válida con alguna de las dos claves y versión mayor; si no, se usa el catálogo incluido en la app y se dice "No se pudo comprobar el catálogo nuevo; uso el de la app" |
| Dónde se publica | Por decidir: GitHub Releases del repo y una réplica (la web de OffArk). La firma hace que el sitio dé igual |

## Decisiones pendientes del propietario

1. **Custodia de la clave privada**: (a) fichero cifrado con contraseña en un pendrive guardado aparte
   + copia en papel (la clave Ed25519 son 32 bytes: cabe en un QR); (b) llave hardware (YubiKey con
   OpenPGP/Ed25519); (c) secreto de CI (GitHub Actions). Recomendación: (a) para empezar, con una
   segunda clave de repuesto guardada en otro sitio.
2. **Quién firma y cuándo**: a mano en cada cambio del catálogo o en CI al etiquetar.
3. **Si la app debe descargar catálogos** (F37 parte 4). Mientras no lo haga, este diseño no hace falta:
   el catálogo viaja firmado dentro del APK.

## Procedimiento previsto (cuando se decida)

```
# Una vez, en un equipo de confianza, FUERA del repo:
node -e "const {generateKeyPairSync}=require('crypto');const k=generateKeyPairSync('ed25519');
require('fs').writeFileSync('offark-catalog.key', k.privateKey.export({type:'pkcs8',format:'pem'}));
console.log(k.publicKey.export({type:'spki',format:'der'}).subarray(-32).toString('hex'))"
# -> la clave pública (hex) va al código de la app; offark-catalog.key se cifra y se guarda aparte.

# En cada catálogo:
node tools/build-catalog.mjs
node tools/sign-catalog.mjs --key /ruta/fuera/del/repo/offark-catalog.key
```

`.gitignore` debe incluir `*.key` y `*.pem` antes de generar ninguna clave.
