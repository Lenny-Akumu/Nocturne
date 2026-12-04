package app.nocturne

actual val platformKind: PlatformKind = PlatformKind.ANDROID

actual fun deviceName(): String {
    val maker = android.os.Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = android.os.Build.MODEL.orEmpty()
    return (if (model.startsWith(maker, true)) model else "$maker $model").trim().ifBlank { "Android" }
}

actual fun bluetoothOutput(): Boolean = runCatching {
    val am = AndroidContext.app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    val bt = setOf(
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER,
    )
    am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type in bt }
}.getOrDefault(false)
