# tools/maps

| Script | Qué hace |
|---|---|
| `make-places.mjs` | Lista del mundo de "Descargar mapa" / "Preparar Mi kit" → `files/maps/places.json` (Natural Earth, dominio público) |
| `measure-sizes.mjs` | Mide el tamaño real del recorte de cada sitio de esa lista → `sizes-measured.json` |
| `build-map-styles.mjs`, `make-world-lite.py` | Estilos del mapa y mundo básico incluido en la app |

## Tamaños de los mapas (medidos)

Los tamaños de `places.json` no son estimaciones: se miden sobre el build mundial de Protomaps sin bajar
ninguna tesela. `measure-sizes.mjs` lee solo los directorios del PMTiles v3 (≈ 350 MB por peticiones de
rango, con caché), suma la longitud de las teselas de cada caja y zoom (las teselas repetidas —mar,
bosque— una sola vez, como hace `pmtiles extract`) y añade el directorio (≈ 2 bytes por tesela). Da también
el tamaño al zoom con el que el móvil recorta las zonas enormes (`KitSizes.phoneMaxZoom`: mundo z12,
Rusia/Canadá/Asia/América del Norte z14).

Comprobado contra `pmtiles extract --dry-run` (go-pmtiles 1.31.2): España 3 952 / 3 952 MB, Portugal 653 / 653,
Canarias 63 / 62,9, Comunidad de Madrid 121 / 121,8, Madrid ciudad 19,4 / 18,7, Alemania 7,2 / 7,23 GB,
Nigeria 1,3 / 1,28 GB, Chile 1,1 / 1,13 GB, París 186 / 186, Lagos 54 / 53,6, Tokio 235 / 234.

**Última medición:** 18 nov 2026, build `20261117` (Protomaps basemap 4.15.2), planeta 139,5 GB a z15.

### Volver a medir

```sh
# 1) (solo si cambian nombres/cajas) regenerar la lista con Natural Earth (ver cabecera de make-places.mjs)
node tools/maps/make-places.mjs /tmp/ne
# 2) medir todos los sitios (unos 2-3 min la primera vez; la caché va a <tmp>/offark-pmtiles)
node tools/maps/measure-sizes.mjs --build latest      # o --build 20261117
# 3) meter los tamaños medidos en places.json
node tools/maps/make-places.mjs /tmp/ne
```

El paso 2 imprime la comparación con los tamaños `--dry-run` de `catalog/manifest.yaml`; el 3, la precisión
del modelo de reserva (solo se usa para un sitio sin medir), p. ej. países ×1,5 de mediana (antes ×2,8).
La app estima "Mi zona actual" (un radio alrededor del usuario) a partir del sitio medido que la rodea con
el área más parecida (`MapSizes.estimateZone`).
