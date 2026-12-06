package com.tagflow.core.permissions

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlin.Result
import kotlin.Result.Companion.failure
import kotlin.Result.Companion.success

class MediaStoreWritePermissionImpl(
    private val context: Context,
    private val contentResolver: ContentResolver = context.contentResolver,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val createWriteRequest: (List<Uri>) -> PendingIntent = { uris ->
        MediaStore.createWriteRequest(contentResolver, uris)
    }
) : WritePermissionPolicy {

    override fun request(uri: Uri, failure: Throwable?): Result<IntentSender?> {
        return try {
            when {
                sdkInt >= Build.VERSION_CODES.R -> {
                    val securityException = failure?.findSecurityException()
                    if (failure != null && securityException == null) {
                        success(null)
                    } else {
                        val intentSender = createWriteRequest(listOf(uri)).intentSender
                        success(intentSender)
                    }
                }
                sdkInt >= Build.VERSION_CODES.Q -> {
                    val recoverable = failure?.findRecoverableSecurityException()
                    recoverable?.userAction?.actionIntent?.intentSender?.let { sender ->
                        success(sender)
                    } ?: success(null)
                }
                else -> {
                    if (hasWriteExternalStoragePermission()) {
                        success(null)
                    } else {
                        success(null)
                    }
                }
            }
        } catch (e: SecurityException) {
            success(null)
        } catch (e: RecoverableSecurityException) {
            e.userAction?.actionIntent?.intentSender?.let { sender ->
                success(sender)
            } ?: success(null)
        } catch (e: Exception) {
            failure(e)
        }
    }

    override fun requestBatch(uris: List<Uri>): Result<IntentSender?> {
        if (uris.isEmpty()) return success(null)
        if (sdkInt < Build.VERSION_CODES.R) return success(null)
        if (canWriteAll(uris)) return success(null)
        return try {
            success(createWriteRequest(uris).intentSender)
        } catch (e: SecurityException) {
            success(null)
        } catch (e: Exception) {
            failure(e)
        }
    }

    private fun canWriteAll(uris: List<Uri>): Boolean = uris.all { uri ->
        runCatching {
            contentResolver.openFileDescriptor(uri, "rw")?.use { }
        }.isSuccess
    }

    private fun hasWriteExternalStoragePermission(): Boolean {
        if (sdkInt > Build.VERSION_CODES.P) return true
        return context.checkCallingOrSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun Throwable.findSecurityException(): SecurityException? {
        var current: Throwable? = this
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (current is SecurityException) return current
            current = current.cause
            depth++
        }
        return null
    }

    private fun Throwable.findRecoverableSecurityException(): RecoverableSecurityException? {
        var current: Throwable? = this
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (current is RecoverableSecurityException) return current
            current = current.cause
            depth++
        }
        return null
    }

    companion object {
        private const val MAX_CAUSE_DEPTH = 16
    }
}