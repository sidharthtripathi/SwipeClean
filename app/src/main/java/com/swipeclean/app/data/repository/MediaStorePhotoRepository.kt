package com.swipeclean.app.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import com.swipeclean.app.data.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface PhotoRepository {
    suspend fun loadAllPhotos(): List<PhotoItem>
    fun createBatchDeleteIntentSender(photos: List<PhotoItem>): IntentSender?
    suspend fun deleteLegacyPhotos(photos: List<PhotoItem>): Int
}

/**
 * Official Android MediaStore repository following Scoped Storage best practices.
 * Reads device albums/folders using BUCKET_ID & BUCKET_DISPLAY_NAME (Camera,
 * WhatsApp Images, Snapchat, Screenshots, Downloads, etc.) and batches
 * deletions safely via MediaStore.createDeleteRequest on Android 11+ (API 30+).
 */
class MediaStorePhotoRepository(
    private val contentResolver: ContentResolver
) : PhotoRepository {

    override suspend fun loadAllPhotos(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val items = mutableListOf<PhotoItem>()

        contentResolver.query(
            collection,
            projection,
            "${MediaStore.Images.Media.SIZE} > 0",
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val displayName = cursor.getString(nameCol) ?: "IMG_$id.jpg"
                val bucketId = cursor.getString(bucketIdCol) ?: "unknown"
                val rawBucketName = cursor.getString(bucketNameCol)?.trim()
                val bucketName = if (rawBucketName.isNullOrEmpty()) "Camera" else rawBucketName
                val dateTaken = cursor.getLong(dateTakenCol)
                val dateAddedSec = cursor.getLong(dateAddedCol)
                val timestampMillis = if (dateTaken > 0L) dateTaken else dateAddedSec * 1000L
                val sizeBytes = cursor.getLong(sizeCol)
                val width = cursor.getInt(widthCol)
                val height = cursor.getInt(heightCol)
                val mimeType = cursor.getString(mimeCol) ?: "image/jpeg"
                val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                items.add(
                    PhotoItem(
                        id = id,
                        contentUri = contentUri,
                        displayName = displayName,
                        bucketId = bucketId,
                        bucketName = bucketName,
                        relativePath = relativePath,
                        dateTakenMillis = timestampMillis,
                        sizeBytes = sizeBytes,
                        width = width,
                        height = height,
                        mimeType = mimeType
                    )
                )
            }
        }

        items
    }

    /**
     * Android 11+ (API 30+) official Scoped Storage batch delete dialog.
     * The system shows a single confirmation dialog displaying the photo count
     * and permanently removes them only after user approval.
     */
    override fun createBatchDeleteIntentSender(photos: List<PhotoItem>): IntentSender? {
        if (photos.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = photos.map { it.contentUri }
            return MediaStore.createDeleteRequest(contentResolver, uris).intentSender
        }
        return null
    }

    /**
     * Fallback deletion for Android 8–10 (API 26–29).
     */
    override suspend fun deleteLegacyPhotos(photos: List<PhotoItem>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (photo in photos) {
            runCatching {
                deleted += contentResolver.delete(photo.contentUri, null, null)
            }
        }
        deleted
    }
}
