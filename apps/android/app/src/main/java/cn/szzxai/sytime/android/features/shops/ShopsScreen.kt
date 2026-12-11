package cn.szzxai.sytime.android.features.shops

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Subway
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.szzxai.sytime.android.core.AppRoute
import cn.szzxai.sytime.android.core.AppState
import cn.szzxai.sytime.android.core.JsonValue
import cn.szzxai.sytime.android.core.MoneyFormatter
import cn.szzxai.sytime.android.core.ShopSorting
import cn.szzxai.sytime.android.core.SytimeApiClient
import cn.szzxai.sytime.android.core.SytimeLabels
import cn.szzxai.sytime.android.features.community.CollectionPickerSheet
import cn.szzxai.sytime.android.features.food.ReviewEditorDialog
import cn.szzxai.sytime.android.features.food.ReviewTarget
import cn.szzxai.sytime.android.features.food.SimpleDropdownField
import cn.szzxai.sytime.android.ui.components.ApiContent
import cn.szzxai.sytime.android.ui.components.ExpressiveLoadingBox
import cn.szzxai.sytime.android.ui.components.FormFieldKind
import cn.szzxai.sytime.android.ui.components.FormFieldSpec
import cn.szzxai.sytime.android.ui.components.InboxActionButton
import cn.szzxai.sytime.android.ui.components.NativeFormFields
import cn.szzxai.sytime.android.ui.components.PagedReviewsSection
import cn.szzxai.sytime.android.ui.components.RatingRow
import cn.szzxai.sytime.android.ui.components.SytimeEmptyState
import cn.szzxai.sytime.android.ui.components.SytimeFailureState
import cn.szzxai.sytime.android.ui.components.SytimeRetryBanner
import cn.szzxai.sytime.android.ui.components.SytimeSubScreenTopBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object ShopRecommendPrefill {
    var candidate: JsonValue? = null
}

