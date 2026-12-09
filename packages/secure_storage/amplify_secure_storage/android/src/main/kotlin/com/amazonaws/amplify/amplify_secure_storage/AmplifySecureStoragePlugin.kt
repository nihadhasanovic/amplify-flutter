// Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
// SPDX-License-Identifier: Apache-2.0

package com.amazonaws.amplify.amplify_secure_storage

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.amazonaws.amplify.amplify_secure_storage.pigeons.AmplifySecureStoragePigeon

import io.flutter.embedding.engine.plugins.FlutterPlugin
import java.util.concurrent.ConcurrentHashMap

/** AmplifySecureStoragePlugin */
class AmplifySecureStoragePlugin: FlutterPlugin, AmplifySecureStoragePigeon {

  @VisibleForTesting
  internal lateinit var context: Context

  override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
    context = binding.applicationContext
    AmplifySecureStoragePigeon.setUp(binding.binaryMessenger, this)
    warmUp(context)
  }

  override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
    AmplifySecureStoragePigeon.setUp(binding.binaryMessenger, null)
  }

  override fun read(namespace: String, key: String, callback: (Result<String?>) -> Unit) {
    try {
      val repository = getOrCreateRepository(namespace)
      val value = repository.get(key)
      callback(Result.success(value))
    } catch (e: Exception) {
      callback(Result.failure(e))
    }
  }

  override fun write(
    namespace: String,
    key: String,
    value: String?,
    callback: (Result<Unit>) -> Unit
  ) {
    try {
      val repository = getOrCreateRepository(namespace)
      repository.put(key, value)
      callback(Result.success(Unit))
    } catch (e: Exception) {
      callback(Result.failure(e))
    }
  }

  override fun delete(namespace: String, key: String, callback: (Result<Unit>) -> Unit) {
    try {
      val repository = getOrCreateRepository(namespace)
      repository.remove(key)
      callback(Result.success(Unit))
    } catch (e: Exception) {
      callback(Result.failure(e))
    }
  }

  override fun removeAll(namespace: String, callback: (Result<Unit>) -> Unit) {
    try {
      val repository = getOrCreateRepository(namespace)
      repository.removeAll()
      callback(Result.success(Unit))
    } catch (e: Exception) {
      callback(Result.failure(e))
    }
  }

  private fun getOrCreateRepository(namespace: String) = getOrCreateRepository(context, namespace)

  companion object {
    /**
     * A map of repositories, with the key being the name of the repository. One for the whole
     * process, so the plugin reads the repositories [warmUp] opened before it attached.
     */
    private val repositories = ConcurrentHashMap<String, EncryptedKeyValueRepository>()

    /**
     * Opens the repositories an earlier launch created, each on a thread of its own, before Dart
     * asks for them. Opening one decrypts its keys with the Android Keystore (about 145 ms), and
     * Amplify's configure opened two of them one after the other at every launch. The plugin
     * calls it when it attaches; an app can call it sooner, from its activity's onCreate.
     * Repositories that already exist are left as they are.
     */
    @JvmStatic
    fun warmUp(context: Context) {
      val names = context.noBackupFilesDir.list() ?: return
      for (name in names) {
        if (!name.startsWith(EncryptedKeyValueRepository.INITIALIZATION_FLAG_PREFIX)) continue
        val namespace = name.removePrefix(EncryptedKeyValueRepository.INITIALIZATION_FLAG_PREFIX)
        if (repositories.containsKey(namespace)) continue
        val repository = getOrCreateRepository(context.applicationContext, namespace)
        Thread({
          try {
            repository.open()
          } catch (e: Exception) {
            // The read Dart makes fails the same way and reports it.
            Log.w("AmplifySecureStorage", "Opening $namespace ahead failed: $e")
          }
        }, "AmplifySecureStorageWarmUp").start()
      }
    }

    private fun getOrCreateRepository(context: Context, namespace: String): EncryptedKeyValueRepository {
      // Called from the warm-up and the plugin's task queue at once.
      return repositories.computeIfAbsent(namespace) { EncryptedKeyValueRepository(context, it) }
    }
  }

}
