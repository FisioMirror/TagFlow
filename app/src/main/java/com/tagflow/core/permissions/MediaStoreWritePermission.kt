package com.tagflow.core.permissions

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreWritePermission @Inject constructor(
    @ApplicationContext private val context: Context
) : WritePermissionPolicy by MediaStoreWritePermissionImpl(context) {
    
    override fun request(uri: Uri, failure: Throwable?): kotlin.Result<android.content.IntentSender?> {
        return super.request(uri, failure)
    }
}