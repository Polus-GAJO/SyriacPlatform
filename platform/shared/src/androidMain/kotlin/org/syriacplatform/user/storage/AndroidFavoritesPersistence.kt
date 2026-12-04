package org.syriacplatform.user.storage

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

class AndroidFavoritesPersistence(context: Context) : FavoritesPersistence {
    private val file = File(context.applicationContext.filesDir, "favorites-v1.json")
    private val atomic = AtomicFile(file)

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        try {
            atomic.readFully().decodeToString()
        } catch (error: FileNotFoundException) {
            if (file.exists() || File(file.path + ".bak").exists() ||
                File(file.path + ".new").exists()) throw error
            null
        }
    }

    override suspend fun writeAtomically(content: String) = withContext(Dispatchers.IO) {
        val bytes = content.encodeToByteArray()
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
        check(atomic.readFully().contentEquals(bytes)) { "Favorites write verification failed" }
    }
}
