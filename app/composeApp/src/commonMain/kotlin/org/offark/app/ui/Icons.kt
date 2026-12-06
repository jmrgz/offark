package org.offark.app.ui

import org.jetbrains.compose.resources.DrawableResource
import org.offark.app.generated.resources.*

/** Category line icons (brand/icons + Lucide, see brand/README.md and tools/svg-to-vector.mjs). */
fun categoryIcon(id: String): DrawableResource = when (id) {
    "emergencia" -> Res.drawable.cat_emergencia
    "evacuacion" -> Res.drawable.cat_evacuacion
    "naturaleza" -> Res.drawable.cat_naturaleza
    "primeros_auxilios" -> Res.drawable.cat_primeros_auxilios
    "salud" -> Res.drawable.cat_salud
    "vulnerables" -> Res.drawable.cat_vulnerables
    "salud_mental" -> Res.drawable.cat_salud_mental
    "agua" -> Res.drawable.cat_agua
    "comida" -> Res.drawable.cat_comida
    "fuego_energia" -> Res.drawable.cat_fuego_energia
    "refugio" -> Res.drawable.cat_refugio
    "higiene" -> Res.drawable.cat_higiene
    "orientacion" -> Res.drawable.cat_orientacion
    "nudos" -> Res.drawable.cat_nudos
    "senales" -> Res.drawable.cat_senales
    "reparaciones" -> Res.drawable.cat_reparaciones
    "huerto_animales" -> Res.drawable.cat_huerto_animales
    "mascotas" -> Res.drawable.cat_mascotas
    "seguridad" -> Res.drawable.cat_seguridad
    "comunidad" -> Res.drawable.cat_comunidad
    "despues" -> Res.drawable.cat_despues
    "preparacion" -> Res.drawable.cat_preparacion
    "mi_plan" -> Res.drawable.cat_mi_plan
    "usar_offark" -> Res.drawable.cat_usar_offark
    else -> Res.drawable.cat_unknown
}

fun guideTypeIcon(type: String): DrawableResource = when (type) {
    "checklist" -> Res.drawable.ic_checklist
    "calculator" -> Res.drawable.ic_calculator
    "template" -> Res.drawable.ic_template
    "decision" -> Res.drawable.ic_decision
    else -> Res.drawable.ic_guide
}
