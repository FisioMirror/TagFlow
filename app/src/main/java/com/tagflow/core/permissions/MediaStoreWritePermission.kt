package com.tagflow.core.permissions

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreWritePermission @Inject constructor(
    @ApplicationContext private val context: Context
) : WritePermissionPolicy by MediaStoreWritePermissionImpl(context)
