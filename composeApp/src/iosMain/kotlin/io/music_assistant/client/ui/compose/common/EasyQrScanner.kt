package io.music_assistant.client.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.publicvalue.multiplatform.qrcode.CameraPosition
import org.publicvalue.multiplatform.qrcode.CodeType
import org.publicvalue.multiplatform.qrcode.ScannerWithPermissions

/** [QrScanner] on EasyQRScan, which uses AVFoundation on iOS. */
class EasyQrScanner : QrScanner {
    @Composable
    override fun Preview(modifier: Modifier, onScanned: (String) -> Unit) {
        ScannerWithPermissions(
            modifier = modifier,
            onScanned = { text ->
                onScanned(text)
                true // stops the scanner after the first code
            },
            types = listOf(CodeType.QR),
            cameraPosition = CameraPosition.BACK,
            enableTorch = false,
        )
    }
}
