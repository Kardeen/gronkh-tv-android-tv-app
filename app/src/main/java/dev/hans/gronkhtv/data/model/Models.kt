package dev.hans.gronkhtv.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Video(
    val id: String = "",
    val title: String = "",
    val description: String? = null,
    val episode: Int = 0,
    val season: Int? = null,
    val views: Int = 0,
    @SerialName("is_commenting_disabled") val isCommentingDisabled: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    val meta: VideoMeta = VideoMeta(),
    val urls: VideoUrls = VideoUrls(),
    val channel: Channel? = null,
    val tags: List<TagRef> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    @SerialName("comment_count") val commentCount: Int = 0,
)

@Serializable
data class VideoMeta(
    val fps: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Long = 0,
)

@Serializable
data class VideoUrls(
    val playlist: String = "",
    val chat: String? = null,
    val thumbnail: String = "",
    val vtt: String? = null,
    val sprites: String? = null,
)

@Serializable
data class Channel(
    val id: String = "",
    val login: String = "",
    val displayname: String = "",
    @SerialName("is_verified") val isVerified: Boolean = false,
    val urls: ChannelUrls = ChannelUrls(),
)

@Serializable
data class ChannelUrls(
    val avatar: String? = null,
    val banner: String? = null,
)

@Serializable
data class TagRef(
    val id: String = "",
    @SerialName("tag_id") val tagId: Int = 0,
    val title: String = "",
)

@Serializable
data class Chapter(
    val id: String = "",
    val title: String? = null,
    val category: ChapterCategory? = null,
    val duration: Long = 0,
    @SerialName("start_offset") val startOffset: Long = 0,
    @SerialName("end_offset") val endOffset: Long = 0,
    val layer: Int = 0,
)

@Serializable
data class ChapterCategory(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    @SerialName("twitch_id") val twitchId: String? = null,
    val urls: CategoryUrls = CategoryUrls(),
)

@Serializable
data class CategoryUrls(
    val boxarts: Boxarts? = null,
    /** Neuer Cover-Pfad der Kategorien-Suche (top-level, meist null). */
    val cover: String? = null,
)

/** Kategorie aus /categories/search (Titel + Beschreibung werden gematcht). */
@Serializable
data class Category(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    val description: String? = null,
    @SerialName("videos_count") val videosCount: Int = 0,
    @SerialName("chapters_count") val chaptersCount: Int = 0,
    val urls: CategoryUrls = CategoryUrls(),
)

/**
 * Antwortform von /categories/search: slug und Zaehler liegen inzwischen
 * unter "meta" (frueher top-level), das Cover unter "urls.cover" bzw.
 * "game.cover.url"; "urls.boxarts" gibt es nicht mehr. Die Wire-Typen
 * werden in categorySearch auf das flache Category-Modell abgebildet.
 */
@Serializable
data class CategoryMeta(
    val slug: String = "",
    @SerialName("videos_count") val videosCount: Int = 0,
    @SerialName("chapters_count") val chaptersCount: Int = 0,
)

@Serializable
data class CategoryCover(val url: String? = null)

@Serializable
data class CategoryGame(val cover: CategoryCover? = null)

@Serializable
data class CategoryWire(
    val id: String = "",
    val title: String = "",
    val description: String? = null,
    val meta: CategoryMeta = CategoryMeta(),
    val urls: CategoryUrls = CategoryUrls(),
    val game: CategoryGame? = null,
)

@Serializable
data class PagedCategoriesWire(
    val data: List<CategoryWire> = emptyList(),
    val meta: PaginationMeta = PaginationMeta(),
)

fun CategoryWire.toCategory(): Category = Category(
    id = id,
    title = title,
    slug = meta.slug,
    description = description,
    videosCount = meta.videosCount,
    chaptersCount = meta.chaptersCount,
    urls = CategoryUrls(
        cover = urls.cover,
        boxarts = urls.boxarts ?: Boxarts(lg = urls.cover ?: game?.cover?.url),
    ),
)

@Serializable
data class Boxarts(
    val xs: String? = null,
    val sm: String? = null,
    val md: String? = null,
    val lg: String? = null,
    val xl: String? = null,
    val base: String? = null,
)

@Serializable
data class Tag(
    val id: String = "",
    @SerialName("tag_id") val tagId: Int = 0,
    val title: String = "",
)

@Serializable
data class VideoListResponse(
    val data: List<Video> = emptyList(),
)

@Serializable
data class VideoResponse(
    val data: Video? = null,
)

@Serializable
data class TagListResponse(
    val data: List<Tag> = emptyList(),
)

@Serializable
data class PaginationMeta(
    @SerialName("current_page") val currentPage: Int = 1,
    @SerialName("last_page") val lastPage: Int = 1,
    @SerialName("per_page") val perPage: Int = 20,
    val total: Int = 0,
)

@Serializable
data class PagedVideos(
    val data: List<Video> = emptyList(),
    val meta: PaginationMeta = PaginationMeta(),
)

@Serializable
data class PagedCategories(
    val data: List<Category> = emptyList(),
    val meta: PaginationMeta = PaginationMeta(),
)

/**
 * Eintrag der persoenlichen Watch-History (GET /watched/history, nur
 * angemeldet). offset_end ist die zuletzt erreichte Position in Sekunden,
 * offset_start der Startpunkt des geschauten Intervalls; "video" steckt
 * vollstaendig im Eintrag (Video-Modell inkl. Metadaten).
 */
@Serializable
data class WatchedEntry(
    val video: Video = Video(),
    @SerialName("offset_start") val offsetStart: Long = 0,
    @SerialName("offset_end") val offsetEnd: Long = 0,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class PagedWatched(
    val data: List<WatchedEntry> = emptyList(),
    val meta: PaginationMeta = PaginationMeta(),
)

/**
 * Antwort von /users/self. Das User-Objekt im Backend teilt viele Felder
 * mit Channel (id/login/displayname/urls.avatar) - wir parsen es deshalb
 * tolerant: siehe GronkhApi.selfProbe(), das je nach Verschachtelung entweder
 * das data-Objekt oder das Root-Objekt direkt in Channel dekodiert.
 */
@Serializable
data class SelfResponse(
    val data: Channel? = null,
)

@Serializable
data class SearchRequest(
    val query: String? = null,
    val sort: String = "date",
    val dir: String = "desc",
    val page: Int = 1,
)
