package org.offark.app.kit.pc

import org.offark.app.kit.KitRequest
import java.util.Locale

/** Options of the PC kit builder (Spanish names, English aliases). See [usage]. */
data class PcOptions(
    /** The OffArk folder, or the drive root that holds (or will hold) it. */
    val target: String? = null,
    /** esencial | completo | none ("total", merged into completo on 29 nov 2026, reads as completo). */
    val profile: String? = null,
    val languages: Set<String>? = null,
    /** Basic world map (z0-6); null = what the pack says (it is in every pack). */
    val world: Boolean? = null,
    /** Places of the world list / catalogue regions, or custom zones "name=W,S,E,N[:z]". */
    val zones: List<String> = emptyList(),
    /** "lat,lon[,km]": a square around a point, like "Mi zona actual" on the phone. */
    val around: List<String> = emptyList(),
    val add: Set<String> = emptySet(),
    val remove: Set<String> = emptySet(),
    /** The separate Leisure pack (free books and novels), on top of the pack, like the phone's switch. */
    val leisure: Boolean = false,
    /** The separate local AI pack: basica | media | avanzada | all | none (KitRequest.aiChoice); null = none. */
    val ai: String? = null,
    val offarkApk: String? = null,
    val index: Boolean = true,
    val indexOnly: Boolean = false,
    val dryRun: Boolean = false,
    val yes: Boolean = false,
    val update: Boolean = false,
    val findZone: String? = null,
    val list: Boolean = false,
    val guided: Boolean = false,
    /** Language of the program's messages: es | en. */
    val lang: String = defaultLang(),
    val label: String = "OFFARK",
    val catalog: String? = null,
    val places: String? = null,
    val help: Boolean = false,
) {
    val es: Boolean get() = lang == "es"

    /** No choice given at all: ask the questions (double click on preparar-kit.cmd). */
    val interactive: Boolean
        get() = guided || (target == null && !help && !list && findZone == null)

    companion object {
        fun defaultLang(): String = if (Locale.getDefault().language == "es") "es" else "en"

        class BadArgs(message: String) : Exception(message)

        private val PROFILES = mapOf(
            "esencial" to "esencial", "essential" to "esencial", "completo" to "completo", "complete" to "completo",
            // "total" was merged into "completo" (29 nov 2026): old scripts keep working.
            "total" to "completo", "ninguno" to "none", "ninguna" to "none", "none" to "none", "mapas" to "none", "maps" to "none",
        )

        fun parse(args: List<String>): PcOptions {
            var o = PcOptions(lang = args.langArg() ?: defaultLang())
            val es = o.es
            var i = 0
            fun value(name: String, inline: String?): String {
                if (inline != null) return inline
                if (i + 1 >= args.size) throw BadArgs(if (es) "falta el valor de $name" else "missing value for $name")
                return args[++i]
            }
            fun list(v: String) = v.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            while (i < args.size) {
                val a = args[i]
                // "--opt=value" (the value may hold more '=': --zona=pueblo=-4.1,40.6,-3.9,40.75)
                val (name, inline) = if (a.startsWith("--") && '=' in a) a.substringBefore('=') to a.substringAfter('=') else a to null
                when (name) {
                    "-h", "--help", "--ayuda", "/?" -> o = o.copy(help = true)
                    "--perfil", "--profile", "--pack" -> {
                        val v = value(name, inline).lowercase()
                        o = o.copy(profile = PROFILES[v] ?: throw BadArgs(if (es) "pack desconocido: $v (esencial, completo o ninguno)" else "unknown pack: $v (esencial, completo or none)"))
                    }
                    "--idiomas", "--languages", "--langs" -> o = o.copy(languages = list(value(name, inline)).map { it.lowercase() }.toSet())
                    "--mapa-mundo", "--world" -> o = o.copy(world = true)
                    "--sin-mapa-mundo", "--no-world" -> o = o.copy(world = false)
                    "--zona", "--zone", "--region" -> o = o.copy(zones = o.zones + value(name, inline))
                    "--alrededor", "--around" -> o = o.copy(around = o.around + value(name, inline))
                    "--anadir", "--añadir", "--add", "--extra" -> o = o.copy(add = o.add + list(value(name, inline)))
                    "--quitar", "--remove", "--without" -> o = o.copy(remove = o.remove + list(value(name, inline)))
                    "--ocio", "--leisure" -> o = o.copy(leisure = true)
                    "--ia", "--ai" -> {
                        val v = value(name, inline)
                        o = o.copy(ai = KitRequest.aiChoice(v) ?: throw BadArgs(if (es) "nivel de IA desconocido: $v (basica, media, avanzada, todas o ninguna)"
                            else "unknown AI level: $v (basic, medium, advanced, all or none)"))
                    }
                    "--apk-offark", "--offark-apk" -> o = o.copy(offarkApk = value(name, inline))
                    "--sin-indices", "--sin-índices", "--no-index" -> o = o.copy(index = false)
                    "--solo-indices", "--solo-índices", "--index-only" -> o = o.copy(indexOnly = true)
                    "--simular", "--dry-run" -> o = o.copy(dryRun = true)
                    "--si", "--sí", "-y", "--yes" -> o = o.copy(yes = true)
                    "--actualizar", "--update" -> o = o.copy(update = true)
                    "--buscar-zona", "--find-zone" -> o = o.copy(findZone = value(name, inline))
                    "--lista", "--list" -> o = o.copy(list = true)
                    "--guiado", "--guided", "--interactive" -> o = o.copy(guided = true)
                    "--lang", "--idioma-programa" -> { value(name, inline) }
                    "--etiqueta", "--label" -> o = o.copy(label = value(name, inline))
                    "--catalogo", "--catálogo", "--catalog" -> o = o.copy(catalog = value(name, inline))
                    "--lugares", "--places" -> o = o.copy(places = value(name, inline))
                    else -> {
                        if (a.startsWith("-") && a.length > 1 && !Regex("^-?\\d").containsMatchIn(a.drop(1))) throw BadArgs(if (es) "opción desconocida: $a (prueba --ayuda)" else "unknown option: $a (try --help)")
                        if (o.target != null) throw BadArgs(if (es) "solo un destino: ${o.target} y $a" else "only one target: ${o.target} and $a")
                        o = o.copy(target = a)
                    }
                }
                i++
            }
            if (o.update && o.profile != null) throw BadArgs(if (es) "--actualizar usa lo elegido la última vez: no pongas --perfil" else "--update reuses the last choices: do not give --profile")
            return o
        }

        private fun List<String>.langArg(): String? {
            for ((i, a) in withIndex()) {
                if (a == "--lang" || a == "--idioma-programa") return getOrNull(i + 1)?.lowercase()?.takeIf { it == "es" || it == "en" }
                if (a.startsWith("--lang=")) return a.substringAfter('=').lowercase().takeIf { it == "es" || it == "en" }
            }
            return null
        }

        fun usage(es: Boolean): String = if (es) """
            |OffArk: preparar Mi kit (pendrive) desde el PC, con el mismo motor que el móvil.
            |
            |Uso:  preparar-kit                      (sin nada: te hace las preguntas)
            |      preparar-kit DESTINO [opciones]
            |
            |DESTINO   la unidad (E:\ , /media/usb) o su carpeta OffArk. Se crea OffArk\ si no existe.
            |
            |Qué llevar:
            |  --perfil esencial|completo|ninguno         pack de bibliotecas y apps (ninguno = solo mapas)
            |  --idiomas es,en                            idiomas de las bibliotecas (por defecto es,en)
            |  --zona NOMBRE                              mapa de un lugar: país, región, ciudad, continente,
            |                                             "todo-el-mundo" o región del catálogo (repetible)
            |  --zona nombre=O,S,E,N[:zoom]               zona a medida (grados; zoom máx. 15)
            |  --alrededor LAT,LON[,KM]                   cuadrado alrededor de un punto (50 km si no se dice)
            |  --mapa-mundo / --sin-mapa-mundo            mapa básico del mundo (va en todos los packs)
            |  --ocio                                     y el pack aparte de Ocio: libros y novelas libres
            |  --ia basica|media|avanzada|todas           y el pack aparte de IA local (sin internet: responde con
            |                                             las guías, resume, ayuda a escribir). Básica ~0,5 GB para
            |                                             móviles de 3 GB de RAM, media ~1,1 GB (4 GB), avanzada
            |                                             ~2,5 GB (8 GB); todas = las tres, cada móvil usa la mayor
            |  --anadir ID,ID   --quitar ID,ID            extras del catálogo (ver --lista)
            |  --apk-offark RUTA                          el instalador de OffArk (.apk) que se copia al kit
            |
            |Cómo:
            |  --actualizar        rehace el kit con lo elegido la última vez: solo baja lo que cambió
            |  --simular           calcula tamaños y espacio, no descarga nada
            |  --sin-indices       no preparar la búsqueda dentro del texto de las bibliotecas
            |  --solo-indices      solo preparar esa búsqueda (y el manifiesto) con lo que ya hay
            |  --si                no preguntar antes de empezar
            |  --lista             packs, idiomas y extras del catálogo
            |  --buscar-zona TEXTO buscar lugares para --zona
            |  --lang es|en        idioma de los mensajes
            |
            |Se puede parar con Ctrl+C en cualquier momento: al volver a ejecutarlo continúa donde iba.
            """.trimMargin() else """
            |OffArk: prepare Mi kit (USB drive) on a PC, with the same engine as the phone.
            |
            |Usage: preparar-kit                      (nothing: asks the questions)
            |       preparar-kit TARGET [options]
            |
            |TARGET    the drive (E:\ , /media/usb) or its OffArk folder. OffArk/ is created if missing.
            |
            |What:
            |  --profile esencial|completo|none           pack of libraries and apps (none = maps only)
            |  --languages es,en                          library languages (default: es,en)
            |  --zone NAME                                map of a place: country, region, city, continent,
            |                                             "todo-el-mundo" or a catalogue region (repeatable)
            |  --zone name=W,S,E,N[:zoom]                 custom zone (degrees; max zoom 15)
            |  --around LAT,LON[,KM]                      square around a point (50 km by default)
            |  --world / --no-world                       basic world map (in every pack)
            |  --leisure                                  plus the separate Leisure pack: free books and novels
            |  --ai basic|medium|advanced|all             plus the separate local AI pack (offline: answers from the
            |                                             guides, summarises, helps you write). Basic ~0.5 GB for
            |                                             phones with 3 GB of RAM, medium ~1.1 GB (4 GB), advanced
            |                                             ~2.5 GB (8 GB); all = the three, each phone uses the biggest
            |  --add ID,ID   --remove ID,ID               catalogue extras (see --list)
            |  --offark-apk PATH                          the OffArk installer (.apk) copied into the kit
            |
            |How:
            |  --update            redo the kit with the last choices: only what changed is downloaded
            |  --dry-run           sizes and free space only, downloads nothing
            |  --no-index          do not prepare the search inside the libraries' text
            |  --index-only        only prepare that search (and the manifest) for what is there
            |  --yes               do not ask before starting
            |  --list              packs, languages and catalogue extras
            |  --find-zone TEXT    find places for --zone
            |  --lang es|en        language of the messages
            |
            |Stop it with Ctrl+C at any time: run it again and it continues where it was.
            """.trimMargin()
    }
}
