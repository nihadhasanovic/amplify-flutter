// Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
// SPDX-License-Identifier: Apache-2.0

package com.amazonaws.amplify.amplify_secure_storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [24, 33])
class AmplifySecureStoragePluginTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun flagFile(namespace: String) =
        File(context.noBackupFilesDir, EncryptedKeyValueRepository.INITIALIZATION_FLAG_PREFIX + namespace)

    @Before
    fun setup() {
        FakeAndroidKeyStore.setup
    }

    @After
    fun tearDown() {
        flagFile("warm").delete()
        flagFile("new").delete()
        flagFile("early").delete()
    }

    private fun plugin() = AmplifySecureStoragePlugin().also { it.context = context }

    private fun AmplifySecureStoragePlugin.readNow(namespace: String, key: String): String? {
        var result: Result<String?>? = null
        read(namespace, key) { result = it }
        return result!!.getOrThrow()
    }

    // Repositories live for the whole process (and test class), so each test uses names of its own.

    @Test
    fun `a read while the warm-up opens the repository gets the stored value`() {
        // As an earlier launch left it: written, with its flag file, but not in this process's map.
        EncryptedKeyValueRepository(context, "warm").put("key_1", "val_1")

        val plugin = plugin()
        AmplifySecureStoragePlugin.warmUp(context)

        assertEquals("val_1", plugin.readNow("warm", "key_1"))
    }

    @Test
    fun `the warm-up leaves repositories no launch created to the first read`() {
        val plugin = plugin()
        AmplifySecureStoragePlugin.warmUp(context)

        assertNull(plugin.readNow("new", "key_1"))
        plugin.write("new", "key_1", "val_1") {}
        assertEquals("val_1", plugin.readNow("new", "key_1"))
    }

    @Test
    fun `a warm-up before the plugin attaches serves the plugin's reads and writes`() {
        EncryptedKeyValueRepository(context, "early").put("key_1", "val_1")

        // From the activity's onCreate, then again when the plugin attaches.
        AmplifySecureStoragePlugin.warmUp(context)
        val plugin = plugin()
        AmplifySecureStoragePlugin.warmUp(context)

        assertEquals("val_1", plugin.readNow("early", "key_1"))
        plugin.write("early", "key_2", "val_2") {}
        assertEquals("val_2", plugin.readNow("early", "key_2"))
        assertEquals("val_2", EncryptedKeyValueRepository(context, "early").get("key_2"))
    }
}
