package org.offark.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*

/**
 * One licence text bundled with the app (composeResources/files/licenses/, the same folder NOTICE points
 * to): [name] is the licence's own name, [usedBy] the components under it (proper names, not translated).
 */
data class BundledLicense(val name: String, val usedBy: String, val file: String)

object BundledLicenses {
    const val DIR = "files/licenses/"

    /** Every licence of the third-party components in NOTICE, in the order a reader looks for them. */
    val all: List<BundledLicense> = listOf(
        BundledLicense("Apache License 2.0", "ZXing, Gson, Timber, MapLibre Java, Kotlin, Compose, AndroidX, SentencePiece, Abseil, ruy, ssplit-cpp, Qwen2.5 models", "Apache-2.0.txt"),
        BundledLicense("MIT License", "Bouncy Castle, map sprites, Marian NMT, esaxx, yaml-cpp, spdlog, faiss, mio, phf, cnpy, zstr, sse2neon, half, llama.cpp, ggml", "MIT.txt"),
        BundledLicense("BSD 2-Clause License", "MapLibre Native, maplibre-android-gestures, zstd-jni, cpuinfo, darts-clone, pathie-cpp, simd_utils", "BSD-2-Clause.txt"),
        BundledLicense("BSD 3-Clause License", "Protomaps basemaps, Zstandard, protobuf-lite, CLI11, PCRE2", "BSD-3-Clause.txt"),
        BundledLicense("PCRE2 licence", "PCRE2 10.39", "PCRE2-LICENCE.txt"),
        BundledLicense("BSD Zero Clause License (0BSD)", "XZ for Java", "0BSD.txt"),
        BundledLicense("zlib License", "zlib", "Zlib.txt"),
        BundledLicense("ISC License", "Lucide icons", "Lucide-LICENSE.txt"),
        BundledLicense("Mozilla Public License 2.0", "bergamot-translator, Firefox Translations models", "MPL-2.0.txt"),
        BundledLicense("SIL Open Font License 1.1", "Atkinson Hyperlegible, Noto Sans (map labels), Noto Color Emoji (web preview)", "AtkinsonHyperlegible-OFL.txt"),
        BundledLicense("CC BY-SA 4.0", "OpenMoji pictograms; Wikipedia articles in ZIM libraries", "OpenMoji-CC-BY-SA-4.0.txt"),
        BundledLicense("Open Database License (ODbL) 1.0", "© OpenStreetMap contributors (map data)", "ODbL-1.0.txt"),
        BundledLicense("CC BY 4.0", "Map relief data: IGN/CNIG MDT02/MDT05/MDT50 (Spain) and other national elevation models, via Mapterhorn", "CC-BY-4.0.txt"),
    )
}

/** Settings → Licences → full texts: the list, and each text full screen. */
@Composable
fun LicensesDialog(onClose: () -> Unit) {
    var open by remember { mutableStateOf<BundledLicense?>(null) }
    Dialog(onDismissRequest = { if (open != null) open = null else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        open?.name ?: stringResource(Res.string.licenses_full_title),
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { if (open != null) open = null else onClose() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_close), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (open != null) Res.string.back else Res.string.licenses_close))
                    }
                }
                val l = open
                if (l == null) LicenseList { open = it } else LicenseText(l)
            }
        }
    }
}

@Composable
private fun LicenseList(onOpen: (BundledLicense) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(BundledLicenses.all) { l ->
            Column(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onOpen(l) }.padding(vertical = 10.dp, horizontal = 4.dp),
            ) {
                Text(l.name, style = MaterialTheme.typography.bodyLarge)
                Text(l.usedBy, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun LicenseText(l: BundledLicense) {
    val text by produceState<String?>(null, l.file) {
        value = runCatching { Res.readBytes(BundledLicenses.DIR + l.file).decodeToString() }.getOrDefault("")
    }
    val t = text
    if (t == null) {
        Text(stringResource(Res.string.loading), style = MaterialTheme.typography.bodyMedium)
        return
    }
    SelectionContainer {
        Text(
            t, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        )
    }
}
