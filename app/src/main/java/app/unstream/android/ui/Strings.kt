package app.unstream.android.ui

import androidx.compose.runtime.compositionLocalOf
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.DownloadState
import app.unstream.android.core.Quality
import app.unstream.android.core.Source

// All UI copy lives here, keyed by language. Persian is spoken register,
// Array backed on purpose: a constructor with 256 parameters overflows
// the dex invoke register limit and the verifier rejects the class at
// launch. Property names stay the same, values live in one array.
class Strings(val fa: Boolean, private val values: Array<String>) {
    val appName: String get() = values[0]
    val home: String get() = values[1]
    val library: String get() = values[2]
    val playlists: String get() = values[3]
    val downloads: String get() = values[4]
    val settings: String get() = values[5]
    val back: String get() = values[6]
    val searchHint: String get() = values[7]
    val heroTitle: String get() = values[8]
    val heroBlurb: String get() = values[9]
    val search: String get() = values[10]
    val openLink: String get() = values[11]
    val paste: String get() = values[12]
    val recentSearches: String get() = values[13]
    val clearRecent: String get() = values[14]
    val searching: String get() = values[15]
    val opening: String get() = values[16]
    val resultsFor: String get() = values[17]
    val tracks: String get() = values[18]
    val albums: String get() = values[19]
    val artists: String get() = values[20]
    val playlistKind: String get() = values[21]
    val albumKind: String get() = values[22]
    val artistKind: String get() = values[23]
    val trackKind: String get() = values[24]
    val nothingFound: String get() = values[25]
    val nothingFoundHint: String get() = values[26]
    val tryAgain: String get() = values[27]
    val somethingWrong: String get() = values[28]
    val offlineHint: String get() = values[29]
    val download: String get() = values[30]
    val downloadAll: String get() = values[31]
    val downloadSelected: String get() = values[32]
    val selectAll: String get() = values[33]
    val clearSelection: String get() = values[34]
    val playAll: String get() = values[35]
    val shuffle: String get() = values[36]
    val play: String get() = values[37]
    val pause: String get() = values[38]
    val next: String get() = values[39]
    val previous: String get() = values[40]
    val repeatOff: String get() = values[41]
    val repeatAll: String get() = values[42]
    val repeatOne: String get() = values[43]
    val queue: String get() = values[44]
    val upNext: String get() = values[45]
    val nowPlaying: String get() = values[46]
    val queueEmpty: String get() = values[47]
    val playNext: String get() = values[48]
    val addToQueue: String get() = values[49]
    val addToPlaylist: String get() = values[50]
    val removeFromQueue: String get() = values[51]
    val lyrics: String get() = values[52]
    val lyricsNone: String get() = values[53]
    val lyricsNoneHint: String get() = values[54]
    val lyricsFailed: String get() = values[55]
    val lyricsFailedHint: String get() = values[56]
    val speed: String get() = values[57]
    val sleepTimer: String get() = values[58]
    val sleepOff: String get() = values[59]
    val quality: String get() = values[60]
    val qualityOriginal: String get() = values[61]
    val qualityHint128: String get() = values[62]
    val qualityHint192: String get() = values[63]
    val qualityHint320: String get() = values[64]
    val qualityHintOriginal: String get() = values[65]
    val pickQuality: String get() = values[66]
    val addedToQueue: String get() = values[67]
    val addedToPlaylist: String get() = values[68]
    val localSource: String get() = values[69]
    val downloadErrorBotCheck: String get() = values[70]
    val downloadErrorNetwork: String get() = values[71]
    val downloadErrorNotFound: String get() = values[72]
    val downloadErrorEncoding: String get() = values[73]
    val downloadErrorTls: String get() = values[74]
    val downloadErrorCookies: String get() = values[75]
    val downloadErrorOther: String get() = values[76]
    val downloadErrorStorage: String get() = values[77]
    val downloadErrorInterrupted: String get() = values[78]
    val playbackErrorBotCheck: String get() = values[79]
    val playbackErrorNetwork: String get() = values[80]
    val playbackErrorNotFound: String get() = values[81]
    val playbackErrorOther: String get() = values[82]
    val playsNext: String get() = values[83]
    val queuedForDownload: String get() = values[84]
    val libraryEmpty: String get() = values[85]
    val libraryEmptyHint: String get() = values[86]
    val searchLibrary: String get() = values[87]
    val sortRecent: String get() = values[88]
    val sortTitle: String get() = values[89]
    val sortArtist: String get() = values[90]
    val refresh: String get() = values[91]
    val playlistsEmpty: String get() = values[92]
    val playlistsEmptyHint: String get() = values[93]
    val newPlaylist: String get() = values[94]
    val playlistName: String get() = values[95]
    val create: String get() = values[96]
    val rename: String get() = values[97]
    val delete: String get() = values[98]
    val cancel: String get() = values[99]
    val save: String get() = values[100]
    val playlistEmpty: String get() = values[101]
    val playlistEmptyHint: String get() = values[102]
    val addFromLibrary: String get() = values[103]
    val removeFromPlaylist: String get() = values[104]
    val moveUp: String get() = values[105]
    val moveDown: String get() = values[106]
    val downloadPlaylist: String get() = values[107]
    val deletePlaylistConfirm: String get() = values[108]
    val downloadsEmpty: String get() = values[109]
    val downloadsEmptyHint: String get() = values[110]
    val clearFinished: String get() = values[111]
    val active: String get() = values[112]
    val finished: String get() = values[113]
    val retry: String get() = values[114]
    val stateQueued: String get() = values[115]
    val stateSearching: String get() = values[116]
    val stateDownloading: String get() = values[117]
    val stateConverting: String get() = values[118]
    val stateTagging: String get() = values[119]
    val stateDone: String get() = values[120]
    val stateFailed: String get() = values[121]
    val stateCancelled: String get() = values[122]
    val etaLeft: String get() = values[123]
    val language: String get() = values[124]
    val theme: String get() = values[125]
    val themeSystem: String get() = values[126]
    val themeLight: String get() = values[127]
    val themeDark: String get() = values[128]
    val blueAccent: String get() = values[129]
    val blueAccentHint: String get() = values[130]
    val defaultQuality: String get() = values[131]
    val ytDlp: String get() = values[132]
    val ytDlpUnknown: String get() = values[133]
    val updateYtDlp: String get() = values[134]
    val updating: String get() = values[135]
    val updated: String get() = values[136]
    val updateFailed: String get() = values[137]
    val downloadFolder: String get() = values[138]
    val downloadFolderHint: String get() = values[139]
    val about: String get() = values[140]
    val aboutBody: String get() = values[141]
    val version: String get() = values[142]
    val welcomeTitle: String get() = values[143]
    val welcomeBody: String get() = values[144]
    val welcomeSearch: String get() = values[145]
    val welcomeDownload: String get() = values[146]
    val welcomeLibrary: String get() = values[147]
    val welcomePermissions: String get() = values[148]
    val allowNotifications: String get() = values[149]
    val allowAudio: String get() = values[150]
    val start: String get() = values[151]
    val later: String get() = values[152]
    val onDisk: String get() = values[153]
    val online: String get() = values[154]
    val unknownArtist: String get() = values[155]
    val close: String get() = values[156]
    val more: String get() = values[157]
    val linkDetected: String get() = values[158]
    val unsupportedLink: String get() = values[159]
    val select: String get() = values[160]
    val done: String get() = values[161]
    val share: String get() = values[162]
    val undo: String get() = values[163]
    val buffering: String get() = values[164]
    val sleepEndOfTrack: String get() = values[165]
    val sleepMinutesLeft: String get() = values[166]
    val shuffleOn: String get() = values[167]
    val shuffleOff: String get() = values[168]
    val queueNext: String get() = values[169]
    val alreadyOnDisk: String get() = values[170]
    val estimatedSize: String get() = values[171]
    val defaultMark: String get() = values[172]
    val downloadDone: String get() = values[173]
    val permissionNeeded: String get() = values[174]
    val openSettings: String get() = values[175]
    val libraryNoPermission: String get() = values[176]
    val libraryNoPermissionHint: String get() = values[177]
    val allowAccess: String get() = values[178]
    val scanFailed: String get() = values[179]
    val scanFailedHint: String get() = values[180]
    val allInPlaylist: String get() = values[181]
    val allInPlaylistHint: String get() = values[182]
    val duplicateName: String get() = values[183]
    val playlistCreated: String get() = values[184]
    val playlistRenamed: String get() = values[185]
    val playlistDeleted: String get() = values[186]
    val removedFromPlaylist: String get() = values[187]
    val copied: String get() = values[188]
    val copyDetails: String get() = values[189]
    val showDetails: String get() = values[190]
    val hideDetails: String get() = values[191]
    val updateBlocked: String get() = values[192]
    val followers: String get() = values[193]
    val albumsCount: String get() = values[194]
    val backToCurrentLine: String get() = values[195]
    val seekBack: String get() = values[196]
    val seekForward: String get() = values[197]
    val cancelSearch: String get() = values[198]
    val sourceFilterAll: String get() = values[199]
    val partialResults: String get() = values[200]
    val stillSearching: String get() = values[201]
    val connectionTest: String get() = values[202]
    val connectionTestHint: String get() = values[203]
    val runConnectionTest: String get() = values[204]
    val testingConnection: String get() = values[205]
    val copyReport: String get() = values[206]
    val lastSearchReport: String get() = values[207]
    val shuffleAll: String get() = values[208]
    val favorites: String get() = values[209]
    val addFavorite: String get() = values[210]
    val removeFavorite: String get() = values[211]
    val recentlyPlayed: String get() = values[212]
    val mostPlayed: String get() = values[213]
    val equalizer: String get() = values[214]
    val loudness: String get() = values[215]
    val scanningLibrary: String get() = values[216]
    val foundSoFar: String get() = values[217]
    val categoryAll: String get() = values[218]
    val categorySongs: String get() = values[219]
    val lastCrashReport: String get() = values[220]
    val lastPlayReport: String get() = values[221]
    val clearReport: String get() = values[222]
    val topTracks: String get() = values[223]
    val statePaused: String get() = values[224]
    val pauseAll: String get() = values[225]
    val resumeAll: String get() = values[226]
    val cancelAll: String get() = values[227]
    val retryFailed: String get() = values[228]
    val downloadTopTracks: String get() = values[229]
    val overallProgress: String get() = values[230]
    val smartHome: String get() = values[231]
    val trendingNow: String get() = values[232]
    val newReleases: String get() = values[233]
    val dailyMix: String get() = values[234]
    val becauseYouListened: String get() = values[235]
    val startRadio: String get() = values[236]
    val similarArtists: String get() = values[237]
    val offlineMode: String get() = values[238]
    val offlineModeHint: String get() = values[239]
    val listeningStats: String get() = values[240]
    val totalPlays: String get() = values[241]
    val storage: String get() = values[242]
    val duplicateFinder: String get() = values[243]
    val noDuplicates: String get() = values[244]
    val exportPlaylist: String get() = values[245]
    val sharePlaylist: String get() = values[246]
    val groupPlayback: String get() = values[247]
    val groupDownloads: String get() = values[248]
    val groupLibrary: String get() = values[249]
    val groupAppearance: String get() = values[250]
    val groupDiagnostics: String get() = values[251]
    val diagnosticsHint: String get() = values[252]
    val noReportYet: String get() = values[253]
    val settingsHint: String get() = values[254]
}

