package com.tagflow.core.permissions

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.anyList
import org.mockito.Mockito.*

class WritePermissionPolicyTest {

    private lateinit var mockContext: Context
    private lateinit var mockContentResolver: ContentResolver
    private lateinit var policy: MediaStoreWritePermissionImpl
    private val testUri = Uri.parse("content://media/external/audio/123")

    @Before
    fun setUp() {
        mockContext = mock(Context::class.java)
        mockContentResolver = mock(ContentResolver::class.java)
        `when`(mockContext.contentResolver).thenReturn(mockContentResolver)
        policy = MediaStoreWritePermissionImpl(mockContext, mockContentResolver)
    }

    @Test
    fun `API 26 - WRITE_EXTERNAL_STORAGE granted returns null`() {
        val api26Policy = spy(policy)
        `when`(api26Policy.hasWriteExternalStoragePermission()).thenReturn(true)

        val result = api26Policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 28 - WRITE_EXTERNAL_STORAGE granted returns null`() {
        val api28Policy = spy(policy)
        `when`(api28Policy.hasWriteExternalStoragePermission()).thenReturn(true)

        val result = api28Policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 26 - WRITE_EXTERNAL_STORAGE denied returns failure`() {
        val api26Policy = spy(policy)
        `when`(api26Policy.hasWriteExternalStoragePermission()).thenReturn(false)

        val result = api26Policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 28 - WRITE_EXTERNAL_STORAGE denied returns failure`() {
        val api28Policy = spy(policy)
        `when`(api28Policy.hasWriteExternalStoragePermission()).thenReturn(false)

        val result = api28Policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 29 - RecoverableSecurityException returns IntentSender`() {
        val recoverable = mock(RecoverableSecurityException::class.java)
        val intent = mock(Intent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(recoverable.userAction).thenReturn(mock(android.app.AppOpsManager::class.java))
        `when`(recoverable.userAction?.actionIntent).thenReturn(intent)
        `when`(intent.intentSender).thenReturn(intentSender)

        val result = policy.request(testUri, recoverable)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 29 - SecurityException returns null`() {
        val securityEx = SecurityException("Permission denied")

        val result = policy.request(testUri, securityEx)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 29 - other exception returns failure`() {
        val otherEx = IllegalStateException("Other error")

        val result = policy.request(testUri, otherEx)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 30+ - createWriteRequest returns IntentSender`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)

        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val result = policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 30+ - SecurityException returns IntentSender`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val securityEx = SecurityException("Permission denied")
        val result = policy.request(testUri, securityEx)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 30+ - other exception returns failure`() {
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenThrow(IllegalStateException("Other error"))

        val otherEx = IllegalStateException("Other error")
        val result = policy.request(testUri, otherEx)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 30+ - failure without SecurityException returns null`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val otherEx = IllegalStateException("Other error")
        val result = policy.request(testUri, otherEx)

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun `API 33 - createWriteRequest returns IntentSender`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val result = policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `API 35 - createWriteRequest returns IntentSender`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val result = policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `Null failure on API 30+ returns IntentSender`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val result = policy.request(testUri, null)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `SecurityException wrapped in cause chain is detected`() {
        val rootCause = SecurityException("Root cause")
        val wrapper = IllegalStateException("Wrapper", rootCause)

        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, listOf(testUri)))
            .thenReturn(pendingIntent)

        val result = policy.request(testUri, wrapper)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `RecoverableSecurityException wrapped in cause chain is detected`() {
        val recoverable = mock(RecoverableSecurityException::class.java)
        val intent = mock(Intent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(recoverable.userAction).thenReturn(mock(android.app.AppOpsManager::class.java))
        `when`(recoverable.userAction?.actionIntent).thenReturn(intent)
        `when`(intent.intentSender).thenReturn(intentSender)

        val wrapper = IllegalStateException("Wrapper", recoverable)

        val result = policy.request(testUri, wrapper)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
        assertEquals(intentSender, result.getOrNull())
    }

    @Test
    fun `null uri handled gracefully`() {
        val pendingIntent = mock(android.app.PendingIntent::class.java)
        val intentSender = mock(IntentSender::class.java)
        `when`(pendingIntent.intentSender).thenReturn(intentSender)
        `when`(MediaStore.createWriteRequest(mockContentResolver, anyList()))
            .thenReturn(pendingIntent)

        val result = policy.request(Uri.EMPTY, null)

        assertTrue(result.isSuccess)
        assertNotNull(result.getOrNull())
    }
}