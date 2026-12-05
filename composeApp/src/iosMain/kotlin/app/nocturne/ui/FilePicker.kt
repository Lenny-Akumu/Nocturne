package app.nocturne.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject
import platform.posix.memcpy

private class DocDelegate(val onUrls: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onUrls(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onUrls(emptyList())
}

private var activeDoc: DocDelegate? = null

private fun top(): UIViewController? {
    var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.bytesOut(): ByteArray {
    val n = length.toInt()
    val out = ByteArray(n)
    if (n > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

@Composable
actual fun rememberFilePicker(extensions: Set<String>, multiple: Boolean, onPicked: (List<Pair<String, ByteArray>>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    return remember<() -> Unit> {
        {
            val types = extensions.mapNotNull { UTType.typeWithFilenameExtension(it) }.ifEmpty { listOf(UTTypeData) }
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
            picker.allowsMultipleSelection = multiple
            val d = DocDelegate { urls ->
                activeDoc = null
                val files = urls.mapNotNull { u ->
                    val data = NSData.create(contentsOfURL = u) ?: return@mapNotNull null
                    (u.lastPathComponent ?: "file") to data.bytesOut()
                }
                if (files.isNotEmpty()) cb.value(files)
            }
            activeDoc = d
            picker.delegate = d
            top()?.presentViewController(picker, true, null)
            Unit
        }
    }
}

actual fun unzip(bytes: ByteArray, maxTotal: Long): Map<String, ByteArray>? = null