val LocalStrings = compositionLocalOf { faStrings }

fun stringsFor(language: AppLanguage): Strings =
    if (language == AppLanguage.FA) faStrings else enStrings

private val faDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

/** Locale digits for UI stated numbers. Provider text never goes through here. */
fun Strings.n(value: Any): String {
    val raw = value.toString()
    if (!fa) return raw
    val out = StringBuilder(raw.length)
    for (c in raw) out.append(if (c in '0'..'9') faDigits[c - '0'] else c)
    return out.toString()
}

fun Strings.dur(sec: Int?): String {
    if (sec == null || sec <= 0) return "--:--"
    return n("%d:%02d".format(sec / 60, sec % 60))
}

fun Strings.ms(ms: Long): String {
    if (ms <= 0) return n("0:00")
    val total = ms / 1000
    return n("%d:%02d".format(total / 60, total % 60))
}

fun Strings.trackCount(count: Int): String =
    if (fa) "${n(count)} آهنگ" else if (count == 1) "1 track" else "$count tracks"

fun Strings.totalDuration(totalSec: Int): String {
    val minutes = (totalSec + 30) / 60
    return when {
        minutes < 60 -> if (fa) "${n(minutes)} دقیقه" else "$minutes min"
        minutes % 60 == 0 -> if (fa) "${n(minutes / 60)} ساعت" else "${minutes / 60} hr"
        else -> if (fa) "${n(minutes / 60)} ساعت و ${n(minutes % 60)} دقیقه"
        else "${minutes / 60} hr ${minutes % 60} min"
    }
}

