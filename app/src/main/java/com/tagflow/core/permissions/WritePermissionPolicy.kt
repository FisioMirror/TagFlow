package com.tagflow.core.permissions

import android.net.Uri
import kotlin.Result

interface WritePermissionPolicy {
    fun request(uri: Uri, failure: Throwable?): Result<android.content.IntentSender?>
}