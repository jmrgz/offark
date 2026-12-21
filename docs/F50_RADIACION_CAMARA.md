# F50 · Radiación con la cámara: qué dice la evidencia (21 dic 2026)

Investigación sin código, para que decida el dueño. Conversión: 1 mrem/h ≈ 10 µSv/h (gamma).

## Resumen

Con la lente tapada, el móvil detecta gamma solo desde **~10–100 µSv/h** (100–1000 veces el fondo natural), con
calibración **por modelo** (sin ella, errores > 100 %), y tarda **minutos** en dar una lectura estable. En campos
muy altos falla o se satura **sin avisar**. **No sirve** en el tramo 1–10 µSv/h, que es donde se decide confinarse.

| Aspecto | Dato | Fuente |
|---|---|---|
| Umbral fiable | ~10–20 µSv/h (iPhone 6s); −79 % de error a 6 µSv/h; 0,35 µSv/h no se ve | [Sci Rep 2021](https://pmc.ncbi.nlm.nih.gov/articles/PMC8209145) |
| Umbral fiable | Lineal desde > 20 µGy/h (Galaxy S2) y > 30 µGy/h (iPhone 4S) | [ANSTO](https://ansto.gov.au/news/ionising-radiation-measurements-evaluated-portable-devices) |
| GammaPix, 8 modelos | Desde 25–100 µSv/h según modelo, techo ~10 mSv/h; errores > 100 % en la mayoría | [BNL/OSTI](https://www.osti.gov/servlets/purl/1633327) |
| Apps iOS 2013 | < 50 µSv/h sin lecturas consistentes; < 10 µSv/h "highly suspect" | [NSTec/OSTI](https://www.osti.gov/servlets/purl/1135822) |
| Tiempo | 4–10 min (Sci Rep); 340–730 s por medida (BNL) | ídem |
| 10 Sv/h | Todos los móviles dan error de cámara | BNL |
| Saturación | Una app se queda en ~2 mSv/h con 400 mSv/h reales, sin avisar | NSTec |
| Lo mejor visto | RadioactivityCounter: R² > 0,99 entre ~20 µSv/h y 0,4 Sv/h, con factor por modelo | NSTec |
| 2025 (IA, sin tapar) | Alerta en 6 s entre 250 y 2800 µSv/h; 1 solo modelo; sin app pública | [arXiv 2508.08541](https://arxiv.org/html/2508.08541v1) |

## Detalles

- **Calibración**: por modelo, con fuente trazable (Cs-137); la respuesta suele ser lineal (un factor). Con Co-60 la
  ganancia baja un 10–25 %. Influye la orientación. Hay que registrar el ruido del sensor (~4 min) **antes** de la
  emergencia. Ninguna app comercial da barras de error.
- **Android**: hace falta Camera2 con `MANUAL_SENSOR`, `NOISE_REDUCTION_MODE_OFF`, `HOT_PIXEL_MODE_OFF` (la corrección
  de píxeles calientes borra justo los impactos), exposición manual, mejor RAW. Fabricantes con lecturas sin sentido
  (Galaxy S2–S4 en las pruebas de INL). Calor, batería y luz que se cuela por el tapado dan falsos positivos. En
  móviles con varias cámaras, cada una responde distinto.
- **Código abierto**: [CREDO detector](https://github.com/credo-science/credo-detector-android) (MIT, cuenta
  partículas, no mide dosis); CRAYFIS (todos los derechos reservados); DECO (sin licencia localizada); Cogliati et
  al., INL ([arXiv 1401.0766](https://arxiv.org/abs/1401.0766)), algoritmo sin código.
- **Reguladores**: no se encontró ningún comunicado (CSN, NRC, OIEA). Las advertencias vienen de laboratorios
  (BNL, NSTec, ANSTO): avisar cuando no es fiable, indicar saturación, declarar el tiempo de medida.

## Recomendación

1. **No** un medidor con cifra en µSv/h: engaña justo donde importa.
2. Como mucho, una **alarma experimental de dosis alta** sin cifra («posible radiación alta, > ~0,1 mSv/h»),
   medida mínima de 3–5 min. Un error de cámara o una saturación cuentan como posible alarma. Nunca decir «sin
   radiación», sino «no se detecta radiación alta». Texto fijo: «no detecta niveles bajos; no es un dosímetro;
   sigue a Protección Civil».
3. **Sin una fuente calibrada para probar y una lista de modelos validados, mejor no implementarlo**: poca ventaja
   real y mucho riesgo de falsa tranquilidad.

**Decisión pendiente del dueño.**
