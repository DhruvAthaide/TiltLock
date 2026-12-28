package com.dhruvathaide.tiltlock.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.SecureFile

class SecureFileAdapter(
    private val onItemClick: (SecureFile) -> Unit,
    private val onMoreClick: (SecureFile, View) -> Unit
) : RecyclerView.Adapter<SecureFileAdapter.FileViewHolder>() {

    private var files: List<SecureFile> = emptyList()
    private var isGridView: Boolean = true

    fun submitList(newFiles: List<SecureFile>) {
        files = newFiles
        notifyDataSetChanged()
    }

    fun setGridView(isGrid: Boolean) {
        if (isGridView != isGrid) {
            isGridView = isGrid
            notifyDataSetChanged()
        }
    }

    // Each layout is its own view type, so a holder recycled from the other mode is never reused.
    override fun getItemViewType(position: Int): Int =
        if (isGridView) R.layout.item_secure_file_grid else R.layout.item_secure_file

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder =
        FileViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false))

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(files[position])
    }

    override fun getItemCount() = files.size

    inner class FileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvName: TextView = itemView.findViewById(R.id.fileName)
        private val ivIcon: android.widget.ImageView = itemView.findViewById(R.id.ivIcon)
        private val tvMeta: TextView = itemView.findViewById(R.id.tvMeta)
        private val ivMore: android.widget.ImageView = itemView.findViewById(R.id.ivMore)

        fun bind(file: SecureFile) {
            tvName.text = file.name
            
            // Set Icon
            val iconRes = getIconForFile(file.name)
            ivIcon.setImageResource(iconRes)
            
            tvMeta.text = itemView.context.getString(R.string.file_meta, getExtensionLabel(file.name))
            
            itemView.setOnClickListener {
                onItemClick(file)
            }
            
            ivMore.setOnClickListener {
                onMoreClick(file, ivMore)
            }
        }
        
        private fun getIconForFile(name: String): Int {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".pdf") -> R.drawable.ic_file_pdf
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") -> R.drawable.ic_file_image
                lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".aac") -> R.drawable.ic_file_audio
                lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".avi") -> R.drawable.ic_file_video
                lower.endsWith(".doc") || lower.endsWith(".docx") || lower.endsWith(".txt") -> R.drawable.ic_file_doc
                else -> R.drawable.ic_file_doc // Default
            }
        }

        private fun getExtensionLabel(name: String): String {
            return if (name.contains(".")) {
                name.substringAfterLast(".").uppercase()
            } else {
                itemView.context.getString(R.string.file_type_generic)
            }
        }
    }
}
