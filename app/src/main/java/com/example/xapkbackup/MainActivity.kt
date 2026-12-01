package com.example.xapkbackup

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: AppAdapter
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var busy = false

    // App e opções escolhidos, aguardando o usuário definir pasta e nome do arquivo
    private var pending: Triple<AppItem, Boolean, Boolean>? = null

    private val saveLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val p = pending
            pending = null
            val uri = res.data?.data
            if (res.resultCode == RESULT_OK && uri != null && p != null) {
                runBackup(p.first, p.second, p.third, uri)
            } else {
                status.text = "Backup cancelado"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        adapter = AppAdapter(packageManager) { askOptions(it) }

        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { adapter.filter(s?.toString().orEmpty()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        ensurePermission()
    }

    private fun ensurePermission() {
        val needs = Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needs) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ), 1
            )
        } else loadApps()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) loadApps()
        else {
            status.text = "Permissão de armazenamento negada"
            Toast.makeText(this, "Preciso da permissão de armazenamento", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadApps() {
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                val pm = packageManager
                pm.getInstalledApplications(0)
                    .filter {
                        (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                            (it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                    }
                    .filter { it.packageName != packageName }
                    .map {
                        val v = try { pm.getPackageInfo(it.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
                        AppItem(it.loadLabel(pm).toString(), it.packageName, v, it)
                    }
                    .sortedBy { it.label.lowercase() }
            }
            adapter.submit(items)
            status.text = "${items.size} apps. Toque em um para gerar o backup"
        }
    }

    private fun askOptions(app: AppItem) {
        if (busy) { Toast.makeText(this, "Aguarde o backup atual terminar", Toast.LENGTH_SHORT).show(); return }
        val checked = booleanArrayOf(true, true)
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setMultiChoiceItems(
                arrayOf("Incluir OBB (Android/obb)", "Incluir dados externos (Android/data)"),
                checked
            ) { _, i, isChecked -> checked[i] = isChecked }
            .setPositiveButton("Escolher pasta e nome") { _, _ ->
                pending = Triple(app, checked[0], checked[1])
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, BackupManager.suggestedName(this@MainActivity, app.info))
                }
                saveLauncher.launch(intent)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun runBackup(app: AppItem, obb: Boolean, data: Boolean, uri: Uri) {
        busy = true
        progress.progress = 0
        progress.visibility = View.VISIBLE
        status.text = "Gerando backup de ${app.label}..."
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val out = contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Não foi possível abrir o destino")
                    BackupManager.backup(this@MainActivity, app.info, obb, data, out) { p ->
                        runOnUiThread { progress.progress = p }
                    }
                }
            }
            busy = false
            progress.visibility = View.GONE
            result.onSuccess { skipped ->
                val extra = if (skipped > 0) " ($skipped arquivos sem acesso foram ignorados)" else ""
                status.text = "Pronto! Salvo em: ${uri.lastPathSegment}$extra"
            }.onFailure {
                status.text = "Erro: ${it.message}"
            }
        }
    }
}
