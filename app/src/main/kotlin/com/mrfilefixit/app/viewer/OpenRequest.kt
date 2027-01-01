package com.mrfilefixit.app.viewer

import android.content.Intent

/**
 * A file handed from the viewer to one of the app's tools ("Edit, rotate, mirror or compress", "Open in PDF tools").
 * Travels as an explicit intent to MainActivity with a read grant for that one file.
 */
data class OpenRequest(val tool: Tool, val uri: String) {
    enum class Tool { IMAGE, PDF }

    override fun toString(): String = "OpenRequest($tool)"

    companion object {
        const val EXTRA_TOOL = "com.mrfilefixit.app.extra.OPEN_TOOL"

        fun from(intent: Intent?): OpenRequest? {
            val tool = intent?.getStringExtra(EXTRA_TOOL)?.let { name -> Tool.entries.firstOrNull { it.name == name } }
            val uri = intent?.data?.toString()
            return if (tool != null && uri != null) OpenRequest(tool, uri) else null
        }
    }
}
