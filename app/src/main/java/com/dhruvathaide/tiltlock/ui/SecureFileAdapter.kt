package com.dhruvathaide.tiltlock.ui

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.SecureFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A file is the same row for as long as it is stored in the same place. */
private object SameFile : DiffUtil.ItemCallback<SecureFile>() {
    override fun areItemsTheSame(oldItem: SecureFile, newItem: SecureFile): Boolean =
        oldItem.file == newItem.file

    override fun areContentsTheSame(oldItem: SecureFile, newItem: SecureFile): Boolean =
        oldItem == newItem
}

class SecureFileAdapter(
    private val scope: CoroutineScope,
    private val loadThumbnail: suspend (SecureFile, Int) -> Bitmap?,
    private val onItemClick: (SecureFile) -> Unit,
    private val onMoreClick: (SecureFile, View) -> Unit
) : ListAdapter<SecureFile, SecureFileAdapter.FileViewHolder>(SameFile) {

    private var isGridView: Boolean = true

    /** Rebinds every row, for when loading was cancelled while the screen was away. */
    fun reloadThumbnails() {
        notifyItemRangeChanged(0, itemCount, Unit)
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
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: FileViewHolder) {
        holder.release()
    }

    inner class FileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvName: TextView = itemView.findViewById(R.id.fileName)
        private val ivIcon: ImageView = itemView.findViewById(R.id.ivIcon)
        private val tvMeta: TextView = itemView.findViewById(R.id.tvMeta)
        private val ivMore: ImageView = itemView.findViewById(R.id.ivMore)
        private val iconTint: ColorStateList? = ivIcon.imageTintList
        private var thumbnailJob: Job? = null

        fun bind(file: SecureFile) {
            tvName.text = file.name
            
            thumbnailJob?.cancel()
            showIcon(getIconForFile(file.name))
            thumbnailJob = if (file.isImage) {
                scope.launch {
                    loadThumbnail(file, ivIcon.layoutParams.width)?.let(::showThumbnail)
                }
            } else {
                null
            }
            
            tvMeta.text = itemView.context.getString(R.string.file_meta, getExtensionLabel(file.name))
            
            itemView.setOnClickListener {
                onItemClick(file)
            }
            
            ivMore.setOnClickListener {
                onMoreClick(file, ivMore)
            }
        }
        
        fun release() {
            thumbnailJob?.cancel()
            ivIcon.setImageDrawable(null)
        }

        private fun showIcon(iconRes: Int) {
            ivIcon.imageTintList = iconTint
            ivIcon.scaleType = ImageView.ScaleType.FIT_CENTER
            ivIcon.setImageResource(iconRes)
        }

        private fun showThumbnail(bitmap: Bitmap) {
            ivIcon.imageTintList = null
            ivIcon.scaleType = ImageView.ScaleType.CENTER_CROP
            ivIcon.setImageBitmap(bitmap)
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
