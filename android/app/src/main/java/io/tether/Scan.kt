package io.tether

import androidx.camera.core.*
import androidx.camera.view.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

@Composable
fun Scanner(a: MainActivity) {
    val worker = remember { Executors.newSingleThreadExecutor() }
    val controller = remember { LifecycleCameraController(a) }
    DisposableEffect(controller) {
        runCatching {
                controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                controller.setImageAnalysisAnalyzer(worker) { image ->
                    image.use {
                        try {
                            val plane = it.planes[0]
                            val pixels = ByteArray(plane.buffer.remaining())
                            plane.buffer.get(pixels)
                            val source =
                                PlanarYUVLuminanceSource(
                                    pixels,
                                    plane.rowStride,
                                    it.height,
                                    0,
                                    0,
                                    it.width,
                                    it.height,
                                    false,
                                )
                            val raw =
                                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
                            a.mainExecutor.execute { a.scanned(raw) }
                        } catch (_: ReaderException) {} catch (_: IllegalArgumentException) {}
                    }
                }
                controller.bindToLifecycle(a)
            }
            .onFailure {
                a.note = "Camera unavailable"
                a.scanning = false
            }
        onDispose {
            controller.unbind()
            worker.shutdown()
        }
    }
    AndroidView(
        { PreviewView(it).apply { this.controller = controller } },
        modifier = Modifier.fillMaxWidth().height(300.dp),
    )
}
