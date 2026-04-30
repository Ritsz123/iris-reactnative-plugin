package com.onedge.irissdk

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.facebook.react.bridge.*
import com.facebook.react.modules.core.DeviceEventManagerModule
import com.onedge.iris.sdk.IrisSdk
import com.onedge.iris.sdk.IrisSdkConfig
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

class IrisSdkModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun getName() = "IrisSdk"

    // ── initialize ────────────────────────────────────────────────────────────

    @ReactMethod
    fun initialize(
        azureAccount: String,
        azureContainer: String,
        azureSasToken: String,
        promise: Promise
    ) {
        try {
            IrisSdk.init(
                reactApplicationContext,
                IrisSdkConfig(
                    azureAccount   = azureAccount,
                    azureContainer = azureContainer,
                    azureSasToken  = azureSasToken
                )
            )
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("INIT_FAILED", e.message, e)
        }
    }

    // ── isReady ───────────────────────────────────────────────────────────────

    @ReactMethod
    fun isReady(promise: Promise) {
        promise.resolve(IrisSdk.isReady())
    }

    // ── companyId ─────────────────────────────────────────────────────────────

    @ReactMethod
    fun companyId(promise: Promise) {
        promise.resolve(IrisSdk.companyId())
    }

    // ── downloadModels ────────────────────────────────────────────────────────

    @ReactMethod
    fun downloadModels(companyId: String, promise: Promise) {
        scope.launch(Dispatchers.IO) {
            try {
                IrisSdk.downloadModels(reactApplicationContext, companyId) { p ->
                    scope.launch(Dispatchers.Main) {
                        val map = Arguments.createMap().apply {
                            putString("fileName",        p.fileName)
                            putInt("filePct",            p.filePct)
                            putInt("fileIndex",          p.fileIndex)
                            putInt("totalFiles",         p.totalFiles)
                            putDouble("bytesDownloaded", p.bytesDownloaded.toDouble())
                        }
                        reactApplicationContext
                            .getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
                            .emit("IrisSdkProgress", map)
                    }
                }
                scope.launch(Dispatchers.Main) { promise.resolve(null) }
            } catch (e: Exception) {
                scope.launch(Dispatchers.Main) { promise.reject("DOWNLOAD_FAILED", e.message, e) }
            }
        }
    }

    // ── analyze ───────────────────────────────────────────────────────────────

    @ReactMethod
    fun analyze(imageBase64: String, promise: Promise) {
        scope.launch {
            try {
                val bytes = android.util.Base64.decode(imageBase64, android.util.Base64.DEFAULT)
                val bmp   = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                val r     = IrisSdk.analyze(bmp)

                val out = ByteArrayOutputStream()
                r.annotatedBitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                bmp.recycle()

                val annotatedBase64 = android.util.Base64.encodeToString(
                    out.toByteArray(), android.util.Base64.NO_WRAP
                )

                val detections = Arguments.createArray()
                r.detections.forEach { d ->
                    val det = Arguments.createMap().apply {
                        putDouble("confidence", d.confidence.toDouble())
                        putString("className",  d.className)
                        val bbox = Arguments.createArray().apply {
                            pushDouble(d.bbox.left.toDouble())
                            pushDouble(d.bbox.top.toDouble())
                            pushDouble(d.bbox.right.toDouble())
                            pushDouble(d.bbox.bottom.toDouble())
                        }
                        putArray("bbox", bbox)
                    }
                    detections.pushMap(det)
                }

                val sosMap = Arguments.createMap()
                r.sos.forEach { (k, v) -> sosMap.putDouble(k, v.toDouble()) }

                val result = Arguments.createMap().apply {
                    putString("annotatedImageBase64", annotatedBase64)
                    putMap("sos",                     sosMap)
                    putArray("detections",            detections)
                    putDouble("totalMs",              r.totalMs.toDouble())
                }
                promise.resolve(result)
            } catch (e: Exception) {
                promise.reject("ANALYZE_FAILED", e.message, e)
            }
        }
    }

    // ── clearModels ───────────────────────────────────────────────────────────

    @ReactMethod
    fun clearModels(promise: Promise) {
        scope.launch {
            try {
                IrisSdk.clearModels()
                promise.resolve(null)
            } catch (e: Exception) {
                promise.reject("CLEAR_FAILED", e.message, e)
            }
        }
    }

    override fun onCatalystInstanceDestroy() {
        super.onCatalystInstanceDestroy()
        scope.cancel()
    }

    // Required by RN event emitter pattern — no-ops on the native side
    @ReactMethod fun addListener(eventName: String) {}
    @ReactMethod fun removeListeners(count: Int) {}
}