fun Strings.qualityLabel(quality: Quality): String =
    if (quality == Quality.ORIGINAL) qualityOriginal
    else "\u2066${quality.kbps ?: 0} kbps\u2069"

/** Version strings keep Latin digits, isolated so bidi order stays put. */
fun Strings.versionText(version: String): String = "\u2066$version\u2069"

/**
 * Download failures arrive as "kind: raw provider text". Only the kind is
 * shown, mapped to a plain message. The raw text and prefix never render.
 */
/** Playback errors use the same kind prefix scheme as downloads. */
fun Strings.playbackErrorMessage(raw: String?): String {
    val kind = raw.orEmpty().substringBefore(':').trim().lowercase()
    val base = when (kind) {
        "bot_check", "cookies" -> playbackErrorBotCheck
        "network", "tls" -> playbackErrorNetwork
        "not_found" -> playbackErrorNotFound
        else -> playbackErrorOther
    }
    // Specific reason after the separator, so a failure is never a
    // generic toast with no clue. Detail is technical and stays as is.
    val detail = raw.orEmpty().substringAfter('|', "").trim().take(140)
    return if (detail.isBlank()) base else "$base ($detail)"
}

fun Strings.downloadErrorMessage(raw: String?): String {
    val kind = raw.orEmpty().substringBefore(':').trim().lowercase()
    return when (kind) {
        "bot_check" -> downloadErrorBotCheck
        "network" -> downloadErrorNetwork
        "not_found" -> downloadErrorNotFound
        "encoding" -> downloadErrorEncoding
        "tls" -> downloadErrorTls
        "cookies" -> downloadErrorCookies
        "storage" -> downloadErrorStorage
        "interrupted" -> downloadErrorInterrupted
        else -> downloadErrorOther
    }
}

fun Strings.qualityHint(quality: Quality): String = when (quality) {
    Quality.K128 -> qualityHint128
    Quality.K192 -> qualityHint192
    Quality.K320 -> qualityHint320
    Quality.ORIGINAL -> qualityHintOriginal
}

