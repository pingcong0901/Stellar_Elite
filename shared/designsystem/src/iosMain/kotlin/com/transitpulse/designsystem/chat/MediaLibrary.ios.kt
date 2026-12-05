package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVURLAsset
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSSortDescriptor
import platform.Foundation.dataWithContentsOfURL
import platform.Photos.PHAsset
import platform.Photos.PHAssetCollection
import platform.Photos.PHAssetCollectionSubtypeAlbumRegular
import platform.Photos.PHAssetCollectionSubtypeAny
import platform.Photos.PHAssetCollectionSubtypeSmartAlbumFavorites
import platform.Photos.PHAssetCollectionSubtypeSmartAlbumUserLibrary
import platform.Photos.PHAssetCollectionSubtypeSmartAlbumVideos
import platform.Photos.PHAssetCollectionTypeAlbum
import platform.Photos.PHAssetCollectionTypeSmartAlbum
import platform.Photos.PHAssetMediaTypeVideo
import platform.Photos.PHFetchOptions
import platform.Photos.PHFetchResult
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsResizeModeFast
import platform.Photos.PHVideoRequestOptions
import platform.Photos.PHVideoRequestOptionsDeliveryModeHighQualityFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.coroutines.resume

/** iOS：系统照片库（PhotoKit）。相簿 id：recents / favorites / videos / 用户相簿的 localIdentifier。 */
@OptIn(ExperimentalForeignApi::class)
private class IosMediaLibrary : MediaLibrary {
    override val available = true
    private val manager = PHImageManager.defaultManager()

    private fun newestFirst() = PHFetchOptions().apply {
        sortDescriptors = listOf(NSSortDescriptor.sortDescriptorWithKey("creationDate", ascending = false))
    }

    private fun smart(subtype: Long): PHAssetCollection? =
        PHAssetCollection.fetchAssetCollectionsWithType(PHAssetCollectionTypeSmartAlbum, subtype, null).firstObject as? PHAssetCollection

    private fun assets(albumId: String?): PHFetchResult {
        val collection = when (albumId) {
            null, RECENTS -> smart(PHAssetCollectionSubtypeSmartAlbumUserLibrary)
            FAVORITES -> smart(PHAssetCollectionSubtypeSmartAlbumFavorites)
            VIDEOS -> smart(PHAssetCollectionSubtypeSmartAlbumVideos)
            else -> PHAssetCollection.fetchAssetCollectionsWithLocalIdentifiers(listOf(albumId), null).firstObject as? PHAssetCollection
        }
        return if (collection != null) PHAsset.fetchAssetsInAssetCollection(collection, newestFirst())
        else PHAsset.fetchAssetsWithOptions(newestFirst())
    }

    override suspend fun albums(): List<MediaAlbum> {
        val list = mutableListOf(
            MediaAlbum(RECENTS, "", assets(RECENTS).count.toInt()),
            MediaAlbum(FAVORITES, "", assets(FAVORITES).count.toInt()),
            MediaAlbum(VIDEOS, "", assets(VIDEOS).count.toInt()),
        )
        val user = PHAssetCollection.fetchAssetCollectionsWithType(PHAssetCollectionTypeAlbum, PHAssetCollectionSubtypeAlbumRegular, null)
        for (i in 0 until user.count.toInt()) {
            val c = user.objectAtIndex(i.toULong()) as? PHAssetCollection ?: continue
            val n = PHAsset.fetchAssetsInAssetCollection(c, null).count.toInt()
            if (n > 0) list += MediaAlbum(c.localIdentifier, c.localizedTitle ?: "", n)
        }
        @Suppress("UNUSED_VARIABLE") val unused = PHAssetCollectionSubtypeAny
        return list
    }

    override suspend fun items(albumId: String?, limit: Int): List<MediaItem> {
        val result = assets(albumId)
        val n = minOf(result.count.toInt(), limit)
        return (0 until n).mapNotNull { i ->
            val a = result.objectAtIndex(i.toULong()) as? PHAsset ?: return@mapNotNull null
            MediaItem(a.localIdentifier, a.mediaType == PHAssetMediaTypeVideo, (a.duration * 1000).toLong(),
                a.pixelWidth.toInt(), a.pixelHeight.toInt())
        }
    }

    private fun asset(item: MediaItem): PHAsset? =
        PHAsset.fetchAssetsWithLocalIdentifiers(listOf(item.id), null).firstObject as? PHAsset

    override suspend fun thumbnail(item: MediaItem, sizePx: Int): ImageBitmap? {
        val a = asset(item) ?: return null
        val options = PHImageRequestOptions().apply {
            resizeMode = PHImageRequestOptionsResizeModeFast
            deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
            networkAccessAllowed = true
        }
        val image: UIImage? = suspendCancellableCoroutine { cont ->
            manager.requestImageForAsset(a, CGSizeMake(sizePx.toDouble(), sizePx.toDouble()), PHImageContentModeAspectFill, options) { img, _ ->
                if (cont.isActive) cont.resume(img)
            }
        }
        val jpeg = image?.let { UIImageJPEGRepresentation(it, 0.8) } ?: return null
        return decodeImage(jpeg.toByteArray())
    }

    override suspend fun load(item: MediaItem): PickedMedia? {
        val a = asset(item) ?: return null
        return if (item.isVideo) {
            val options = PHVideoRequestOptions().apply {
                deliveryMode = PHVideoRequestOptionsDeliveryModeHighQualityFormat
                networkAccessAllowed = true
            }
            val data: NSData? = suspendCancellableCoroutine { cont ->
                manager.requestAVAssetForVideo(a, options) { av, _, _ ->
                    val url = (av as? AVURLAsset)?.URL
                    if (cont.isActive) cont.resume(url?.let { NSData.dataWithContentsOfURL(it) })
                }
            }
            data?.let { PickedMedia(it.toByteArray(), "video-${item.id.take(8).filter { c -> c.isLetterOrDigit() }}.mov", "video/quicktime", true,
                item.width, item.height, item.durationMs) }
        } else {
            // 一律转成 JPEG（HEIC 在 Android / 桌面无法直接显示）
            val options = PHImageRequestOptions().apply {
                deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
                networkAccessAllowed = true
            }
            val longest = maxOf(item.width, item.height).coerceAtLeast(1)
            val scale = minOf(1.0, 2560.0 / longest)
            val image: UIImage? = suspendCancellableCoroutine { cont ->
                manager.requestImageForAsset(a, CGSizeMake(item.width * scale, item.height * scale), PHImageContentModeAspectFill, options) { img, _ ->
                    if (cont.isActive) cont.resume(img)
                }
            }
            val jpeg = image?.let { UIImageJPEGRepresentation(it, 0.88) } ?: return null
            val (w, h) = image.size.useContents { width.toInt() to height.toInt() }
            PickedMedia(jpeg.toByteArray(), "photo-${item.id.take(8).filter { c -> c.isLetterOrDigit() }}.jpg", "image/jpeg", false, w, h)
        }
    }

    companion object {
        const val RECENTS = "recents"
        const val FAVORITES = "favorites"
        const val VIDEOS = "videos"
    }
}

@Composable
actual fun rememberMediaLibrary(): MediaLibrary = remember { IosMediaLibrary() }
