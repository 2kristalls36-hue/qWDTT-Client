package com.wdtt.client

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The signed-in VK account's photo, shown in «Аккаунт VK» in place of the initials.
 * Downloaded from the address users.get gives (photo_200) into the app's own files and
 * nowhere else; the address of the saved photo is kept with the name, so the same photo
 * is not downloaded twice. When VK does not answer, the last saved photo stays. Forgotten
 * on sign-out with the name and ID ([forget]). The journal says only whether it was saved,
 * never the address.
 */
object VkAvatar {
    private const val FILE = "vk_avatar"
    /** A 200×200 photo is some ten kilobytes; anything far bigger is not one. */
    private const val MAX_BYTES = 1_000_000

    internal fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    /** How a photo is downloaded; replaced in tests. Null — not downloaded. */
    @Volatile internal var downloader: suspend (String) -> ByteArray? = { url -> download(url) }

    /**
     * Brings the saved photo to [wanted] (the address VK gave now; blank — the account has
     * no photo). [saved] is the address of the photo on the device. Returns the address
     * of the photo now on the device, blank for none.
     */
    suspend fun sync(context: Context, wanted: String, saved: String): String = withContext(Dispatchers.IO) {
        val file = file(context)
        when {
            wanted.isBlank() -> {
                if (file.delete() || saved.isNotBlank()) RawLog.add("[VK] фото профиля: нет у аккаунта")
                ""
            }
            samePhoto(wanted, saved) && file.exists() -> wanted
            else -> {
                val got = runCatching { downloader(wanted) }
                // Signed out while it was downloading: nothing is written after [forget].
                currentCoroutineContext().ensureActive()
                val bytes = got.getOrNull()
                if (bytes != null && isImage(bytes)) {
                    val part = File(file.parentFile, "$FILE.part")
                    part.writeBytes(bytes)
                    if (part.renameTo(file)) {
                        RawLog.add("[VK] фото профиля: сохранено")
                        wanted
                    } else {
                        part.delete()
                        saved.takeIf { file.exists() }.orEmpty()
                    }
                } else {
                    // Not downloaded: the last saved photo stays, and is asked for again next time.
                    val why = when {
                        got.isFailure -> got.exceptionOrNull().let { e ->
                            e?.message?.takeIf { it.startsWith("HTTP ") } ?: "нет ответа (${e?.javaClass?.simpleName})"
                        }
                        bytes == null -> "сервер не отдал файл"
                        else -> "файл не является изображением"
                    }
                    RawLog.add("[VK] фото профиля не загружено: $why")
                    saved.takeIf { file.exists() }.orEmpty()
                }
            }
        }
    }

    /**
     * VK gives the same photo from any of its servers and signs the address anew: only the path
     * and the crop tell one photo from another (found in report 2: saved again on every opening).
     */
    internal fun samePhoto(a: String, b: String): Boolean {
        fun key(url: String) = runCatching {
            val u = java.net.URI(url)
            u.path to u.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("crop=") }
        }.getOrNull()
        return a == b || (key(a) ?: return false) == key(b)
    }

    /** The saved photo, or null for none (or a file that is not a picture). */
    suspend fun load(context: Context): ImageBitmap? = withContext(Dispatchers.IO) {
        val file = file(context)
        if (!file.exists()) null else runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
    }

    /** Sign-out: the photo goes with the name and ID. */
    fun forget(context: Context) {
        file(context).delete()
        File(file(context).parentFile, "$FILE.part").delete()
    }

    private fun isImage(bytes: ByteArray): Boolean {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return false
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    private fun download(url: String): ByteArray? {
        val request = Request.Builder().url(url).get().build()
        return VkAccountProfile.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            val body = response.body ?: return null
            if (body.contentLength() > MAX_BYTES) return null
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            body.byteStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            out.toByteArray()
        }
    }
}
