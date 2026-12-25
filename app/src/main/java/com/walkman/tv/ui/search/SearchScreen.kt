package com.walkman.tv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.tv.material3.Icon
import com.walkman.tv.data.model.SearchAlbum
import com.walkman.tv.data.model.SearchArtist
import com.walkman.tv.data.model.SearchKind
import com.walkman.tv.data.model.SearchMv
import com.walkman.tv.data.model.SearchUser
import com.walkman.tv.data.model.SonglistInfo
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import com.walkman.tv.di.getLanIp
import com.walkman.tv.ui.appContainer
import com.walkman.tv.ui.components.EmptyHint
import com.walkman.tv.ui.components.LoadingState
import com.walkman.tv.ui.components.MediaCard
import com.walkman.tv.ui.components.QrDialog
import com.walkman.tv.ui.components.TrackList
import com.walkman.tv.ui.components.TvPill
import com.walkman.tv.ui.playList
import com.walkman.tv.ui.theme.AppColors
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String? = null,
    onInitialQueryConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<SourceID?>(SourceID.KW) }
    var kind by remember { mutableStateOf(SearchKind.Song) }
    var skipFilterSearch by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var songlists by remember { mutableStateOf<List<SonglistInfo>>(emptyList()) }
    var albums by remember { mutableStateOf<List<SearchAlbum>>(emptyList()) }
    var artists by remember { mutableStateOf<List<SearchArtist>>(emptyList()) }
    var mvs by remember { mutableStateOf<List<SearchMv>>(emptyList()) }
    var users by remember { mutableStateOf<List<SearchUser>>(emptyList()) }
    var resultTotal by remember { mutableIntStateOf(0) }
    var resultPage by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var searchGen by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var detailTitle by remember { mutableStateOf<String?>(null) }
    var detailSubtitle by remember { mutableStateOf<String?>(null) }
    var detailTracks by remember { mutableStateOf<List<Track>?>(null) }
    var detailLists by remember { mutableStateOf<List<SonglistInfo>?>(null) }
    var opening by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var hotColumns by remember { mutableStateOf<List<com.walkman.tv.source.catalog.HotSearchColumn>>(emptyList()) }
    // 播放页点歌手名进来时，结果出来后把焦点放到歌曲列表第一条，避免停在键盘 A 上。
    var focusFirstResult by remember { mutableStateOf(false) }
    val keypadAutoFocus = remember { initialQuery.isNullOrBlank() }
    var keypadFocusTick by remember { mutableStateOf(0) }

    // Load hot-search words once when the screen first appears (before any search).
    LaunchedEffect(Unit) {
        hotColumns = runCatching { appContainer.hotSearch.fetchAll() }.getOrDefault(emptyList())
    }

    fun clearResults() {
        tracks = emptyList()
        songlists = emptyList()
        albums = emptyList()
        artists = emptyList()
        mvs = emptyList()
        users = emptyList()
        resultTotal = 0
        resultPage = 1
        hasMore = false
    }

    fun runSearch(keyword: String = query, source: SourceID? = filter, searchKind: SearchKind = kind) {
        val q = keyword.trim()
        if (q.isBlank()) return
        if (query != q) query = q
        val gen = searchGen + 1
        searchGen = gen
        scope.launch {
            loading = true
            searched = true
            clearResults()
            // Record into history before kicking off the request so it shows up on the next
            // empty-query render even if the result list ends up empty.
            appContainer.searchHistoryStore.record(q)
            val search = appContainer.typedSearch
            fun applyMeta(total: Int, more: Boolean) {
                if (gen != searchGen) return
                resultTotal = total
                resultPage = 1
                hasMore = more
            }
            runCatching {
                when (searchKind) {
                    SearchKind.Song -> search.songs(source, q, 1).also {
                        if (gen == searchGen) tracks = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.Lyric -> search.lyrics(source, q, 1).also {
                        if (gen == searchGen) tracks = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.Playlist -> search.playlists(source, q, 1).also {
                        if (gen == searchGen) songlists = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.Album -> search.albums(source, q, 1).also {
                        if (gen == searchGen) albums = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.Artist -> search.artists(source, q, 1).also {
                        if (gen == searchGen) artists = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.Mv -> search.mvs(source, q, 1).also {
                        if (gen == searchGen) mvs = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                    SearchKind.User -> search.users(source, q, 1).also {
                        if (gen == searchGen) users = it.items
                        applyMeta(it.total, it.hasMore)
                    }
                }
            }.onFailure {
                if (gen == searchGen) clearResults()
            }
            if (gen == searchGen) loading = false
        }
    }

    fun loadMore() {
        if (!hasMore || loading || loadingMore || !searched) return
        val q = query.trim()
        if (q.isBlank()) return
        val gen = searchGen
        val next = resultPage + 1
        val source = filter
        val searchKind = kind
        loadingMore = true
        scope.launch {
            val search = appContainer.typedSearch
            fun applyMore(more: Boolean, total: Int, added: Int) {
                if (gen != searchGen) return
                hasMore = more && added > 0
                if (total > resultTotal) resultTotal = total
            }
            runCatching {
                when (searchKind) {
                    SearchKind.Song -> search.songs(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = tracks.map { it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.id) }
                            tracks = tracks + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.Lyric -> search.lyrics(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = tracks.map { it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.id) }
                            tracks = tracks + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.Playlist -> search.playlists(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = songlists.map { it.source.key + it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.source.key + it.id) }
                            songlists = songlists + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.Album -> search.albums(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = albums.map { it.source.key + it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.source.key + it.id) }
                            albums = albums + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.Artist -> search.artists(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = artists.map { it.source.key + it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.source.key + it.id) }
                            artists = artists + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.Mv -> search.mvs(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = mvs.map { it.source.key + it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.source.key + it.id) }
                            mvs = mvs + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                    SearchKind.User -> search.users(source, q, next).also { slice ->
                        if (gen == searchGen) {
                            val seen = users.map { it.source.key + it.id }.toHashSet()
                            val extra = slice.items.filter { seen.add(it.source.key + it.id) }
                            users = users + extra
                            applyMore(slice.hasMore, slice.total, extra.size)
                        }
                    }
                }
            }.onSuccess {
                if (gen != searchGen) return@onSuccess
                resultPage = next
            }
            if (gen == searchGen) loadingMore = false
        }
    }

    fun openSonglist(info: SonglistInfo) {
        scope.launch {
            opening = true
            val svc = appContainer.songlists.serviceFor(info.source)
            val detail = runCatching { svc?.fetchDetail(info) }.getOrNull()
            val ts = detail?.tracks.orEmpty()
            opening = false
            if (ts.isNotEmpty()) {
                playList(ts, 0)
                onOpenPlayer()
            } else {
                android.widget.Toast.makeText(context, "这个歌单暂时打不开", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Re-run search when the platform or result type changes (only after the first search).
    LaunchedEffect(filter, kind) {
        if (skipFilterSearch) {
            skipFilterSearch = false
            return@LaunchedEffect
        }
        if (searched) runSearch()
    }

    // Phone-to-TV: incoming search keywords from the QR-served form.
    LaunchedEffect(Unit) {
        appContainer.events.qrSearchKeyword.collect { k ->
            showQr = false
            runSearch(k)
        }
    }

    // 播放页点歌手名：带着歌手名进入搜索页并立刻出结果。
    LaunchedEffect(initialQuery) {
        val q = initialQuery?.trim().orEmpty()
        if (q.isNotEmpty()) {
            focusFirstResult = true
            if (filter != SourceID.KW || kind != SearchKind.Song) skipFilterSearch = true
            kind = SearchKind.Song
            filter = SourceID.KW
            runSearch(q, SourceID.KW, SearchKind.Song)
            onInitialQueryConsumed()
        }
    }

    Row(modifier = modifier.fillMaxSize().padding(top = 8.dp)) {
        // LEFT: search input + virtual keypad
        Column(modifier = Modifier.width(360.dp).fillMaxHeight().padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) { SearchInputBox(query) }
                Spacer(Modifier.width(8.dp))
                TvPill(
                    onClick = { showQr = true },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = "扫码搜索", modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.padding(top = 12.dp))
            com.walkman.tv.ui.components.TvKeypad(
                onAppend = { ch -> query += ch },
                onBackspace = { if (query.isNotEmpty()) query = query.dropLast(1) },
                onClear = { query = "" },
                onConfirm = { runSearch() },
                confirmLabel = "搜索",
                // 歌手名跳转时先别抢焦点，等结果出来再落到歌曲列表。
                autoFocus = keypadAutoFocus,
                focusTick = keypadFocusTick,
            )
        }

        // RIGHT: platform chips + results
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            PlatformChipRow(filter, onSelect = { filter = it })
            if (searched) {
                Spacer(Modifier.padding(top = 8.dp))
                SearchKindRow(kind, onSelect = { kind = it })
            }
            Spacer(Modifier.padding(top = 8.dp))
            ResultsPane(
                loading = loading || opening,
                searched = searched,
                kind = kind,
                supported = appContainer.typedSearch.supports(filter, kind),
                resultTotal = resultTotal,
                tracks = tracks,
                songlists = songlists,
                albums = albums,
                artists = artists,
                mvs = mvs,
                users = users,
                hotColumns = hotColumns,
                focusFirstResult = focusFirstResult,
                onFirstResultFocused = { focusFirstResult = false },
                onNoResultFocus = {
                    focusFirstResult = false
                    keypadFocusTick++
                },
                onLoadMore = { loadMore() },
                onOpenPlayer = onOpenPlayer,
                onPickHistory = { kw ->
                    query = kw
                    runSearch()
                },
                onPickHot = { kw ->
                    query = kw
                    runSearch()
                },
                onPickSonglist = { openSonglist(it) },
                onPickAlbum = { album ->
                    scope.launch {
                        opening = true
                        val ts = appContainer.typedSearch.albumTracks(album)
                        opening = false
                        if (ts.isEmpty()) {
                            android.widget.Toast.makeText(context, "这张专辑暂时打不开", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            detailTitle = album.name
                            detailSubtitle = album.artist
                            detailTracks = ts
                        }
                    }
                },
                onPickArtist = { artist ->
                    scope.launch {
                        opening = true
                        val ts = appContainer.typedSearch.artistTracks(artist)
                        opening = false
                        if (ts.isEmpty()) {
                            android.widget.Toast.makeText(context, "这位歌手暂时没有歌曲", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            detailTitle = artist.name
                            detailSubtitle = artist.songCount?.let { "$it 首" }
                            detailTracks = ts
                        }
                    }
                },
                onPickMv = { mv ->
                    scope.launch {
                        opening = true
                        val track = appContainer.typedSearch.mvTrack(mv)
                        val info = runCatching { appContainer.mvResolver.getMvUrl(track) }.getOrNull()
                        opening = false
                        if (info?.bestUrl() != null) {
                            appContainer.playbackController.playMv(info)
                            onOpenPlayer()
                        } else {
                            android.widget.Toast.makeText(context, "暂无可用视频", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onPickUser = { user ->
                    scope.launch {
                        opening = true
                        val lists = appContainer.typedSearch.userPlaylists(user)
                        opening = false
                        if (lists.isEmpty()) {
                            android.widget.Toast.makeText(context, "这个用户没有公开歌单", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            detailTitle = user.name
                            detailSubtitle = "公开歌单"
                            detailLists = lists
                        }
                    }
                },
            )
        }
    }

    detailTracks?.let { ts ->
        com.walkman.tv.ui.components.TracksDetailOverlay(
            title = detailTitle ?: "",
            subtitle = detailSubtitle,
            tracks = ts,
            onBack = { detailTracks = null },
            onOpenPlayer = onOpenPlayer,
        )
    }
    detailLists?.let { lists ->
        UserPlaylistOverlay(
            title = detailTitle ?: "",
            lists = lists,
            onBack = { detailLists = null },
            onPick = { openSonglist(it) },
        )
    }

    if (showQr) {
        val ip = remember { getLanIp() }
        val port = appContainer.localServer?.boundPort
        if (ip != null && port != null) {
            QrDialog(
                url = "http://$ip:$port/search",
                title = "扫码搜索",
                subtitle = "手机扫码、电脑直接打开地址都可以，输入关键词后会自动回到电视搜索",
                onDismiss = { showQr = false },
            )
        } else {
            QrUnavailableDialog(onDismiss = { showQr = false })
        }
    }
}

@Composable
private fun QrUnavailableDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("无法启动扫码") },
        text = { Text("请确认电视已连接 Wi-Fi 且本地服务已启动后再试。") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("好", color = AppColors.AccentGreen)
            }
        },
        containerColor = AppColors.BgPanel,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextSecondary,
    )
}

// MARK: - Left panel ---------------------------------------------------------------------------

@Composable
private fun SearchInputBox(query: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.BgPanel)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(
            text = query.ifEmpty { "输入关键词" },
            color = if (query.isEmpty()) AppColors.TextMuted else AppColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// MARK: - Right panel --------------------------------------------------------------------------

// Migu intentionally absent — see SearchCatalog.Catalogs.services for the reason. Boards /
// songlists still surface it; only the search path is opted out.
private val PLATFORMS_LABELS: List<Pair<SourceID?, String>> = listOf(
    null to "全部",
    SourceID.KW to "酷我",
    SourceID.KG to "酷狗",
    SourceID.TX to "QQ音乐",
    SourceID.WY to "网易云",
)

@Composable
private fun PlatformChipRow(filter: SourceID?, onSelect: (SourceID?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PLATFORMS_LABELS.forEach { (src, label) ->
            TvPill(
                onClick = { onSelect(src) },
                selected = filter == src,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(label, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SearchKindRow(kind: SearchKind, onSelect: (SearchKind) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(SearchKind.entries) { _, item ->
            TvPill(
                onClick = { onSelect(item) },
                selected = kind == item,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(item.label, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ResultsPane(
    loading: Boolean,
    searched: Boolean,
    kind: SearchKind,
    supported: Boolean,
    resultTotal: Int,
    tracks: List<Track>,
    songlists: List<SonglistInfo>,
    albums: List<SearchAlbum>,
    artists: List<SearchArtist>,
    mvs: List<SearchMv>,
    users: List<SearchUser>,
    hotColumns: List<com.walkman.tv.source.catalog.HotSearchColumn>,
    focusFirstResult: Boolean = false,
    onFirstResultFocused: () -> Unit = {},
    onNoResultFocus: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onOpenPlayer: () -> Unit,
    onPickSonglist: (SonglistInfo) -> Unit,
    onPickAlbum: (SearchAlbum) -> Unit,
    onPickArtist: (SearchArtist) -> Unit,
    onPickMv: (SearchMv) -> Unit,
    onPickUser: (SearchUser) -> Unit,
    onPickHistory: (String) -> Unit = {},
    onPickHot: (String) -> Unit = {},
) {
    val history by appContainer.searchHistoryStore.items.collectAsState()
    val firstCardFocus = remember { FocusRequester() }
    val resultCount = when (kind) {
        SearchKind.Song, SearchKind.Lyric -> tracks.size
        SearchKind.Playlist -> songlists.size
        SearchKind.Album -> albums.size
        SearchKind.Artist -> artists.size
        SearchKind.Mv -> mvs.size
        SearchKind.User -> users.size
    }
    LaunchedEffect(focusFirstResult, loading, searched, kind, resultCount) {
        if (!focusFirstResult || loading || !searched) return@LaunchedEffect
        if (kind == SearchKind.Song || kind == SearchKind.Lyric) {
            if (tracks.isEmpty()) onNoResultFocus()
            return@LaunchedEffect
        }
        if (resultCount == 0) {
            onNoResultFocus()
            return@LaunchedEffect
        }
        repeat(8) {
            kotlinx.coroutines.delay(if (it == 0) 80 else 50)
            if (runCatching { firstCardFocus.requestFocus() }.isSuccess) {
                onFirstResultFocused()
                return@LaunchedEffect
            }
        }
    }
    when {
        loading -> LoadingState(Modifier.fillMaxSize())
        !searched -> {
            Column(modifier = Modifier.fillMaxSize().padding(top = 4.dp)) {
                if (history.isNotEmpty()) {
                    SearchHistoryPane(history = history, onPick = onPickHistory)
                    Spacer(Modifier.padding(top = 10.dp))
                }
                if (hotColumns.any { it.words.isNotEmpty() }) {
                    HotSearchGrid(columns = hotColumns, onPick = onPickHot)
                } else if (history.isEmpty()) {
                    EmptyHint("输入关键词开始搜索", Modifier.fillMaxSize())
                }
            }
        }
        !supported -> EmptyHint("当前平台没有${kind.label}搜索", Modifier.fillMaxSize())
        resultCount == 0 -> EmptyHint("没有找到${kind.label}", Modifier.fillMaxSize())
        kind == SearchKind.Song || kind == SearchKind.Lyric -> Column(modifier = Modifier.fillMaxSize()) {
            SectionHeader(resultTitle(kind, tracks.size, resultTotal))
            val nowId = appContainer.playbackController.state.collectAsState().value.currentTrack?.id
            TrackList(
                tracks = tracks,
                modifier = Modifier.fillMaxWidth().weight(1f),
                nowPlayingId = nowId,
                initialFocus = focusFirstResult,
                onInitialFocus = onFirstResultFocused,
                onReachEnd = onLoadMore,
                onPlay = { idx -> playList(tracks, idx); onOpenPlayer() },
            )
        }
        else -> Column(modifier = Modifier.fillMaxSize()) {
            SectionHeader(resultTitle(kind, resultCount, resultTotal))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                when (kind) {
                    SearchKind.Playlist -> gridItemsIndexed(songlists, key = { _, sl -> sl.source.key + sl.id }) { index, sl ->
                        ResultCard(
                            title = sl.name,
                            picURL = sl.picURL,
                            subtitle = listOfNotNull(sl.author.ifBlank { null }, sl.trackCount?.let { "${it}首" }).joinToString(" · "),
                            focus = index == 0,
                            firstFocus = firstCardFocus,
                            last = index == songlists.lastIndex,
                            onReachEnd = onLoadMore,
                            onClick = { onPickSonglist(sl) },
                        )
                    }
                    SearchKind.Album -> gridItemsIndexed(albums, key = { _, al -> al.source.key + al.id }) { index, al ->
                        ResultCard(
                            title = al.name,
                            picURL = al.picURL,
                            subtitle = listOfNotNull(al.artist.ifBlank { null }, al.songCount?.let { "${it}首" }).joinToString(" · "),
                            focus = index == 0,
                            firstFocus = firstCardFocus,
                            last = index == albums.lastIndex,
                            onReachEnd = onLoadMore,
                            onClick = { onPickAlbum(al) },
                        )
                    }
                    SearchKind.Artist -> gridItemsIndexed(artists, key = { _, ar -> ar.source.key + ar.id }) { index, ar ->
                        ResultCard(
                            title = ar.name,
                            picURL = ar.picURL,
                            subtitle = listOfNotNull(ar.songCount?.let { "${it}首" }, ar.albumCount?.let { "${it}张专辑" }).joinToString(" · "),
                            focus = index == 0,
                            firstFocus = firstCardFocus,
                            last = index == artists.lastIndex,
                            onReachEnd = onLoadMore,
                            onClick = { onPickArtist(ar) },
                        )
                    }
                    SearchKind.Mv -> gridItemsIndexed(mvs, key = { _, mv -> mv.source.key + mv.id }) { index, mv ->
                        ResultCard(
                            title = mv.name,
                            picURL = mv.picURL,
                            subtitle = mv.artist,
                            focus = index == 0,
                            firstFocus = firstCardFocus,
                            last = index == mvs.lastIndex,
                            onReachEnd = onLoadMore,
                            onClick = { onPickMv(mv) },
                        )
                    }
                    SearchKind.User -> gridItemsIndexed(users, key = { _, user -> user.source.key + user.id }) { index, user ->
                        ResultCard(
                            title = user.name,
                            picURL = user.picURL,
                            subtitle = user.subtitle,
                            focus = index == 0,
                            firstFocus = firstCardFocus,
                            last = index == users.lastIndex,
                            onReachEnd = onLoadMore,
                            onClick = { onPickUser(user) },
                        )
                    }
                    else -> Unit
                }
            }
        }
    }
}

private fun resultTitle(kind: SearchKind, shown: Int, total: Int): String =
    if (total > shown) "${kind.label} ($shown/$total)" else "${kind.label} ($shown)"

@Composable
private fun ResultCard(
    title: String,
    picURL: String?,
    subtitle: String?,
    focus: Boolean,
    firstFocus: FocusRequester,
    last: Boolean,
    onReachEnd: () -> Unit,
    onClick: () -> Unit,
) {
    MediaCard(
        title = title,
        picURL = picURL,
        subtitle = subtitle?.ifBlank { null },
        modifier = Modifier
            .then(if (focus) Modifier.focusRequester(firstFocus) else Modifier)
            .onFocusChanged { if (last && it.isFocused) onReachEnd() },
        onClick = onClick,
    )
}

@Composable
private fun UserPlaylistOverlay(
    title: String,
    lists: List<SonglistInfo>,
    onBack: () -> Unit,
    onPick: (SonglistInfo) -> Unit,
) {
    androidx.activity.compose.BackHandler { onBack() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.BgDeep)
            .padding(top = 8.dp),
    ) {
        Text(title, color = AppColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("公开歌单", color = AppColors.TextMuted, fontSize = 13.sp)
        Spacer(Modifier.padding(top = 8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            gridItemsIndexed(lists, key = { _, sl -> sl.source.key + sl.id }) { index, sl ->
                val focus = remember { FocusRequester() }
                LaunchedEffect(index) { if (index == 0) runCatching { focus.requestFocus() } }
                MediaCard(
                    title = sl.name,
                    picURL = sl.picURL,
                    subtitle = sl.trackCount?.let { "${it}首" },
                    modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                    onClick = { onPick(sl) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = AppColors.AccentGreen,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

/** Brand tint per platform — matches the songlist/board source chips. */
private fun sourceTint(source: SourceID): androidx.compose.ui.graphics.Color = when (source) {
    SourceID.KW -> AppColors.SourceKw
    SourceID.KG -> AppColors.SourceKg
    SourceID.TX -> AppColors.SourceTx
    SourceID.WY -> AppColors.SourceWy
    else -> AppColors.TextSecondary
}

/**
 * Hot-search: four platform columns side by side, each a rank-numbered, focusable list. Picking a
 * word fills the query and searches immediately. Each column scrolls independently so a long list
 * (e.g. Kuwo's 20) doesn't force the others tall.
 */
@Composable
private fun HotSearchGrid(
    columns: List<com.walkman.tv.source.catalog.HotSearchColumn>,
    onPick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SectionHeader("热门搜索")
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            columns.forEach { col ->
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        col.source.displayName,
                        color = sourceTint(col.source),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp, start = 4.dp),
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(col.words) { idx, word ->
                            com.walkman.tv.ui.components.TvFocusable(
                                onClick = { onPick(word) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${idx + 1}",
                                        color = if (idx < 3) sourceTint(col.source) else AppColors.TextMuted,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(22.dp),
                                    )
                                    Text(
                                        word,
                                        color = AppColors.TextPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Recent-search chips. Rendered when the user hasn't searched yet but the store has entries.
 *  Wraps onto multiple lines via FlowRow so we don't horizontally clip long histories. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SearchHistoryPane(history: List<String>, onPick: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    // fillMaxWidth (not fillMaxSize): this pane now stacks above the hot-search grid, so it must
    // wrap its content height instead of eating the whole column.
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "最近搜索",
                color = AppColors.AccentGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            TvPill(
                onClick = { scope.launch { appContainer.searchHistoryStore.clear() } },
                accent = AppColors.Danger,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("清空", fontSize = 12.sp)
            }
        }
        Spacer(Modifier.padding(top = 8.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            history.forEach { kw ->
                TvPill(
                    onClick = { onPick(kw) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(kw, fontSize = 13.sp)
                }
            }
        }
    }
}
