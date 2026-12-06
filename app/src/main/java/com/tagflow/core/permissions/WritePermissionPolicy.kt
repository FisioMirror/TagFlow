package com.tagflow.core.permissions

import android.content.IntentSender
import android.net.Uri
import kotlin.Result

interface WritePermissionPolicy {
    fun request(uri: Uri, failure: Throwable?): Result<IntentSender?>

    /**
     * Pide permiso de escritura para varias pistas a la vez.
     * En Android 11+ se resuelve con una única solicitud del sistema.
     * En versiones anteriores devuelve null y cada pista se guarda por separado.
     */
    fun requestBatch(uris: List<Uri>): Result<IntentSender?> = Result.success(null)
}