fun Strings.stateLabel(state: DownloadState): String = when (state) {
    DownloadState.QUEUED -> stateQueued
    DownloadState.SEARCHING -> stateSearching
    DownloadState.DOWNLOADING -> stateDownloading
    DownloadState.CONVERTING -> stateConverting
    DownloadState.TAGGING -> stateTagging
    DownloadState.DONE -> stateDone
    DownloadState.FAILED -> stateFailed
    DownloadState.CANCELLED -> stateCancelled
    DownloadState.PAUSED -> statePaused
}

fun Strings.sourceLabel(source: Source): String = when (source) {
    Source.SPOTIFY -> "Spotify"
    Source.DEEZER -> "Deezer"
    Source.APPLE -> "Apple Music"
    Source.SOUNDCLOUD -> "SoundCloud"
    Source.YOUTUBE -> "YouTube"
    Source.LOCAL -> localSource
}

/** Artist line for display: Persian comma join, localized unknown. */
fun Strings.artistDisplay(artists: List<String>): String {
    val names = artists.map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) &&
            !it.equals("Unknown artist", ignoreCase = true) }
    if (names.isEmpty()) return unknownArtist
    return names.joinToString(if (fa) "، " else ", ")
}

fun Strings.percentText(percent: Int): String =
    if (fa) "${n(percent)}٪" else "$percent%"

fun Strings.etaText(etaSec: Long): String {
    val minutes = etaSec / 60
    val seconds = etaSec % 60
    val amount = when {
        minutes <= 0 -> if (fa) "${n(seconds)} ثانیه" else "${seconds}s"
        seconds == 0L -> if (fa) "${n(minutes)} دقیقه" else "${minutes}m"
        else -> if (fa) "${n(minutes)} دقیقه و ${n(seconds)} ثانیه" else "${minutes}m ${seconds}s"
    }
    return "$amount $etaLeft"
}

/** Rough file size for a quality, from total duration. Null when unknown. */
fun Strings.sizeEstimate(totalSec: Int, quality: Quality): String? {
    val kbps = quality.kbps ?: return null
    if (totalSec <= 0) return null
    val mb = kbps.toDouble() * totalSec / 8.0 / 1024.0
    val text = if (mb < 1.0) {
        if (fa) "${n((mb * 1024).toInt().coerceAtLeast(1))} کیلوبایت" else "${(mb * 1024).toInt().coerceAtLeast(1)} KB"
    } else if (mb < 1024.0) {
        val rounded = if (mb < 10.0) "%.1f".format(mb) else mb.toInt().toString()
        if (fa) "${n(rounded)} مگابایت" else "$rounded MB"
    } else {
        val rounded = "%.1f".format(mb / 1024.0)
        if (fa) "${n(rounded)} گیگابایت" else "$rounded GB"
    }
    return "$estimatedSize $text"
}

/**
 * Provider subtitles arrive as "Artist · 2024", "Owner · 42" or a bare count.
 * Localize the count word and digits at render time; names pass through.
 */
fun Strings.subtitleDisplay(
    subtitle: String?,
    kind: app.unstream.android.core.CollectionInfo.Kind,
    source: Source,
): String {
    val raw = subtitle?.trim().orEmpty()
    if (raw.isEmpty() || raw.equals("Unknown", ignoreCase = true)) return ""
    if (raw.startsWith("fans:")) {
        val fans = raw.removePrefix("fans:").toLongOrNull()
        if (fans != null) return "${n(fans)} $followers"
    }
    val parts = raw.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
    val mapped = parts.mapIndexed { index, part ->
        val number = part.replace(",", "").toLongOrNull()
        when {
            number == null -> part
            parts.size == 1 -> when {
                kind == app.unstream.android.core.CollectionInfo.Kind.ARTIST &&
                    source == Source.SOUNDCLOUD -> "${n(number)} $followers"
                kind == app.unstream.android.core.CollectionInfo.Kind.ARTIST ->
                    "${n(number)} $albumsCount"
                else -> trackCount(number.toInt())
            }
            index == parts.lastIndex && number in 1000..2999 -> n(number)
            index == parts.lastIndex -> trackCount(number.toInt())
            else -> n(number)
        }
    }
    return mapped.joinToString(" · ")
}

