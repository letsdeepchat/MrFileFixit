package com.mrfilefixit.app.viewer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import com.mrfilefixit.app.MainActivity
import com.mrfilefixit.app.locale.AppLocale
import com.mrfilefixit.app.theme.ThemeBoot
import com.mrfilefixit.core.domain.viewer.ViewableKind
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.files.viewer.ViewerRouteContent
import com.mrfilefixit.feature.files.viewer.ViewerTool
import com.mrfilefixit.feature.files.zip.ZipRouteContent
import com.mrfilefixit.feature.player.MiniPlayerBar
import com.mrfilefixit.feature.player.PlayerActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * "Open with Mr File Fixit": the entry point other apps (file managers, Downloads, WhatsApp, Gmail) use to show a file.
 * It reads only the one file it was handed, through the read grant that came with the intent, so no storage
 * permission is needed on any Android version. PDFs, Office files, text and pictures open in the offline viewer, ZIPs
 * in ZIP tools, and videos and music in the player.
 */
@AndroidEntryPoint
class ViewerActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data?.toString()
        if (uri == null) {
            finish()
            return
        }
        val mime = intent.type ?: contentResolver.getType(uri.toUri())
        val kind = ViewableKind.detect(mime, uri.substringAfterLast('/'))
        if (kind?.isMedia == true) {
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .setDataAndType(uri.toUri(), mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            finish()
            return
        }
        val theme = ThemeBoot.read(this)
        ThemeBoot.paintWindow(this, theme)
        enableEdgeToEdge()
        setContent {
            MffTheme(themeMode = theme) {
                Column {
                    Box(Modifier.weight(1f)) {
                        if (kind == ViewableKind.ZIP) {
                            ZipRouteContent(archive = uri, onBack = ::finish)
                        } else {
                            ViewerRouteContent(uri, mime, onBack = ::finish, onOpenTool = ::openInApp)
                        }
                    }
                    MiniPlayerBar()
                }
            }
        }
    }

    /** Hands the same file to Image tools or PDF tools in the main app, with a read grant for that file only. */
    private fun openInApp(tool: ViewerTool, uri: String) {
        val target = when (tool) {
            ViewerTool.IMAGE_TOOLS -> OpenRequest.Tool.IMAGE
            ViewerTool.PDF_TOOLS -> OpenRequest.Tool.PDF
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .setData(uri.toUri())
                .putExtra(OpenRequest.EXTRA_TOOL, target.name)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
        )
    }
}
