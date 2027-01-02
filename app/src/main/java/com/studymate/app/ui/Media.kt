package com.studymate.app.ui

import android.media.MediaMetadataRetriever
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

@Composable
fun VideoAttachment(name: String) {
  val context = LocalContext.current
  val path = File(File(context.filesDir, "attachments"), name).path
  var playing by remember { mutableStateOf(false) }
  val frame = remember(name) {
    runCatching {
      val reader = MediaMetadataRetriever()
      try { reader.setDataSource(path); reader.getFrameAtTime(0) } finally { reader.release() }
    }.getOrNull()
  }
  frame?.let { Image(it.asImageBitmap(), "Video thumbnail", Modifier.width(200.dp)) }
  TextButton({ playing = true }) { Text("▶ Play video") }
  if (playing) AlertDialog(onDismissRequest = { playing = false },
    text = {
      AndroidView({ ctx ->
        VideoView(ctx).apply {
          setVideoPath(path)
          setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
          start()
        }
      }, Modifier.fillMaxWidth().height(260.dp))
    },
    confirmButton = { TextButton({ playing = false }) { Text("Close") } })
}