val faStrings = Strings(true, arrayOf(
    "سونووا",
    "خانه",
    "کتابخانه",
    "پلی‌لیست‌ها",
    "دانلودها",
    "تنظیمات",
    "برگشت",
    "آهنگ، آلبوم یا لینک",
    "دانلود آهنگ،\nآلبوم و پلی‌لیست",
    "لینک Spotify، YouTube، SoundCloud، Deezer یا Apple Music رو بذار، یا همه‌ی کاتالوگ‌ها رو یکجا جستجو کن. فایل MP3 تگ‌خورده با کاور و کیفیت دلخواهت رو بگیر؛ نه اکانت می‌خواد، نه ثبت‌نام.",
    "جستجو",
    "باز کن",
    "پیست",
    "آخرین جستجوها",
    "پاک کردن آخرین جستجوها",
    "داریم می‌گردیم…",
    "داریم بازش می‌کنیم…",
    "نتایج برای",
    "آهنگ‌ها",
    "آلبوم‌ها",
    "آرتیست‌ها",
    "پلی‌لیست",
    "آلبوم",
    "آرتیست",
    "آهنگ",
    "چیزی پیدا نشد",
    "فقط اسم آرتیست رو امتحان کن، املا رو یه چک بکن، یا به‌جاش لینک آلبوم رو پیست کن.",
    "دوباره تلاش کن",
    "یه مشکلی پیش اومد",
    "به سرویس‌های موسیقی وصل نشدیم. اینترنت یا VPN رو یه چک بکن و دوباره امتحان کن.",
    "دانلود",
    "دانلود همه",
    "دانلود انتخاب‌شده",
    "انتخاب همه",
    "لغو انتخاب",
    "پخش همه",
    "پخش تصادفی",
    "پخش",
    "نگه دار",
    "آهنگ بعدی",
    "آهنگ قبلی",
    "تکرار خاموش",
    "تکرار همه",
    "تکرار همین آهنگ",
    "صف پخش",
    "بعدی‌ها",
    "الان داره پخش میشه",
    "بعد از این آهنگ چیزی نیست",
    "پخش بعد از این",
    "اضافه به صف پخش",
    "اضافه به پلی‌لیست",
    "برداشتن از صف پخش",
    "متن آهنگ",
    "متن این آهنگ پیدا نشد",
    "یا هنوز متنش ثبت نشده، یا اسم آهنگ جور دیگه‌ای نوشته شده.",
    "الان نشد متن رو بگیریم",
    "سرویس متن آهنگ جواب نداد. چند لحظه دیگه دوباره امتحان کن.",
    "سرعت پخش",
    "قطع خودکار",
    "خاموش",
    "کیفیت",
    "کیفیت اصلی",
    "کم‌حجم‌ترین حالت. برای پادکست یا گوشی‌ای که جاش پره کافیه.",
    "پیش‌فرض. کیفیت خوب با تقریبا نصف حجم ۳۲۰.",
    "بهترین حالتی که MP3 داره. همه‌جا هم پخش میشه.",
    "بدون انکود دوباره، همون m4a یا opus خود آپلود. بهترین صدا، بیشترین حجم.",
    "با چه کیفیتی دانلود بشه؟",
    "به صف پخش اضافه شد",
    "به پلی‌لیست اضافه شد",
    "محلی",
    "یوتیوب نذاشت دانلود کنیم. یه کم بعد دوباره امتحان کن، یا کیفیت رو عوض کن.",
    "اینترنت قطع شد یا سرویس جواب نداد. اتصالت رو چک کن و دوباره امتحان کن.",
    "این آهنگ پیدا نشد. شاید حذف شده یا خصوصیه.",
    "تبدیل فایل نشد. یه کیفیت دیگه رو امتحان کن.",
    "اتصال امن به سرویس برقرار نشد. اینترنت یا VPN رو چک کن و دوباره امتحان کن.",
    "سرویس اجازه دانلود نداد. یه کم بعد دوباره امتحان کن.",
    "دانلود نشد. دوباره امتحان کن، اگه بازم نشد کیفیت رو عوض کن.",
    "حافظه گوشی جا نداره. یه کم جا خالی کن و دوباره امتحان کن.",
    "دانلود وسط راه قطع شد. دوباره امتحان کن تا از اول شروع بشه.",
    "یوتیوب نذاشت پخش کنیم. یه کم بعد دوباره امتحان کن.",
    "پخش قطع شد. اینترنت رو چک کن و دوباره امتحان کن.",
    "این آهنگ پیدا نشد و پخش نشد.",
    "این آهنگ پخش نشد. دوباره امتحان کن.",
    "بعد از این پخش میشه",
    "رفت تو صف دانلود",
    "هنوز آهنگی نیست",
    "آهنگ‌های روی گوشی و دانلودهای برنامه اینجا جمع میشن. اگه چیزی نیست، اجازه دسترسی رو بده یا از خونه یه آهنگ دانلود کن.",
    "توی کتابخانه‌ات جستجو کن…",
    "تازه‌ترین",
    "عنوان",
    "آرتیست",
    "دوباره اسکن کن",
    "هنوز پلی‌لیستی نداری",
    "همین‌جا یکی بساز، یا از روی هر آهنگی که می‌بینی به پلی‌لیست اضافه‌اش کن.",
    "پلی‌لیست جدید",
    "اسم پلی‌لیست",
    "بساز",
    "تغییر اسم",
    "حذف",
    "لغو",
    "ذخیره",
    "این پلی‌لیست خالیه",
    "از کتابخانه‌ات آهنگ اضافه کن، یا روی هر آهنگی نگه دار و بفرستش اینجا.",
    "اضافه از کتابخانه",
    "برداشتن از پلی‌لیست",
    "ببر بالا",
    "ببر پایین",
    "دانلود پلی‌لیست",
    "حذف بشه؟ آهنگ‌هاش توی کتابخانه می‌مونن.",
    "دانلود فعالی نیست",
    "هرچی دانلود کنی اینجا می‌بینیش، با وضعیت و پیشرفتش.",
    "پاک کردن تموم‌شده‌ها",
    "در حال انجام",
    "تموم‌شده‌ها",
    "تلاش دوباره",
    "تو صف",
    "دنبالش می‌گردیم…",
    "داره دانلود میشه",
    "داره تبدیل میشه…",
    "داره تگ می‌خوره…",
    "تموم شد",
    "ناموفق",
    "لغو شد",
    "مونده",
    "زبان",
    "تم",
    "مثل سیستم",
    "روشن",
    "تیره",
    "رنگ آبی",
    "رنگ اصلی برنامه به‌جای سبز لایمویی، آبی میشه.",
    "کیفیت پیش‌فرض دانلود",
    "yt-dlp",
    "نسخه‌اش معلوم نیست",
    "yt-dlp رو به‌روز کن",
    "داره به‌روز میشه…",
    "به‌روز شد",
    "به‌روزرسانی نشد، بعدا دوباره امتحان کن",
    "پوشه دانلودها",
    "فایل‌ها میرن توی \u2066Music/Unstream\u2069 تا بقیه‌ی برنامه‌های پخش هم پیداشون کنن.",
    "درباره سونووا",
    "سونووا ساخته‌ی مهدی رجبیه. \u2066LOOMDEV by Mehdi Rajabi\u2069. بر پایه‌ی \u2066Unstream\u2069 از \u2066Amirali Beigi\u2069، نسخه‌ی غیررسمی اندروید با مجوز \u2066MIT\u2069. سورس: \u2066github.com/sudoRmMyLife/sonova\u2069. بدون اکانت، بدون ثبت‌نام، مستقیم از کاتالوگ‌ها.",
    "نسخه",
    "خوش اومدی به سونووا",
    "لینک یه آهنگ، آلبوم یا پلی‌لیست رو پیست کن، یا اسمش رو جستجو کن. پخشش کن، یا با کیفیتی که دوست داری دانلودش کن.",
    "جستجو یا پیست لینک از Spotify و بقیه",
    "دانلود MP3 تگ‌خورده با کاور",
    "کتابخانه و پلی‌لیست روی خود گوشی",
    "اعلان برای اینه که از تموم شدن دانلودها باخبر بشی. دسترسی به آهنگ‌ها هم برای پیدا کردن فایل‌های روی گوشیه. هیچ‌کدوم رو هم ندی، برنامه کار می‌کنه.",
    "اجازه اعلان",
    "اجازه دسترسی به آهنگ‌ها",
    "شروع کن",
    "بعدا",
    "روی گوشی",
    "آنلاین",
    "آرتیست نامشخص",
    "بستن",
    "بیشتر",
    "لینک پیدا شد، در حال باز کردن…",
    "این لینک پشتیبانی نمیشه. لینک Spotify، Deezer، Apple Music، YouTube یا SoundCloud بذار، یا اسمش رو جستجو کن.",
    "انتخاب",
    "تمومه",
    "اشتراک‌گذاری",
    "برگردون",
    "دنبال استریم می‌گردیم…",
    "آخر همین آهنگ",
    "دقیقه مونده",
    "پخش تصادفی روشن شد",
    "پخش تصادفی خاموش شد",
    "بعدی",
    "روی گوشی هست",
    "حجم تقریبی",
    "پیش‌فرض",
    "دانلود تموم شد",
    "برای دانلود روی این گوشی، اجازه دسترسی به فایل‌ها لازمه.",
    "تنظیمات برنامه",
    "به آهنگ‌های گوشی دسترسی نداریم",
    "اجازه بده تا آهنگ‌هایی که روی گوشی‌ان رو اینجا نشونت بدیم. بدون اجازه فقط دانلودهای خود برنامه دیده میشن.",
    "اجازه بده",
    "اسکن کتابخانه نشد",
    "یه مشکلی پیش اومد و آهنگ‌ها خونده نشدن. دوباره امتحان کن.",
    "همه‌شون توی پلی‌لیستن",
    "هرچی توی کتابخانه‌ست از قبل توی این پلی‌لیست هست.",
    "یه پلی‌لیست دیگه همین اسم رو داره",
    "پلی‌لیست ساخته شد",
    "اسمش عوض شد",
    "پلی‌لیست حذف شد",
    "از پلی‌لیست برداشته شد",
    "کپی شد",
    "متن خطا رو کپی کن",
    "چی شده؟",
    "بستن",
    "وقتی دانلود یا پخش در جریانه نمیشه آپدیت کرد. اول اونا رو تموم کن.",
    "دنبال‌کننده",
    "آلبوم",
    "برگرد به خط فعلی",
    "ده ثانیه عقب",
    "ده ثانیه جلو",
    "لغو جستجو",
    "همه",
    "بعضی سرویس‌ها جواب ندادن، اینا نتیجه‌های بقیه‌ست:",
    "بقیه‌ی سرویس‌ها هنوز دارن می‌گردن…",
    "تست اتصال",
    "اگه جستجو کار نمی‌کنه اینو بزن تا معلوم بشه هر سرویس دقیق چه خطایی میده. نتیجه رو می‌تونی کپی کنی و بفرستی.",
    "تست رو اجرا کن",
    "داریم تست می‌کنیم…",
    "گزارش رو کپی کن",
    "گزارش آخرین جستجو",
    "پخش تصادفی همه آهنگ‌ها",
    "علاقه‌مندی‌ها",
    "اضافه به علاقه‌مندی‌ها",
    "برداشتن از علاقه‌مندی‌ها",
    "تازه پخش شده",
    "پربازدیدترین‌های تو",
    "اکولایزر",
    "یکدست کردن صدا",
    "داریم آهنگ‌های گوشی رو می‌گردیم…",
    "تا حالا پیدا شده",
    "همه",
    "آهنگ‌ها",
    "گزارش آخرین کرش",
    "گزارش آخرین پخش",
    "پاک کردن گزارش",
    "بهترین آهنگ‌ها",
    "متوقف شده",
    "توقف همه",
    "ادامه همه",
    "لغو همه",
    "تلاش دوباره ناموفق‌ها",
    "دانلود بهترین آهنگ‌ها",
    "پیشرفت کلی",
    "برای تو",
    "الان ترنده",
    "تازه‌ها",
    "میکس روزانه تو",
    "چون اینا رو گوش دادی",
    "رادیو از این آهنگ",
    "آرتیست‌های مشابه",
    "حالت آفلاین",
    "فقط آهنگ‌های روی گوشی پخش می‌شن، جستجو و دانلود خاموشه.",
    "آمار گوش دادن تو",
    "بار پخش شده",
    "فضای ذخیره‌سازی",
    "پیدا کردن آهنگ‌های تکراری",
    "تکراری پیدا نشد، کتابخونه‌ت تمیزه.",
    "خروجی پلی‌لیست",
    "اشتراک پلی‌لیست",
    "پخش",
    "دانلودها",
    "کتابخونه",
    "ظاهر",
    "عیب‌یابی",
    "اگه جستجو یا پخش خراب شد، گزارشش اینجاست. کپی کن و بفرست.",
    "هنوز گزارشی نیست. یه آهنگ پخش کن یا جستجو کن، بعد برگرد اینجا.",
    "پخش، دانلود، ظاهر و عیب‌یابی",
))

