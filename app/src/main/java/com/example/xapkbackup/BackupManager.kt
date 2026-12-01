package com.example.xapkbackup

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Gera um .xapk (zip) com:
 *  - manifest.json
 *  - APK base + splits (na raiz)
 *  - Android/obb/<pacote>/...   (opcional)
 *  - Android/data/<pacote>/...  (opcional)
 *
 * Dados privados (/data/data) NÃO são incluídos: exigem root.
 */
object BackupManager {

    private class Entry(val name: String, val file: File?)

    /** Nome sugerido no seletor de arquivos (o usuário pode editar). */
    fun suggestedName(ctx: Context, app: ApplicationInfo): String {
        val pm = ctx.packageManager
        val pi = pm.getPackageInfo(app.packageName, 0)
        val label = app.loadLabel(pm).toString()
        return "${safe(label)}_${pi.versionName ?: pi.versionCode}.xapk"
    }

    /** Escreve o .xapk em [output]. Retorna quantos arquivos foram ignorados por falta de acesso. */
    fun backup(
        ctx: Context,
        app: ApplicationInfo,
        includeObb: Boolean,
        includeData: Boolean,
        output: OutputStream,
        onProgress: (Int) -> Unit
    ): Int {
        val pm = ctx.packageManager
        val pkg = app.packageName
        val pi = pm.getPackageInfo(pkg, 0)
        val label = app.loadLabel(pm).toString()

        // 1) APKs
        val apkEntries = mutableListOf<Entry>()
        apkEntries += Entry("$pkg.apk", File(app.sourceDir))
        app.splitSourceDirs?.forEach { apkEntries += Entry(File(it).name, File(it)) }

        // 2) Arquivos externos
        val ext = Environment.getExternalStorageDirectory()
        val extra = mutableListOf<Entry>()
        val obbPrefix = "Android/obb/$pkg"
        if (includeObb) collect(File(ext, obbPrefix), obbPrefix, extra)
        if (includeData) collect(File(ext, "Android/data/$pkg"), "Android/data/$pkg", extra)

        val all = apkEntries + extra
        val total = all.sumOf { it.file?.length() ?: 0L }.coerceAtLeast(1L)

        // 3) manifest.json (formato XAPK)
        val manifest = JSONObject().apply {
            put("xapk_version", 2)
            put("package_name", pkg)
            put("name", label)
            put("version_code", PackageInfoCompat.getLongVersionCode(pi).toString())
            put("version_name", pi.versionName ?: "")
            put("min_sdk_version", if (Build.VERSION.SDK_INT >= 24) app.minSdkVersion.toString() else "21")
            put("target_sdk_version", app.targetSdkVersion.toString())
            put("split_apks", JSONArray().apply {
                apkEntries.forEach {
                    put(JSONObject().apply {
                        put("file", it.name)
                        put("id", if (it.name == "$pkg.apk") "base" else it.name.removeSuffix(".apk"))
                    })
                }
            })
            put("expansions", JSONArray().apply {
                extra.filter { it.file != null && it.name.startsWith("$obbPrefix/") && it.name.endsWith(".obb") }
                    .forEach {
                        put(JSONObject().apply {
                            put("file", it.name)
                            put("install_location", "EXTERNAL_STORAGE")
                            put("install_path", it.name)
                        })
                    }
            })
        }

        // 4) Zip
        var skipped = 0
        var done = 0L
        val buf = ByteArray(64 * 1024)

        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.setLevel(1) // rápido; APK/OBB já são comprimidos
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray())
            zip.closeEntry()

            for (e in all) {
                if (e.file == null) { // pasta (inclusive vazia)
                    zip.putNextEntry(ZipEntry(e.name.trimEnd('/') + "/"))
                    zip.closeEntry()
                    continue
                }
                val input = try { FileInputStream(e.file) } catch (ex: Exception) { skipped++; continue }
                input.use { ins ->
                    zip.putNextEntry(ZipEntry(e.name))
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        zip.write(buf, 0, n)
                        done += n
                        onProgress((done * 100 / total).toInt().coerceAtMost(100))
                    }
                    zip.closeEntry()
                }
            }
        }
        return skipped
    }

    /** Percorre pasta e subpastas (inclusive vazias). */
    private fun collect(dir: File, prefix: String, out: MutableList<Entry>) {
        if (!dir.exists()) return
        dir.walkTopDown().forEach { f ->
            val rel = f.relativeTo(dir).path.replace('\\', '/')
            val name = if (rel.isEmpty()) prefix else "$prefix/$rel"
            if (f.isDirectory) out += Entry(name, null) else out += Entry(name, f)
        }
    }

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
}
