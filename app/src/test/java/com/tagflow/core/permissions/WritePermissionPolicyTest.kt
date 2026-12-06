package com.tagflow.core.permissions

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.app.RemoteAction
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class WritePermissionPolicyTest {

    private lateinit var mockContext: Context
    private lateinit var mockContentResolver: ContentResolver
    private lateinit var pendingIntent: PendingIntent
    private lateinit var intentSender: IntentSender
    private lateinit var testUri: Uri

    @Before
    fun setUp() {
        mockContext = mock(Context::class.java)
        mockContentResolver = mock(ContentResolver::class.java)
        pendingIntent = mock(PendingIntent::class.java)
        intentSender = mock(IntentSender::class.java)
        testUri = mock(Uri::class.java)
        `when`(mockContext.contentResolver).thenReturn(mockContentResolver)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
    }

    private fun policy(
        sdkInt: Int,
        factory: (List<Uri>) -> PendingIntent = { pendingIntent }
    ) = MediaStoreWritePermissionImpl(
        context = mockContext,
        contentResolver = mockContentResolver,
        sdkInt = sdkInt,
        createWriteRequest = factory
    )

    @Test
    fun `API 30 requests write access and returns its IntentSender`() {
        val result = policy(Build.VERSION_CODES.R).request(testUri, null)

        assertTrue(result.isSuccess)
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 30 retries write access after a SecurityException`() {
        val result = policy(Build.VERSION_CODES.R).request(
            testUri,
            SecurityException("Permission denied")
        )

        assertTrue(result.isSuccess)
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 30 ignores unrelated failures and does not request access`() {
        var requested = false
        val result = policy(Build.VERSION_CODES.R) {
            requested = true
            pendingIntent
        }.request(testUri, IllegalStateException("Other error"))

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        assertTrue(!requested)
    }

    @Test
    fun `API 29 reuses the RecoverableSecurityException IntentSender`() {
        val remoteAction = mock(RemoteAction::class.java)
        val recoverable = mock(RecoverableSecurityException::class.java)
        `when`(recoverable.userAction).thenReturn(remoteAction)
        `when`(remoteAction.actionIntent).thenReturn(pendingIntent)

        val result = policy(Build.VERSION_CODES.Q).request(testUri, recoverable)

        assertTrue(result.isSuccess)
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 29 without a recoverable exception returns null`() {
        val result = policy(Build.VERSION_CODES.Q).request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 28 delegates to legacy storage permission`() {
        `when`(mockContext.checkCallingOrSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
            .thenReturn(PackageManager.PERMISSION_DENIED)

        val result = policy(Build.VERSION_CODES.P).request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        verify(mockContext).checkCallingOrSelfPermission(
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
    }

    @Test
    fun `API 30 factory failure is reported`() {
        val result = policy(Build.VERSION_CODES.R) {
            throw IllegalStateException("boom")
        }.request(testUri, null)

        assertTrue(result.isFailure)
    }

    @Test
    fun `requestBatch is a no-op before API 30`() {
        var requested = false
        val result = policy(Build.VERSION_CODES.Q) {
            requested = true
            pendingIntent
        }.requestBatch(listOf(testUri))

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        assertTrue(!requested)
    }

    @Test
    fun `requestBatch skips the prompt when every URI is writable`() {
        `when`(mockContentResolver.openFileDescriptor(testUri, "rw")).thenReturn(null)
        var requested = false
        val result = policy(Build.VERSION_CODES.R) {
            requested = true
            pendingIntent
        }.requestBatch(listOf(testUri))

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        assertTrue(!requested)
        verify(mockContentResolver, never()).openFileDescriptor(testUri, "w")
    }

    @Test
    fun `requestBatch requests access when a URI is not writable`() {
        `when`(mockContentResolver.openFileDescriptor(testUri, "rw"))
            .thenThrow(SecurityException("denied"))
        val result = policy(Build.VERSION_CODES.R).requestBatch(listOf(testUri))

        assertTrue(result.isSuccess)
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `empty batch returns immediately`() {
        val result = policy(Build.VERSION_CODES.R).requestBatch(emptyList())

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }
}