val enStrings = Strings(false, arrayOf(
    "Sonova",
    "Home",
    "Library",
    "Playlists",
    "Downloads",
    "Settings",
    "Back",
    "Track, album or link",
    "Download music,\nalbums and playlists",
    "Paste a Spotify, YouTube, SoundCloud, Deezer or Apple Music link, or search every catalog at once. Get tagged MP3 files with cover art at the quality you pick. No account, no sign-up.",
    "Search",
    "Open",
    "Paste",
    "Recent searches",
    "Clear recent searches",
    "Searching…",
    "Opening…",
    "Results for",
    "Tracks",
    "Albums",
    "Artists",
    "Playlist",
    "Album",
    "Artist",
    "Track",
    "Nothing found",
    "Try just the artist name, check the spelling, or paste the album link instead.",
    "Try again",
    "Something went wrong",
    "Could not reach the music services. Check your connection or VPN and try again.",
    "Download",
    "Download all",
    "Download selected",
    "Select all",
    "Clear selection",
    "Play all",
    "Shuffle",
    "Play",
    "Pause",
    "Next track",
    "Previous track",
    "Repeat off",
    "Repeat all",
    "Repeat this song",
    "Queue",
    "Up next",
    "Now playing",
    "Nothing after this song",
    "Play next",
    "Add to queue",
    "Add to playlist",
    "Remove from queue",
    "Lyrics",
    "No lyrics for this one",
    "Either the catalogs do not carry it yet, or the track is filed under a different name.",
    "Could not reach the lyrics sources",
    "They may be busy, or blocked from here. Give it a moment and try again.",
    "Playback speed",
    "Sleep timer",
    "Off",
    "Quality",
    "Original",
    "Smallest files. Fine for podcasts, or a phone that is out of room.",
    "The default. Good quality at roughly half the size of 320.",
    "The best MP3 can do, and it plays everywhere.",
    "No re-encode, the upload's own m4a or opus. Best sound, largest files.",
    "Download at which quality?",
    "Added to the queue",
    "Added to the playlist",
    "Local",
    "YouTube blocked this download. Try again in a bit, or pick another quality.",
    "The connection dropped or the service did not answer. Check your connection and try again.",
    "This track was not found. It may have been removed, or it is private.",
    "Converting the file failed. Try another quality.",
    "A secure connection to the service failed. Check your connection or VPN and try again.",
    "The service refused this download. Try again in a bit.",
    "The download failed. Try again, and if it keeps failing, pick another quality.",
    "Your phone is out of free space. Free some up and try again.",
    "The download was interrupted. Retry to start it again.",
    "YouTube blocked playback. Try again in a bit.",
    "Playback stopped. Check your connection and try again.",
    "This track was not found, so it could not play.",
    "This track could not play. Try again.",
    "Plays next",
    "Added to the download queue",
    "No music yet",
    "Songs on this phone and downloads from the app collect here. If it is empty, allow access or download something from Home.",
    "Search your library…",
    "Newest",
    "Title",
    "Artist",
    "Rescan",
    "No playlists yet",
    "Make one here, or long-press any track and add it to a playlist.",
    "New playlist",
    "Playlist name",
    "Create",
    "Rename",
    "Delete",
    "Cancel",
    "Save",
    "This playlist is empty",
    "Add songs from your library, or long-press any track and send it here.",
    "Add from library",
    "Remove from playlist",
    "Move up",
    "Move down",
    "Download playlist",
    "Delete it? The songs stay in your library.",
    "No active downloads",
    "Everything you download shows up here, with its state and progress.",
    "Clear finished",
    "Running",
    "Finished",
    "Retry",
    "Queued",
    "Searching…",
    "Downloading",
    "Converting…",
    "Tagging…",
    "Done",
    "Failed",
    "Cancelled",
    "left",
    "Language",
    "Theme",
    "Match the system",
    "Light",
    "Dark",
    "Blue accent",
    "Blue instead of the lime green",
    "Default download quality",
    "yt-dlp",
    "Version unknown",
    "Update yt-dlp",
    "Updating…",
    "Updated",
    "Update failed, try again later",
    "Downloads folder",
    "Files land in Music/Unstream so other players find them too.",
    "About Sonova",
    "Sonova by Mehdi Rajabi. LOOMDEV by Mehdi Rajabi. Based on Unstream by Amirali Beigi (github.com/amiralibg/unstream), unofficial Android build, MIT licensed. Source: github.com/sudoRmMyLife/sonova. No account, no sign-up, straight from the catalogs.",
    "Version",
    "Welcome to Sonova",
    "Paste a link to a track, album or playlist, or search by name. Play it, or download it at the quality you like.",
    "Search, or paste a Spotify link and friends",
    "Tagged MP3 downloads with cover art",
    "Library and playlists on the phone itself",
    "Two permissions help: notifications for downloads and playback, and audio access to find songs already on the phone. The app still works without them.",
    "Allow notifications",
    "Allow audio access",
    "Start",
    "Later",
    "On this phone",
    "Online",
    "Unknown artist",
    "Close",
    "More",
    "Link detected, opening…",
    "That link is not supported. Paste a Spotify, Deezer, Apple Music, YouTube or SoundCloud link, or search for the name instead.",
    "Select",
    "Done",
    "Share",
    "Undo",
    "Finding a stream…",
    "End of this track",
    "min left",
    "Shuffle on",
    "Shuffle off",
    "Next",
    "Already on this phone",
    "About",
    "Default",
    "Download finished",
    "Downloading on this phone needs storage permission first.",
    "App settings",
    "No access to songs on this phone",
    "Allow access so songs already on the phone show up here. Without it, only downloads from this app are listed.",
    "Allow access",
    "Library scan failed",
    "Something went wrong reading your songs. Try again.",
    "Everything is already in here",
    "Every library track is already in this playlist.",
    "Another playlist already has this name",
    "Playlist created",
    "Renamed",
    "Playlist deleted",
    "Removed from the playlist",
    "Copied",
    "Copy details",
    "Details",
    "Hide details",
    "Cannot update while a download is running. Let it finish first.",
    "followers",
    "albums",
    "Back to current line",
    "Back 10 seconds",
    "Forward 10 seconds",
    "Cancel search",
    "All",
    "Some services did not answer. Showing results from the rest:",
    "Still checking the other services…",
    "Connection test",
    "If search is not working, run this to see the exact error from each service. You can copy the report and send it.",
    "Run connection test",
    "Testing…",
    "Copy report",
    "Last search report",
    "Shuffle all songs",
    "Favorites",
    "Add to favorites",
    "Remove from favorites",
    "Recently played",
    "Most played",
    "Equalizer",
    "Loudness balance",
    "Scanning songs on this phone…",
    "found so far",
    "All",
    "Songs",
    "Last crash report",
    "Last play report",
    "Clear report",
    "Top tracks",
    "Paused",
    "Pause all",
    "Resume all",
    "Cancel all",
    "Retry failed",
    "Download top tracks",
    "Overall progress",
    "For you",
    "Trending now",
    "New releases",
    "Your daily mix",
    "Because you listened",
    "Start radio",
    "Similar artists",
    "Offline mode",
    "Only songs on this phone play. Search and downloads are off.",
    "Your listening",
    "plays",
    "Storage",
    "Find duplicates",
    "No duplicates. Your library is clean.",
    "Export playlist",
    "Share playlist",
    "Playback",
    "Downloads",
    "Library",
    "Appearance",
    "Diagnostics",
    "If search or playback breaks, the exact report lives here. Copy it and send it.",
    "No report yet. Play a track or run a search, then come back here.",
    "Playback, downloads, appearance and diagnostics",
))