@Composable
fun ShopsScreen(
    app: AppState,
    onNavigate: (AppRoute) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var effectiveQuery by rememberSaveable { mutableStateOf("") }
    var sortMethod by rememberSaveable { mutableStateOf("campus") }
    var sortOrder by rememberSaveable { mutableStateOf("asc") }
    var typeFilter by rememberSaveable { mutableStateOf("") }
    var distanceMin by rememberSaveable { mutableStateOf("") }
    var distanceMax by rememberSaveable { mutableStateOf("") }
    var walkMin by rememberSaveable { mutableStateOf("") }
    var walkMax by rememberSaveable { mutableStateOf("") }
    var likesMin by rememberSaveable { mutableStateOf("") }
    var likesMax by rememberSaveable { mutableStateOf("") }
    var reviewsMin by rememberSaveable { mutableStateOf("") }
    var reviewsMax by rememberSaveable { mutableStateOf("") }
    var ratingMin by rememberSaveable { mutableStateOf("") }
    var ratingMax by rememberSaveable { mutableStateOf("") }

    var showFilters by remember { mutableStateOf(false) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var limit by rememberSaveable { mutableIntStateOf(20) }
    var preferenceApplied by rememberSaveable { mutableStateOf(false) }
    var userInteracted by rememberSaveable { mutableStateOf(false) }

    var data by remember { mutableStateOf(JsonValue.NULL) }
    var loadedPath by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    val shops = remember(data) { data["shops"].array }
    var discoverCandidates by remember { mutableStateOf<List<JsonValue>>(emptyList()) }
    var discoverLoading by remember { mutableStateOf(false) }
    var discoverExpanded by remember { mutableStateOf(false) }
    var mapIndex by remember { mutableStateOf(ShopMapIndex.EMPTY) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(effectiveQuery) {
        val clean = effectiveQuery.trim()
        discoverExpanded = false
        if (clean.length < 2) {
            discoverCandidates = emptyList()
            discoverLoading = false
            return@LaunchedEffect
        }
        discoverLoading = true
        try {
            val res = app.api.request(
                SytimeApiClient.path("/api/shops/discover", mapOf("q" to clean)),
                authenticated = false,
            )
            discoverCandidates = res["candidates"].array.filter { !it["in_list"].flag }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            discoverCandidates = emptyList()
        } finally {
            discoverLoading = false
        }
    }

    LaunchedEffect(loadedPath, shops) {
        mapIndex = if (shops.size > 128) {
            withContext(Dispatchers.Default) {
                ShopMapIndex.build(shops, signature = "$loadedPath:${shops.size}:$generation")
            }
        } else {
            ShopMapIndex.build(shops, signature = "$loadedPath:${shops.size}:$generation")
        }
    }

    val currentPath = remember(
        effectiveQuery, sortMethod, sortOrder, typeFilter,
        distanceMin, distanceMax, walkMin, walkMax,
        likesMin, likesMax, reviewsMin, reviewsMax, ratingMin, ratingMax,
    ) {
        val params = linkedMapOf(
            "sort" to sortMethod,
            "q" to effectiveQuery,
            "type" to typeFilter,
            "distance_min_m" to distanceMin,
            "distance_max_m" to distanceMax,
            "walk_min" to walkMin,
            "walk_max" to walkMax,
            "likes_min" to likesMin,
            "likes_max" to likesMax,
            "reviews_min" to reviewsMin,
            "reviews_max" to reviewsMax,
            "rating_min" to ratingMin,
            "rating_max" to ratingMax,
        )
        if (ShopSorting.hasOrder(sortMethod)) {
            params["order"] = sortOrder
        }
        SytimeApiClient.path("/api/shops", params)
    }

    fun loadShops(targetPath: String = currentPath) {
        val cur = ++generation
        loading = true
        error = null
        scope.launch {
            try {
                val res = app.api.request(targetPath)
                if (cur == generation && targetPath == currentPath) {
                    data = res
                    loadedPath = targetPath
                    error = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (cur == generation && targetPath == currentPath) {
                    error = e.message ?: "无法加载店铺榜单"
                }
            } finally {
                if (cur == generation) loading = false
            }
        }
    }

    // Apply account default sorting/type once unless user already interacted
    LaunchedEffect(app.sessionRevision, app.user) {
        if (!preferenceApplied && !userInteracted && !app.user.isNull) {
            preferenceApplied = true
            val (s, o) = ShopSorting.normalized(
                app.user.text("shop_default_sort", "campus"),
                app.user["shop_default_order"].string,
            )
            sortMethod = s
            sortOrder = o
            typeFilter = app.user["shop_default_type"].string
        }
    }

    LaunchedEffect(query) {
        if (query == effectiveQuery) return@LaunchedEffect
        userInteracted = true
        delay(250L)
        effectiveQuery = query
        limit = 20
    }

    LaunchedEffect(app.sessionRevision, currentPath) {
        loadShops(currentPath)
    }

    fun clearAllFilters() {
        userInteracted = true
        sortMethod = "campus"
        sortOrder = "asc"
        typeFilter = ""
        distanceMin = ""
        distanceMax = ""
        walkMin = ""
        walkMax = ""
        likesMin = ""
        likesMax = ""
        reviewsMin = ""
        reviewsMax = ""
        ratingMin = ""
        ratingMax = ""
        query = ""
        effectiveQuery = ""
        limit = 20
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 900.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("三元坊必吃榜") },
                    actions = {
                        IconButton(onClick = { showFilters = true }) {
                            Icon(Icons.Rounded.FilterList, contentDescription = "筛选周边美食")
                        }
                        if (!isWide) {
                            IconButton(onClick = { showMap = !showMap }) {
                                Icon(
                                    imageVector = if (showMap) Icons.AutoMirrored.Rounded.List else Icons.Rounded.Map,
                                    contentDescription = if (showMap) "显示列表" else "显示地图",
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (app.requireAccount(student = true)) {
                                    onNavigate(AppRoute.ShopRecommend)
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "推荐新店铺")
                        }
                        InboxActionButton(app = app, onNavigate = onNavigate)
                    },
                )
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (!showMap || isWide) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("搜索店名、道路、商场") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "清除搜索")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        )

                        PullToRefreshBox(
                            isRefreshing = loading && loadedPath == currentPath,
                            onRefresh = { loadShops(currentPath) },
                            modifier = Modifier.weight(1f),
                        ) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                item("scope_and_sort") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        val areaText = data["area"]["text"].string
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = MaterialTheme.shapes.medium,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                if (areaText.isNotEmpty()) {
                                                    Text(
                                                        areaText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Text(
                                                    "校园与地铁距离均为步行路线距离，非地图直线距离。",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }

                                        // Sorting Controls following spec/eater.md
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            SimpleDropdownField(
                                                label = "排序方式",
                                                value = sortMethod,
                                                options = ShopSorting.methods.map { it to (SytimeLabels.shopSorts[it] ?: it) },
                                                onValueChange = { nextSort ->
                                                    userInteracted = true
                                                    sortMethod = nextSort
                                                    sortOrder = ShopSorting.defaultOrder(nextSort)
                                                    limit = 20
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (ShopSorting.hasOrder(sortMethod)) {
                                                SimpleDropdownField(
                                                    label = "排序顺序",
                                                    value = sortOrder,
                                                    options = listOf("asc" to "从低到高", "desc" to "从高到低"),
                                                    onValueChange = { nextOrder ->
                                                        userInteracted = true
                                                        sortOrder = nextOrder
                                                        limit = 20
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                }

                                if (loadedPath != currentPath && error == null) {
                                    item("loading") {
                                        ExpressiveLoadingBox(
                                            label = "正在加载店铺…",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(220.dp),
                                        )
                                    }
                                } else if (error != null) {
                                    item("failure") {
                                        SytimeFailureState(
                                            message = error ?: "加载失败",
                                            onRetry = { loadShops(currentPath) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(240.dp),
                                        )
                                    }
                                } else if (shops.isEmpty()) {
                                    item("empty") {
                                        SytimeEmptyState(
                                            title = "榜单中暂未找到相关店铺",
                                            description = if (discoverCandidates.isEmpty()) {
                                                "试试其他关键词或清除筛选，也可以点击右上角推荐新店铺。"
                                            } else {
                                                "可在下方查看高德周边实时候选并一键推荐上榜。"
                                            },
                                            icon = Icons.Rounded.Storefront,
                                            actionLabel = "清除筛选",
                                            onAction = ::clearAllFilters,
                                        )
                                    }
                                } else {
                                    val visible = shops.take(limit)
                                    items(visible, key = { it.id }) { shop ->
                                        ShopCard(
                                            shop = shop,
                                            onClick = { onNavigate(AppRoute.Shop(shop["id"].int)) },
                                        )
                                    }
                                    if (shops.size > limit) {
                                        item("load_more") {
                                            Box(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                OutlinedButton(onClick = { limit += 20 }) {
                                                    Text("加载更多店铺（已显示 ${visible.size} / ${shops.size}）")
                                                }
                                            }
                                        }
                                    }
                                }
                                if (discoverCandidates.isNotEmpty()) {
                                    val visibleDiscover = if (discoverExpanded) discoverCandidates else discoverCandidates.take(4)
                                    item("discover_header") {
                                        Text(
                                            "高德周边实时候选（按离校由近到远）",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 8.dp),
                                        )
                                    }
                                    items(visibleDiscover, key = { "disc-${it["amap_poi_id"].string}" }) { candidate ->
                                        OutlinedCard(shape = MaterialTheme.shapes.large) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            candidate["name"].string,
                                                            style = MaterialTheme.typography.titleSmall,
                                                        )
                                                        Text(
                                                            candidate["type"].string,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                        )
                                                        if (candidate["approx_distance_m"].int > 0) {
                                                            Text(
                                                                "约 ${candidate["approx_distance_m"].int} 米",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                    }
                                                    if (candidate["address"].string.isNotEmpty()) {
                                                        Text(
                                                            candidate["address"].string,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                                if (candidate["pending"].flag) {
                                                    Text(
                                                        "审核中",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.tertiary,
                                                    )
                                                } else {
                                                    FilledTonalButton(
                                                        onClick = {
                                                            if (app.requireAccount(student = true)) {
                                                                ShopRecommendPrefill.candidate = candidate
                                                                onNavigate(AppRoute.ShopRecommend)
                                                            }
                                                        },
                                                    ) {
                                                        Text("推荐上榜")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (discoverCandidates.size > 4) {
                                        item("discover_toggle") {
                                            OutlinedButton(
                                                onClick = { discoverExpanded = !discoverExpanded },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    if (discoverExpanded) "收起较远门店" else "展开其余 ${discoverCandidates.size - 4} 家较远门店",
                                                )
                                            }
                                        }
                                    }
                                } else if (discoverLoading) {
                                    item("discover_loading") {
                                        Text(
                                            "正在搜索周边实时门店…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showMap || isWide) {
                    if (isWide) VerticalDivider()
                    ShopsMapView(
                        index = mapIndex,
                        onSelectShop = { id -> onNavigate(AppRoute.Shop(id)) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (showFilters) {
        val types = remember(data) { data["types"]["all"].array.map { it.string } }
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("筛选周边美食", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = ::clearAllFilters) { Text("清除筛选") }
                }
                SimpleDropdownField(
                    label = "店铺类型",
                    value = typeFilter,
                    options = listOf("" to "全部类型") + types.map { it to it },
                    onValueChange = {
                        userInteracted = true
                        typeFilter = it
                        limit = 20
                    },
                )
                RangeFilterRow("校园步行距离（米）", distanceMin, distanceMax, { userInteracted = true; distanceMin = it; limit = 20 }, { userInteracted = true; distanceMax = it; limit = 20 })
                RangeFilterRow("校园步行时间（分钟）", walkMin, walkMax, { userInteracted = true; walkMin = it; limit = 20 }, { userInteracted = true; walkMax = it; limit = 20 })
                RangeFilterRow("点赞数", likesMin, likesMax, { userInteracted = true; likesMin = it; limit = 20 }, { userInteracted = true; likesMax = it; limit = 20 })
                RangeFilterRow("评价数", reviewsMin, reviewsMax, { userInteracted = true; reviewsMin = it; limit = 20 }, { userInteracted = true; reviewsMax = it; limit = 20 })
                RangeFilterRow("评分（1–5）", ratingMin, ratingMax, { userInteracted = true; ratingMin = it; limit = 20 }, { userInteracted = true; ratingMax = it; limit = 20 })
                Button(
                    onClick = { showFilters = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("完成") }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun RangeFilterRow(
    title: String,
    minVal: String,
    maxVal: String,
    onMin: (String) -> Unit,
    onMax: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = minVal,
                onValueChange = onMin,
                label = { Text("最小值") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = maxVal,
                onValueChange = onMax,
                label = { Text("最大值") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun ShopCard(
    shop: JsonValue,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shop["name"].string,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                val status = shop["status"].string
                if (status == "closed_suspected" || status == "closed") {
                    Surface(
                        color = if (status == "closed") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = if (status == "closed") MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = CircleShape,
                    ) {
                        Text(
                            if (status == "closed") "已停业" else "疑似停业",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = CircleShape,
                ) {
                    Text(
                        shop["type"].string,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                shop["address"].string,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.DirectionsWalk,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "从学校步行 ${shop["campus_walk_min"].string} 分钟 · ${shop["campus_distance_m"].string} 米",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (shop["metro_station"].string.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Subway,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        "${shop["metro_station"].string} ${shop["metro_exit"].string} · ${shop["metro_walk_min"].string} 分钟",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RatingRow(value = shop["rating_avg"], count = shop["reviews_count"].int)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Rounded.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        shop["likes_count"].string,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun ShopDetailScreen(
    app: AppState,
    shopId: Int,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(shopId, app.sessionRevision) { mutableStateOf(JsonValue.NULL) }
    var myReview by remember(shopId, app.sessionRevision) { mutableStateOf(JsonValue.NULL) }
    var loading by remember(shopId, app.sessionRevision) { mutableStateOf(true) }
    var error by remember(shopId, app.sessionRevision) { mutableStateOf<String?>(null) }
    var reviewRevision by remember { mutableIntStateOf(0) }

    var showEditor by remember { mutableStateOf(false) }
    var showCollector by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var reportReason by remember { mutableStateOf("closed") }
    var reportNote by remember { mutableStateOf("") }
    var likeBusy by remember { mutableStateOf(false) }

    // Optimistic like state
    var optimisticLiked by remember { mutableStateOf<Boolean?>(null) }
    var optimisticLikesCount by remember { mutableStateOf<Int?>(null) }

    fun loadDetail() {
        loading = true
        error = null
        scope.launch {
            try {
                val res = app.api.request("/api/shops/$shopId")
                detail = res
                optimisticLiked = null
                optimisticLikesCount = null
                error = null
                runCatching {
                    myReview = app.api.request("/api/shops/$shopId/reviews?limit=1")["my_review"]
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "店铺不存在或已被删除"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(shopId, app.sessionRevision) {
        loadDetail()
    }

    Scaffold(
        topBar = { SytimeSubScreenTopBar(title = "店铺详情", onBack = onBack) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (detail.isNull) {
                val err = error
                if (err != null) {
                    SytimeFailureState(message = err, onRetry = ::loadDetail)
                } else {
                    ExpressiveLoadingBox(label = "正在加载店铺详情…")
                }
            } else {
                val shop = detail["shop"]
                val liked = optimisticLiked ?: shop["user_liked"].flag
                val likesCount = optimisticLikesCount ?: shop["likes_count"].int

                fun toggleLike() {
                    if (!app.requireAccount(student = true) || likeBusy) return
                    likeBusy = true
                    val prevLiked = liked
                    val prevCount = likesCount
                    optimisticLiked = !prevLiked
                    optimisticLikesCount = if (prevLiked) maxOf(0, prevCount - 1) else prevCount + 1
                    scope.launch {
                        try {
                            app.api.request("/api/shops/$shopId/like", method = "POST")
                            loadDetail()
                        } catch (e: Exception) {
                            optimisticLiked = prevLiked
                            optimisticLikesCount = prevCount
                            app.postNotice(e.message ?: "点赞操作失败")
                        } finally {
                            likeBusy = false
                        }
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val split = maxWidth >= 760.dp &&
                        (app.user["shop_layout_mode"].string != "manual" || app.user["shop_layout"].string == "split")

                    PullToRefreshBox(
                        isRefreshing = loading,
                        onRefresh = ::loadDetail,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (split) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    item("info") {
                                        ShopInfoBlocks(
                                            app = app,
                                            shop = shop,
                                            liked = liked,
                                            likesCount = likesCount,
                                            likeBusy = likeBusy,
                                            onLike = ::toggleLike,
                                            onWriteReview = { if (app.requireAccount(student = true)) showEditor = true },
                                            onCollect = { if (app.requireAccount()) showCollector = true },
                                            onOpenAmap = {
                                                val url = "https://uri.amap.com/marker?position=${shop["lng"].string},${shop["lat"].string}&coordinate=gaode"
                                                app.openExternalUrl(context, url)
                                            },
                                            onOpenDianping = { url -> app.openExternalUrl(context, url) },
                                            onReport = { if (app.requireAccount(student = true)) showReportDialog = true },
                                        )
                                    }
                                }
                                VerticalDivider()
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    item("opinions") {
                                        ShopOpinionsBlocks(
                                            app = app,
                                            shopId = shopId,
                                            myReview = myReview,
                                            reviewRevision = reviewRevision,
                                            onEditMine = { showEditor = true },
                                            onDeleteMine = { showDeleteConfirm = true },
                                            onNavigate = onNavigate,
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                error?.let { err ->
                                    item("err") { SytimeRetryBanner(message = err, onRetry = ::loadDetail) }
                                }
                                item("info") {
                                    ShopInfoBlocks(
                                        app = app,
                                        shop = shop,
                                        liked = liked,
                                        likesCount = likesCount,
                                        likeBusy = likeBusy,
                                        onLike = ::toggleLike,
                                        onWriteReview = { if (app.requireAccount(student = true)) showEditor = true },
                                        onCollect = { if (app.requireAccount()) showCollector = true },
                                        onOpenAmap = {
                                            val url = "https://uri.amap.com/marker?position=${shop["lng"].string},${shop["lat"].string}&coordinate=gaode"
                                            app.openExternalUrl(context, url)
                                        },
                                        onOpenDianping = { url -> app.openExternalUrl(context, url) },
                                        onReport = { if (app.requireAccount(student = true)) showReportDialog = true },
                                    )
                                }
                                item("opinions") {
                                    ShopOpinionsBlocks(
                                        app = app,
                                        shopId = shopId,
                                        myReview = myReview,
                                        reviewRevision = reviewRevision,
                                        onEditMine = { showEditor = true },
                                        onDeleteMine = { showDeleteConfirm = true },
                                        onNavigate = onNavigate,
                                    )
                                }
                            }
                        }
                    }
                }

                if (showEditor) {
                    ReviewEditorDialog(
                        app = app,
                        target = ReviewTarget.Shop(shopId, shop["name"].string, myReview),
                        onDismiss = { showEditor = false },
                        onSaved = {
                            showEditor = false
                            reviewRevision++
                            loadDetail()
                        },
                    )
                }

                if (showCollector) {
                    CollectionPickerSheet(
                        app = app,
                        shopId = shopId,
                        onDismiss = { showCollector = false },
                    )
                }

                if (showReportDialog) {
                    AlertDialog(
                        onDismissRequest = { showReportDialog = false },
                        title = { Text("反馈店铺状态 / 纠错") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SimpleDropdownField(
                                    label = "问题类型",
                                    value = reportReason,
                                    options = listOf(
                                        "closed" to "已停业 / 关门",
                                        "relocated" to "已搬迁",
                                        "info_error" to "信息有误",
                                    ),
                                    onValueChange = { reportReason = it },
                                )
                                OutlinedTextField(
                                    value = reportNote,
                                    onValueChange = { if (it.length <= 200) reportNote = it },
                                    label = { Text("补充说明（选填）") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val body = JsonValue.ofObject(
                                        mapOf(
                                            "reason_type" to JsonValue.ofString(reportReason),
                                            "note" to JsonValue.ofString(reportNote.trim()),
                                        ),
                                    )
                                    showReportDialog = false
                                    scope.launch {
                                        if (app.act("/api/shops/$shopId/report", method = "POST", body = body, success = "已提交状态反馈，感谢提醒")) {
                                            reportNote = ""
                                            loadDetail()
                                        }
                                    }
                                },
                            ) { Text("提交反馈") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showReportDialog = false }) { Text("取消") }
                        },
                    )
                }

                if (showDeleteConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteConfirm = false },
                        title = { Text("删除自己的评价？") },
                        text = { Text("删除后无法恢复，并将撤回尚未处理的相关修改申请。") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showDeleteConfirm = false
                                    scope.launch {
                                        if (app.act("/api/shops/$shopId/reviews/me", method = "DELETE", success = "评价已删除")) {
                                            reviewRevision++
                                            loadDetail()
                                        }
                                    }
                                },
                            ) { Text("确认删除") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShopInfoBlocks(
    app: AppState,
    shop: JsonValue,
    liked: Boolean,
    likesCount: Int,
    likeBusy: Boolean,
    onLike: () -> Unit,
    onWriteReview: () -> Unit,
    onCollect: () -> Unit,
    onOpenAmap: () -> Unit,
    onOpenDianping: (String) -> Unit,
    onReport: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val status = shop["status"].string
        if (status == "closed_suspected" || status == "closed") {
            Surface(
                color = if (status == "closed") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = if (status == "closed") MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (status == "closed") "已确认停业" else "疑似停业 / 搬迁",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        shop["status_note"].string.ifEmpty {
                            if (status == "closed") "该店铺已确认停业，历史评价与收藏记录保留查阅。" else "前往前建议先核实营业情况。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        ElevatedCard(shape = MaterialTheme.shapes.extraLarge) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(shop["name"].string, style = MaterialTheme.typography.headlineMedium)
                RatingRow(value = shop["rating_avg"], count = shop["reviews_count"].int)
                Text(
                    "${shop["type"].string} · ${shop["ratings_count"].string} 人参与评分",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onLike, enabled = !likeBusy) {
                        Icon(
                            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (liked) Color(0xFFD81B60) else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("$likesCount")
                    }
                    Button(onClick = onWriteReview) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("写评价")
                    }
                    OutlinedButton(onClick = onCollect) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("收藏")
                    }
                }
            }
        }

        OutlinedCard(shape = MaterialTheme.shapes.large) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("找到这家店", style = MaterialTheme.typography.titleMedium)
                SelectionContainer {
                    Text(shop["address"].string, style = MaterialTheme.typography.bodyMedium)
                }
                if (shop["location_note"].string.isNotEmpty()) {
                    Text(
                        shop["location_note"].string,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "校园步行：${shop["campus_distance_m"].string} 米 · 约 ${shop["campus_walk_min"].string} 分钟",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (shop["metro_station"].string.isNotEmpty()) {
                    Text(
                        "地铁步行：${shop["metro_station"].string} ${shop["metro_exit"].string} · ${shop["metro_distance_m"].string} 米 · 约 ${shop["metro_walk_min"].string} 分钟",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (shop["lat"].double != null && shop["lng"].double != null) {
                    ShopsMapView(
                        shops = listOf(shop),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenAmap) {
                        Text("在高德地图打开")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    val dpUrl = shop["dianping_url"].string
                    if (dpUrl.startsWith("https://") && (dpUrl.contains("dianping.com"))) {
                        OutlinedButton(onClick = { onOpenDianping(dpUrl) }) {
                            Text("大众点评")
                        }
                    }
                    OutlinedButton(onClick = onReport) {
                        Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("反馈状态")
                    }
                }
            }
        }

        OutlinedCard(shape = MaterialTheme.shapes.large) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("店铺菜品", style = MaterialTheme.typography.titleMedium)
                val dishes = shop["dishes"].array
                if (dishes.isEmpty()) {
                    Text(
                        "暂无菜品目录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    dishes.forEachIndexed { idx, dish ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(dish["name"].string, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                MoneyFormatter.format(dish["price"]),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (idx < dishes.lastIndex) HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopOpinionsBlocks(
    app: AppState,
    shopId: Int,
    myReview: JsonValue,
    reviewRevision: Int,
    onEditMine: () -> Unit,
    onDeleteMine: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!myReview.isNull) {
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("我的评价", style = MaterialTheme.typography.titleMedium)
                    RatingRow(value = myReview["rating"])
                    val txt = myReview.text("content", myReview["comment"].string)
                    if (txt.isNotEmpty()) Text(txt, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onEditMine) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("修改评价")
                        }
                        TextButton(onClick = onDeleteMine) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("删除评价", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        Text("同学们的评价", style = MaterialTheme.typography.titleLarge)
        PagedReviewsSection(
            app = app,
            path = "/api/shops/$shopId/reviews",
            revision = reviewRevision,
            onNavigate = onNavigate,
        )
    }
}

@Composable
fun ShopRecommendScreen(
    app: AppState,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val initialCandidate = remember {
        val c = ShopRecommendPrefill.candidate
        ShopRecommendPrefill.candidate = null
        c
    }
    var mode by remember { mutableStateOf("search") }
    var step by remember { mutableIntStateOf(1) }
    var searchText by remember { mutableStateOf(initialCandidate?.get("name")?.string.orEmpty()) }
    var candidates by remember { mutableStateOf<List<JsonValue>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var selectedPoi by remember { mutableStateOf<JsonValue?>(initialCandidate) }
    var pickerExpanded by remember { mutableStateOf(initialCandidate == null) }
    var showAllCandidates by remember { mutableStateOf(false) }
    var pickingPoiId by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf(initialCandidate?.get("name")?.string.orEmpty()) }
    var address by remember { mutableStateOf(initialCandidate?.get("address")?.string.orEmpty()) }
    var type by remember { mutableStateOf(initialCandidate?.get("type")?.string?.ifEmpty { "正餐" } ?: "正餐") }
    var customType by remember { mutableStateOf("") }
    var locationNote by remember { mutableStateOf(initialCandidate?.get("location_note")?.string.orEmpty()) }
    var dianpingUrl by remember { mutableStateOf(initialCandidate?.get("dianping_url")?.string.orEmpty()) }
    var latText by remember { mutableStateOf(initialCandidate?.get("lat")?.double?.toString().orEmpty()) }
    var lngText by remember { mutableStateOf(initialCandidate?.get("lng")?.double?.toString().orEmpty()) }
    var campusDist by remember { mutableStateOf("") }
    var campusWalk by remember { mutableStateOf("") }
    var metroStation by remember { mutableStateOf("") }
    var metroExit by remember { mutableStateOf("") }
    var metroDist by remember { mutableStateOf("") }
    var metroWalk by remember { mutableStateOf("") }

    var withReview by remember { mutableStateOf(false) }
    var reviewRating by remember { mutableIntStateOf(5) }
    var reviewContent by remember { mutableStateOf("") }
    var reviewGuests by remember { mutableStateOf("") }
    var reviewTotal by remember { mutableStateOf("") }

    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var duplicateShopId by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    fun resolveRoute(lat: Double, lng: Double, poiId: String, poiName: String, poiAddress: String) {
        resolving = true
        error = null
        duplicateShopId = null
        scope.launch {
            try {
                val res = app.api.request(
                    SytimeApiClient.path(
                        "/api/shops/resolve-poi",
                        mapOf(
                            "lat" to lat.toString(),
                            "lng" to lng.toString(),
                            "amap_poi_id" to poiId,
                            "name" to poiName,
                            "address" to poiAddress,
                        ),
                    ),
                )
                val dup = res["duplicate_shop_id"].int
                if (dup > 0) {
                    duplicateShopId = dup
                    error = "该店铺已在必吃榜中"
                } else if (!res["inside_area"].flag) {
                    error = "该位置不在苏州市姑苏区收录范围内"
                }
                if (address.isEmpty() && res["address"].string.isNotEmpty()) address = res["address"].string
                if (res["campus_distance_m"].int > 0) campusDist = res["campus_distance_m"].int.toString()
                if (res["campus_walk_min"].int > 0) campusWalk = res["campus_walk_min"].int.toString()
                if (res["metro_station"].string.isNotEmpty()) {
                    metroStation = res["metro_station"].string
                    metroExit = res["metro_exit"].string
                    metroDist = if (res["metro_distance_m"].int > 0) res["metro_distance_m"].int.toString() else ""
                    metroWalk = if (res["metro_walk_min"].int > 0) res["metro_walk_min"].int.toString() else ""
                }
            } catch (e: Exception) {
                error = e.message ?: "自动测算失败，可手动填写距离"
            } finally {
                resolving = false
            }
        }
    }

    fun selectCandidate(candidate: JsonValue) {
        val cid = candidate["amap_poi_id"].string
        pickingPoiId = cid
        selectedPoi = candidate
        name = candidate["name"].string
        address = candidate["address"].string
        type = candidate["type"].string.ifEmpty { "正餐" }
        customType = ""
        locationNote = candidate["location_note"].string
        dianpingUrl = candidate["dianping_url"].string
        latText = candidate["lat"].double?.toString().orEmpty()
        lngText = candidate["lng"].double?.toString().orEmpty()
        campusDist = ""
        campusWalk = ""
        metroStation = ""
        metroExit = ""
        metroDist = ""
        metroWalk = ""
        scope.launch {
            delay(220L)
            pickerExpanded = false
            pickingPoiId = null
        }
        val la = candidate["lat"].double ?: return
        val lo = candidate["lng"].double ?: return
        resolveRoute(la, lo, cid, name, address)
    }

    LaunchedEffect(initialCandidate) {
        val c = initialCandidate ?: return@LaunchedEffect
        val la = c["lat"].double ?: return@LaunchedEffect
        val lo = c["lng"].double ?: return@LaunchedEffect
        resolveRoute(la, lo, c["amap_poi_id"].string, c["name"].string, c["address"].string)
    }

    Scaffold(
        topBar = { SytimeSubScreenTopBar(title = "推荐新店铺", onBack = onBack) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ApiContent(app = app, path = "/api/shops/meta") { meta, _ ->
                val poiEnabled = meta["poi_search_configured"].flag
                LaunchedEffect(poiEnabled) {
                    if (!poiEnabled && initialCandidate == null) mode = "manual"
                }
                LaunchedEffect(mode, searchText, poiEnabled) {
                    if (mode != "search" || !poiEnabled) return@LaunchedEffect
                    val clean = searchText.trim()
                    if (clean.isEmpty()) {
                        candidates = emptyList()
                        searching = false
                        return@LaunchedEffect
                    }
                    delay(280L)
                    searching = true
                    try {
                        val res = app.api.request(
                            SytimeApiClient.path("/api/shops/discover", mapOf("q" to clean)),
                            authenticated = false,
                        )
                        candidates = res["candidates"].array
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        candidates = emptyList()
                    } finally {
                        searching = false
                    }
                }

                val presetTypes = remember(meta) {
                    val presets = meta["types"]["presets"].array.map { it.string }
                    presets.ifEmpty { meta["types"]["all"].array.map { it.string } }
                }
                val areaText = meta["area"]["text"].string

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = "收录范围：$areaText。搜索选择周边店铺后将自动补全坐标与步行路线；每位学生每天最多推荐 10 家。",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    if (poiEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = mode == "search",
                                onClick = {
                                    mode = "search"
                                    step = 1
                                },
                                label = { Text("搜索周边（推荐）") },
                            )
                            FilterChip(
                                selected = mode == "manual",
                                onClick = {
                                    mode = "manual"
                                    selectedPoi = null
                                },
                                label = { Text("手动录入") },
                            )
                        }
                    }

                    if (mode == "search" && poiEnabled) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(1 to "找店定位", 2 to "核对信息", 3 to "首评提交").forEach { (idx, label) ->
                                    val active = step == idx
                                    val done = step > idx
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Surface(
                                            color = if (active) MaterialTheme.colorScheme.primary else if (done) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            contentColor = if (active) MaterialTheme.colorScheme.onPrimary else if (done) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            shape = CircleShape,
                                        ) {
                                            Box(
                                                modifier = Modifier.size(22.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    if (done) "✓" else idx.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = step,
                            transitionSpec = {
                                if (targetState > initialState) {
                                    (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                                        (slideOutHorizontally { -it / 4 } + fadeOut())
                                } else {
                                    (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                                        (slideOutHorizontally { it / 4 } + fadeOut())
                                }
                            },
                            label = "shop_recommend_wizard",
                        ) { currentStep ->
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                when (currentStep) {
                                    1 -> {
                                        OutlinedTextField(
                                            value = searchText,
                                            onValueChange = {
                                                searchText = it
                                                pickerExpanded = true
                                                showAllCandidates = false
                                            },
                                            label = { Text("搜索姑苏区周边门店（按离校由近到远）") },
                                            placeholder = { Text("例如：麦当劳、小姜锅贴、十全街咖啡") },
                                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (searching) {
                                            Text("正在搜索周边门店…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        AnimatedVisibility(
                                            visible = pickerExpanded && candidates.isNotEmpty(),
                                            enter = expandVertically() + fadeIn(),
                                            exit = shrinkVertically() + fadeOut(),
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                val shown = if (showAllCandidates) candidates else candidates.take(4)
                                                shown.forEach { candidate ->
                                                    val cid = candidate["amap_poi_id"].string
                                                    val isSelected = selectedPoi?.get("amap_poi_id")?.string == cid
                                                    val isPicking = pickingPoiId == cid
                                                    OutlinedCard(shape = MaterialTheme.shapes.medium) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                                Row(
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                ) {
                                                                    Text(candidate["name"].string, style = MaterialTheme.typography.titleSmall)
                                                                    if (candidate["approx_distance_m"].int > 0) {
                                                                        Text(
                                                                            "约 ${candidate["approx_distance_m"].int} 米",
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            color = MaterialTheme.colorScheme.primary,
                                                                        )
                                                                    }
                                                                }
                                                                Text(
                                                                    "${candidate["type"].string} · ${candidate["address"].string}",
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                            when {
                                                                candidate["in_list"].flag && candidate["shop_id"].int > 0 -> {
                                                                    TextButton(onClick = { onNavigate(AppRoute.Shop(candidate["shop_id"].int)) }) {
                                                                        Text("已在榜中")
                                                                    }
                                                                }
                                                                candidate["pending"].flag -> {
                                                                    Text("审核中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                                                }
                                                                else -> {
                                                                    FilledTonalButton(onClick = { selectCandidate(candidate) }) {
                                                                        Text(if (isPicking) "✓ 已选" else if (isSelected) "已选定" else "选择")
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                if (candidates.size > 4) {
                                                    OutlinedButton(
                                                        onClick = { showAllCandidates = !showAllCandidates },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Text(if (showAllCandidates) "收起较远门店" else "展开其余 ${candidates.size - 4} 家较远门店")
                                                    }
                                                }
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = selectedPoi != null,
                                            enter = expandVertically() + fadeIn(),
                                            exit = shrinkVertically() + fadeOut(),
                                        ) {
                                            ElevatedCard(shape = MaterialTheme.shapes.large) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text("✓ 已选定门店", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                                        TextButton(onClick = { pickerExpanded = !pickerExpanded }) {
                                                            Text(if (pickerExpanded) "收起列表" else "重新选择")
                                                        }
                                                    }
                                                    Text(name, style = MaterialTheme.typography.titleMedium)
                                                    Text(address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    if (resolving) {
                                                        Text("正在自动测算校园与地铁步行距离…", style = MaterialTheme.typography.bodySmall)
                                                    } else if (campusDist.isNotEmpty()) {
                                                        Text("距校步行：$campusDist 米 · 约 $campusWalk 分钟", style = MaterialTheme.typography.bodySmall)
                                                    }
                                                    if (metroStation.isNotEmpty()) {
                                                        Text("最近地铁：$metroStation $metroExit · $metroDist 米", style = MaterialTheme.typography.bodySmall)
                                                    }
                                                    error?.let { err ->
                                                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                                    }
                                                    Button(
                                                        onClick = { step = 2 },
                                                        enabled = !resolving && duplicateShopId == null && error == null,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Text("下一步：核对信息 →")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    2 -> {
                                        Text("已选门店：$name", style = MaterialTheme.typography.titleSmall)
                                        SimpleDropdownField(
                                            label = "店铺类型",
                                            value = type,
                                            options = presetTypes.map { it to it } + listOf("__other" to "自定义"),
                                            onValueChange = { type = it },
                                        )
                                        if (type == "__other") {
                                            OutlinedTextField(
                                                value = customType,
                                                onValueChange = { if (it.length <= 8) customType = it },
                                                label = { Text("自定义类型（最多 8 字）") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        val lat = latText.toDoubleOrNull()
                                        val lng = lngText.toDoubleOrNull()
                                        if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                                            Text("位置预览（含学校标注）", style = MaterialTheme.typography.titleSmall)
                                            ShopsMapView(
                                                shops = listOf(
                                                    JsonValue.ofObject(
                                                        mapOf(
                                                            "id" to JsonValue.ofNumber(0),
                                                            "name" to JsonValue.ofString(name.ifEmpty { "推荐位置" }),
                                                            "lat" to JsonValue.ofNumber(lat),
                                                            "lng" to JsonValue.ofNumber(lng),
                                                        ),
                                                    ),
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(220.dp)
                                                    .clip(MaterialTheme.shapes.medium),
                                            )
                                        }
                                        OutlinedTextField(
                                            value = locationNote,
                                            onValueChange = { if (it.length <= 40) locationNote = it },
                                            label = { Text("位置补充（选填）") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            value = dianpingUrl,
                                            onValueChange = { dianpingUrl = it },
                                            label = { Text("大众点评链接（选填）") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(onClick = { step = 1 }, modifier = Modifier.weight(1f)) {
                                                Text("← 上一步")
                                            }
                                            Button(onClick = { step = 3 }, modifier = Modifier.weight(1f)) {
                                                Text("下一步：首评提交 →")
                                            }
                                        }
                                    }
                                    else -> {
                                        OutlinedCard(shape = MaterialTheme.shapes.large) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text("同时写下我的首条评价（选填）", style = MaterialTheme.typography.titleSmall)
                                                    Switch(checked = withReview, onCheckedChange = { withReview = it })
                                                }
                                                AnimatedVisibility(visible = withReview) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        SimpleDropdownField(
                                                            label = "评分",
                                                            value = reviewRating.toString(),
                                                            options = listOf("5" to "5 星", "4" to "4 星", "3" to "3 星", "2" to "2 星", "1" to "1 星"),
                                                            onValueChange = { reviewRating = it.toIntOrNull() ?: 5 },
                                                        )
                                                        OutlinedTextField(
                                                            value = reviewContent,
                                                            onValueChange = { if (it.length <= 500) reviewContent = it },
                                                            label = { Text("推荐理由 / 就餐体验（选填）") },
                                                            minLines = 2,
                                                            maxLines = 4,
                                                            modifier = Modifier.fillMaxWidth(),
                                                        )
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            OutlinedTextField(
                                                                value = reviewGuests,
                                                                onValueChange = { reviewGuests = it },
                                                                label = { Text("就餐人数（选填）") },
                                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                                singleLine = true,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            OutlinedTextField(
                                                                value = reviewTotal,
                                                                onValueChange = { reviewTotal = it },
                                                                label = { Text("总价/元（选填）") },
                                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                                singleLine = true,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        ElevatedCard(shape = MaterialTheme.shapes.large) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text("提交前一览", style = MaterialTheme.typography.titleSmall)
                                                Text("店名：$name（${if (type == "__other") customType else type}）", style = MaterialTheme.typography.bodySmall)
                                                Text("地址：$address", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                if (campusDist.isNotEmpty()) {
                                                    Text("距校步行：$campusDist 米 · 约 $campusWalk 分钟", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text(if (withReview) "附带首条评价：$reviewRating★" else "暂不附带首条评价", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        error?.let { err ->
                                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer)
                                                    duplicateShopId?.let { dupId ->
                                                        TextButton(onClick = { onNavigate(AppRoute.Shop(dupId)) }) {
                                                            Text("查看已存在的店铺 #$dupId")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(onClick = { step = 2 }, modifier = Modifier.weight(1f)) {
                                                Text("← 上一步")
                                            }
                                            Button(
                                                onClick = {
                                                    val resolvedType = if (type == "__other") customType.trim() else type
                                                    val la = latText.toDoubleOrNull()
                                                    val lo = lngText.toDoubleOrNull()
                                                    if (name.trim().isEmpty()) { error = "请填写店铺名称"; return@Button }
                                                    if (resolvedType.isEmpty()) { error = "请选择店铺类型"; return@Button }
                                                    if (la == null || lo == null) { error = "请提供有效的地图坐标"; return@Button }
                                                    val body = mutableMapOf<String, JsonValue>(
                                                        "name" to JsonValue.ofString(name.trim()),
                                                        "address" to JsonValue.ofString(address.trim()),
                                                        "location_note" to JsonValue.ofString(locationNote.trim()),
                                                        "dianping_url" to JsonValue.ofString(dianpingUrl.trim()),
                                                        "type" to JsonValue.ofString(resolvedType),
                                                        "lat" to JsonValue.ofNumber(la),
                                                        "lng" to JsonValue.ofNumber(lo),
                                                        "source" to JsonValue.ofString("amap_pick"),
                                                    )
                                                    selectedPoi?.get("amap_poi_id")?.string?.takeIf { it.isNotEmpty() }?.let {
                                                        body["amap_poi_id"] = JsonValue.ofString(it)
                                                    }
                                                    campusDist.toDoubleOrNull()?.let { body["campus_distance_m"] = JsonValue.ofNumber(it) }
                                                    campusWalk.toDoubleOrNull()?.let { body["campus_walk_min"] = JsonValue.ofNumber(it) }
                                                    if (metroStation.trim().isNotEmpty()) {
                                                        body["metro_station"] = JsonValue.ofString(metroStation.trim())
                                                        body["metro_exit"] = JsonValue.ofString(metroExit.trim())
                                                        metroDist.toDoubleOrNull()?.let { body["metro_distance_m"] = JsonValue.ofNumber(it) }
                                                        metroWalk.toDoubleOrNull()?.let { body["metro_walk_min"] = JsonValue.ofNumber(it) }
                                                    }
                                                    if (withReview) {
                                                        val rev = mutableMapOf<String, JsonValue>(
                                                            "rating" to JsonValue.ofNumber(reviewRating.toDouble()),
                                                            "content" to JsonValue.ofString(reviewContent.trim()),
                                                        )
                                                        reviewGuests.toDoubleOrNull()?.takeIf { it > 0 }?.let { rev["guests"] = JsonValue.ofNumber(it) }
                                                        reviewTotal.toDoubleOrNull()?.takeIf { it >= 0 }?.let { rev["total_price"] = JsonValue.ofNumber(it) }
                                                        body["initial_review"] = JsonValue.ofObject(rev)
                                                    }
                                                    saving = true
                                                    error = null
                                                    duplicateShopId = null
                                                    scope.launch {
                                                        try {
                                                            app.api.request("/api/shops", method = "POST", body = JsonValue.ofObject(body))
                                                            app.postNotice(if (withReview) "店铺推荐与首条评价已提交审核" else "店铺推荐已提交审核，通过后收录")
                                                            onBack()
                                                        } catch (e: Exception) {
                                                            error = e.message ?: "提交失败"
                                                            val apiErr = e as? cn.szzxai.sytime.android.core.ApiError
                                                            duplicateShopId = (apiErr?.payload?.get("existing_id")?.int ?: apiErr?.payload?.get("shop_id")?.int)?.takeIf { it > 0 }
                                                        } finally {
                                                            saving = false
                                                        }
                                                    }
                                                },
                                                enabled = !saving && !resolving && duplicateShopId == null,
                                                modifier = Modifier.weight(1.4f),
                                            ) {
                                                Text(if (saving) "提交中…" else if (withReview) "提交推荐与首评" else "提交审核")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (mode == "manual" || !poiEnabled) {
                        if (mode == "search" && selectedPoi != null) {
                            ElevatedCard(shape = MaterialTheme.shapes.large) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(name, style = MaterialTheme.typography.titleMedium)
                                    Text(address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (resolving) {
                                        Text("正在自动测算校园与地铁步行距离…", style = MaterialTheme.typography.bodySmall)
                                    } else if (campusDist.isNotEmpty()) {
                                        Text("校园步行：$campusDist 米 · 约 $campusWalk 分钟", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (metroStation.isNotEmpty()) {
                                        Text("最近地铁：$metroStation $metroExit · $metroDist 米", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { if (it.length <= 30) name = it },
                                label = { Text("店铺名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = address,
                                onValueChange = { if (it.length <= 60) address = it },
                                label = { Text("道路、门牌号（如十梓街 123 号）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        SimpleDropdownField(
                            label = "店铺类型",
                            value = type,
                            options = presetTypes.map { it to it } + listOf("__other" to "自定义"),
                            onValueChange = { type = it },
                        )
                        if (type == "__other") {
                            OutlinedTextField(
                                value = customType,
                                onValueChange = { if (it.length <= 8) customType = it },
                                label = { Text("自定义类型（最多 8 字）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        OutlinedTextField(
                            value = locationNote,
                            onValueChange = { if (it.length <= 40) locationNote = it },
                            label = { Text("位置补充（选填）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = dianpingUrl,
                            onValueChange = { dianpingUrl = it },
                            label = { Text("大众点评链接（选填）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (mode == "manual" || !poiEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = latText,
                                    onValueChange = { latText = it },
                                    label = { Text("纬度 GCJ-02") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = lngText,
                                    onValueChange = { lngText = it },
                                    label = { Text("经度 GCJ-02") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (poiEnabled) {
                                OutlinedButton(
                                    onClick = {
                                        val la = latText.toDoubleOrNull() ?: return@OutlinedButton
                                        val lo = lngText.toDoubleOrNull() ?: return@OutlinedButton
                                        resolveRoute(la, lo, "", name, address)
                                    },
                                    enabled = !resolving && latText.toDoubleOrNull() != null && lngText.toDoubleOrNull() != null,
                                ) {
                                    Text(if (resolving) "测算中…" else "按坐标自动测算步行距离")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = campusDist,
                                    onValueChange = { campusDist = it },
                                    label = { Text("校园步行（米）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = campusWalk,
                                    onValueChange = { campusWalk = it },
                                    label = { Text("步行时间（分钟）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = metroStation,
                                    onValueChange = { metroStation = it },
                                    label = { Text("地铁站（选填）") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = metroExit,
                                    onValueChange = { metroExit = it },
                                    label = { Text("出口（选填）") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = metroDist,
                                    onValueChange = { metroDist = it },
                                    label = { Text("地铁距离（米，选填）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = metroWalk,
                                    onValueChange = { metroWalk = it },
                                    label = { Text("地铁分钟（选填）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        val lat = latText.toDoubleOrNull()
                        val lng = lngText.toDoubleOrNull()
                        if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                            Text("位置预览（含学校标注）", style = MaterialTheme.typography.titleSmall)
                            ShopsMapView(
                                shops = listOf(
                                    JsonValue.ofObject(
                                        mapOf(
                                            "id" to JsonValue.ofNumber(0),
                                            "name" to JsonValue.ofString(name.ifEmpty { "推荐位置" }),
                                            "lat" to JsonValue.ofNumber(lat),
                                            "lng" to JsonValue.ofNumber(lng),
                                        ),
                                    ),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(MaterialTheme.shapes.medium),
                            )
                        }

                        OutlinedCard(shape = MaterialTheme.shapes.large) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("同时写下我的首条评价（选填）", style = MaterialTheme.typography.titleSmall)
                                    Switch(checked = withReview, onCheckedChange = { withReview = it })
                                }
                                if (withReview) {
                                    SimpleDropdownField(
                                        label = "评分",
                                        value = reviewRating.toString(),
                                        options = listOf("5" to "5 星", "4" to "4 星", "3" to "3 星", "2" to "2 星", "1" to "1 星"),
                                        onValueChange = { reviewRating = it.toIntOrNull() ?: 5 },
                                    )
                                    OutlinedTextField(
                                        value = reviewContent,
                                        onValueChange = { if (it.length <= 500) reviewContent = it },
                                        label = { Text("推荐理由 / 就餐体验（选填）") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = reviewGuests,
                                            onValueChange = { reviewGuests = it },
                                            label = { Text("就餐人数（选填）") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = reviewTotal,
                                            onValueChange = { reviewTotal = it },
                                            label = { Text("总价/元（选填）") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        error?.let { err ->
                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer)
                                    duplicateShopId?.let { dupId ->
                                        TextButton(onClick = { onNavigate(AppRoute.Shop(dupId)) }) {
                                            Text("查看已存在的店铺 #$dupId")
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val resolvedType = if (type == "__other") customType.trim() else type
                                val la = latText.toDoubleOrNull()
                                val lo = lngText.toDoubleOrNull()
                                if (name.trim().isEmpty()) { error = "请填写店铺名称"; return@Button }
                                if (resolvedType.isEmpty()) { error = "请选择店铺类型"; return@Button }
                                if (la == null || lo == null) { error = "请提供有效的地图坐标"; return@Button }
                                val body = mutableMapOf<String, JsonValue>(
                                    "name" to JsonValue.ofString(name.trim()),
                                    "address" to JsonValue.ofString(address.trim()),
                                    "location_note" to JsonValue.ofString(locationNote.trim()),
                                    "dianping_url" to JsonValue.ofString(dianpingUrl.trim()),
                                    "type" to JsonValue.ofString(resolvedType),
                                    "lat" to JsonValue.ofNumber(la),
                                    "lng" to JsonValue.ofNumber(lo),
                                    "source" to JsonValue.ofString(if (mode == "search" && selectedPoi != null) "amap_pick" else "manual"),
                                )
                                selectedPoi?.get("amap_poi_id")?.string?.takeIf { mode == "search" && it.isNotEmpty() }?.let {
                                    body["amap_poi_id"] = JsonValue.ofString(it)
                                }
                                campusDist.toDoubleOrNull()?.let { body["campus_distance_m"] = JsonValue.ofNumber(it) }
                                campusWalk.toDoubleOrNull()?.let { body["campus_walk_min"] = JsonValue.ofNumber(it) }
                                if (metroStation.trim().isNotEmpty()) {
                                    body["metro_station"] = JsonValue.ofString(metroStation.trim())
                                    body["metro_exit"] = JsonValue.ofString(metroExit.trim())
                                    metroDist.toDoubleOrNull()?.let { body["metro_distance_m"] = JsonValue.ofNumber(it) }
                                    metroWalk.toDoubleOrNull()?.let { body["metro_walk_min"] = JsonValue.ofNumber(it) }
                                }
                                if (withReview) {
                                    val rev = mutableMapOf<String, JsonValue>(
                                        "rating" to JsonValue.ofNumber(reviewRating.toDouble()),
                                        "content" to JsonValue.ofString(reviewContent.trim()),
                                    )
                                    reviewGuests.toDoubleOrNull()?.takeIf { it > 0 }?.let { rev["guests"] = JsonValue.ofNumber(it) }
                                    reviewTotal.toDoubleOrNull()?.takeIf { it >= 0 }?.let { rev["total_price"] = JsonValue.ofNumber(it) }
                                    body["initial_review"] = JsonValue.ofObject(rev)
                                }
                                saving = true
                                error = null
                                duplicateShopId = null
                                scope.launch {
                                    try {
                                        app.api.request("/api/shops", method = "POST", body = JsonValue.ofObject(body))
                                        app.postNotice(if (withReview) "店铺推荐与首条评价已提交审核" else "店铺推荐已提交审核，通过后收录")
                                        onBack()
                                    } catch (e: Exception) {
                                        error = e.message ?: "提交失败"
                                        val apiErr = e as? cn.szzxai.sytime.android.core.ApiError
                                        duplicateShopId = (apiErr?.payload?.get("existing_id")?.int ?: apiErr?.payload?.get("shop_id")?.int)?.takeIf { it > 0 }
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                            enabled = !saving && !resolving && duplicateShopId == null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (saving) "提交中…" else if (withReview) "提交推荐与首条评价" else "提交审核")
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
