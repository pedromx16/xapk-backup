package com.example.xapkbackup

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class AppItem(
    val label: String,
    val packageName: String,
    val versionName: String,
    val info: ApplicationInfo
)

class AppAdapter(
    private val pm: PackageManager,
    private val onClick: (AppItem) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var all = listOf<AppItem>()
    private var shown = listOf<AppItem>()

    fun submit(list: List<AppItem>) {
        all = list
        shown = list
        notifyDataSetChanged()
    }

    fun filter(query: String) {
        shown = if (query.isBlank()) all else all.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
        val details: TextView = view.findViewById(R.id.details)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = shown[position]
        holder.icon.setImageDrawable(item.info.loadIcon(pm))
        holder.label.text = item.label
        holder.details.text = "${item.packageName}  •  v${item.versionName}"
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = shown.size
}
