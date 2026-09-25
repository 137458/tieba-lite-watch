package com.tiebalite.watch

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tiebalite.watch.data.CredentialStore
import com.tiebalite.watch.data.Credentials
import com.tiebalite.watch.localserver.BdussHttpServer
import com.tiebalite.watch.model.*
import com.tiebalite.watch.network.TiebaClient
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Ready<T>(val value: T, val refreshing: Boolean = false, val refreshError: String? = null) : LoadState<T>
    data class Failed(val message: String) : LoadState<Nothing>
}

/** Bounded LRU of payloads/jobs. Weak handles keep an observed route usable after eviction.
 * Eviction cancels work and releases its payload; a subsequent load uses the same live handle.
 */
internal class RouteLoads<K : Any, T>(private val scope: CoroutineScope, private val capacity: Int) {
    private class Entry<T>(val state: MutableStateFlow<LoadState<T>>, var job: Job? = null)
    private val entries = LinkedHashMap<K, Entry<T>>(16, 0.75f, true)
    private val handles = mutableMapOf<K, WeakReference<MutableStateFlow<LoadState<T>>>>()

    init { require(capacity > 0) }

    private fun entry(key: K): Entry<T> {
        entries[key]?.let { return it }
        handles.entries.removeAll { it.value.get() == null }
        val state = handles[key]?.get() ?: MutableStateFlow<LoadState<T>>(LoadState.Loading).also {
            handles[key] = WeakReference(it)
        }
        val entry = Entry(state)
        entries[key] = entry
        while (entries.size > capacity) {
            val oldest = entries.entries.iterator().next()
            entries.remove(oldest.key)
            oldest.value.job?.cancel()
            oldest.value.state.value = LoadState.Loading
        }
        return entry
    }

    @Synchronized
    fun state(key: K): StateFlow<LoadState<T>> = entry(key).state.asStateFlow()

    @Synchronized
    fun load(key: K, refresh: Boolean = false, block: suspend () -> T): Job {
        val entry = entry(key)
        entry.job?.takeIf { it.isActive }?.let { return it }
        val previous = entry.state.value
        if (!refresh && previous is LoadState.Ready) return Job().apply { complete() }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val value = block()
                ensureActive()
                synchronized(this@RouteLoads) {
                    if (entries[key] === entry) entry.state.value = LoadState.Ready(value)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                synchronized(this@RouteLoads) {
                    if (entries[key] === entry) entry.state.value =
                        if (previous is LoadState.Ready) previous.copy(refreshing = false, refreshError = error.message ?: "刷新失败")
                        else LoadState.Failed(error.message ?: "未知错误")
                }
            }
        }
        entry.job = job
        entry.state.value = if (previous is LoadState.Ready) previous.copy(refreshing = true, refreshError = null) else LoadState.Loading
        job.invokeOnCompletion {
            synchronized(this) {
                if (entries[key] === entry && entry.job === job) {
                    entry.job = null
                    val state = entry.state.value
                    if (state is LoadState.Ready && state.refreshing) entry.state.value = state.copy(refreshing = false)
                }
            }
        }
        job.start()
        return job
    }

    @Synchronized
    fun loadAppend(
        key: K,
        merge: (old: T, new: T) -> T,
        block: suspend (current: T?) -> T
    ): Job {
        val entry = entry(key)
        entry.job?.takeIf { it.isActive }?.let { return it }
        val previous = entry.state.value
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val currentVal = (previous as? LoadState.Ready)?.value
                val fetched = block(currentVal)
                ensureActive()
                val finalVal = if (currentVal != null) merge(currentVal, fetched) else fetched
                synchronized(this@RouteLoads) {
                    if (entries[key] === entry) entry.state.value = LoadState.Ready(finalVal)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                synchronized(this@RouteLoads) {
                    if (entries[key] === entry) entry.state.value =
                        if (previous is LoadState.Ready) previous.copy(refreshing = false, refreshError = error.message ?: "加载失败")
                        else LoadState.Failed(error.message ?: "未知错误")
                }
            }
        }
        entry.job = job
        entry.state.value = if (previous is LoadState.Ready) previous.copy(refreshing = true, refreshError = null) else LoadState.Loading
        job.invokeOnCompletion {
            synchronized(this) {
                if (entries[key] === entry && entry.job === job) {
                    entry.job = null
                    val state = entry.state.value
                    if (state is LoadState.Ready && state.refreshing) entry.state.value = state.copy(refreshing = false)
                }
            }
        }
        job.start()
        return job
    }

    @Synchronized
    fun invalidate() {
        val old = entries.values.toList()
        entries.clear() // Reject late/non-cooperative results before cancelling.
        old.forEach { it.job?.cancel() }
        handles.values.forEach { it.get()?.value = LoadState.Loading }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = CredentialStore(application)
    private val client = TiebaClient(store)

    private val _credentials = MutableStateFlow(Credentials())
    val credentials: StateFlow<Credentials> = _credentials.asStateFlow()
    private val homeLoads = RouteLoads<Unit, List<ThreadSummary>>(viewModelScope, 1)
    val home = homeLoads.state(Unit)
    private val forumsLoads = RouteLoads<Unit, List<Forum>>(viewModelScope, 1)
    val forums = forumsLoads.state(Unit)
    private val forumLoads = RouteLoads<String, ForumPage>(viewModelScope, 8)
    private val threadLoads = RouteLoads<Long, ThreadPage>(viewModelScope, 12)
    private val floorLoads = RouteLoads<Pair<Long, Long>, FloorPage>(viewModelScope, 12)
    private val _forum = MutableStateFlow<LoadState<ForumPage>>(LoadState.Loading)
    val forum = _forum.asStateFlow()
    private val _thread = MutableStateFlow<LoadState<ThreadPage>>(LoadState.Loading)
    val thread = _thread.asStateFlow()
    private val _floor = MutableStateFlow<LoadState<FloorPage>>(LoadState.Loading)
    val floor = _floor.asStateFlow()
    private var forumObserver: Job? = null
    private var threadObserver: Job? = null
    private var floorObserver: Job? = null
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _imageUrl = MutableStateFlow("")
    val imageUrl = _imageUrl.asStateFlow()
    private var signJob: Job? = null
    private var loginJob: Job? = null
    private var accountVersion = 0L

    private val server = BdussHttpServer(store, viewModelScope) {
        _message.value = "BDUSS 已接收"
    }
    val serverRunning = server.running
    val serverAddress = server.address
    val serverError = server.error

    private var homePage = 1
    private val _fontSize = MutableStateFlow(16)
    val fontSize: StateFlow<Int> = _fontSize.asStateFlow()
    private val _crownInverted = MutableStateFlow(false)
    val crownInverted: StateFlow<Boolean> = _crownInverted.asStateFlow()

    fun setFontSize(size: Int) {
        viewModelScope.launch { store.saveFontSize(size) }
    }

    fun setCrownInverted(inverted: Boolean) {
        viewModelScope.launch { store.saveCrownInverted(inverted) }
    }

    init {
        viewModelScope.launch {
            var previous: Pair<String, String>? = null
            store.credentials.collect {
                val account = it.bduss to it.stoken
                // Session metadata (TBS/CUID/UID) is not an account change.
                if (previous != null && previous != account) invalidateAccount()
                previous = account
                _credentials.value = it
            }
        }
        viewModelScope.launch {
            store.fontSize.collect { _fontSize.value = it }
        }
        viewModelScope.launch {
            store.crownInverted.collect { _crownInverted.value = it }
        }
    }

    fun forumState(name: String): StateFlow<LoadState<ForumPage>> = forumLoads.state(name)
    fun threadState(tid: Long): StateFlow<LoadState<ThreadPage>> = threadLoads.state(tid)
    fun floorState(tid: Long, pid: Long): StateFlow<LoadState<FloorPage>> = floorLoads.state(tid to pid)

    /** 路由滚动位置记忆：解决帖子/楼中楼评论看完返回后再进入又回到顶部的问题 */
    private val scrollMemory = ScrollPositionMemory()

    fun rememberedScroll(key: String): ScrollPosition? = scrollMemory.get(key)

    fun rememberScroll(key: String, position: ScrollPosition) {
        scrollMemory.save(key, position)
    }

    fun loadHome(refresh: Boolean = false, append: Boolean = false): Job {
        if (append) {
            homePage++
            return homeLoads.loadAppend(
                Unit,
                merge = { old, new ->
                    val existingIds = old.map { it.id }.toSet()
                    old + new.filter { it.id !in existingIds }
                }
            ) {
                client.personalized(homePage)
            }
        }
        if (refresh) {
            homePage++
            if (homePage > 10) homePage = 1
        }
        return homeLoads.load(Unit, refresh) { client.personalized(homePage) }
    }
    fun loadForums(refresh: Boolean = false) = forumsLoads.load(Unit, refresh) { client.followedForums() }
    fun loadForum(name: String, refresh: Boolean = false, append: Boolean = false): Job {
        forumObserver?.cancel()
        val state = forumState(name)
        _forum.value = state.value
        forumObserver = viewModelScope.launch { state.collect { _forum.value = it } }
        return if (append) {
            forumLoads.loadAppend(
                name,
                merge = { old, new ->
                    val combined = (old.threads + new.threads).distinctBy { it.id }
                    old.copy(threads = combined, hasMore = new.hasMore, currentPage = new.currentPage)
                }
            ) { current ->
                val pageToLoad = if (current != null) current.currentPage + 1 else 1
                client.forum(name, pageToLoad).copy(currentPage = pageToLoad)
            }
        } else {
            forumLoads.load(name, refresh) { client.forum(name, 1).copy(currentPage = 1) }
        }
    }
    fun loadThread(tid: Long, refresh: Boolean = false, append: Boolean = false): Job {
        threadObserver?.cancel()
        val state = threadState(tid)
        _thread.value = state.value
        threadObserver = viewModelScope.launch { state.collect { _thread.value = it } }
        return if (append) {
            threadLoads.loadAppend(
                tid,
                merge = { old, new ->
                    val combined = (old.posts + new.posts).distinctBy { it.id }.takeLast(150)
                    old.copy(posts = combined, hasMore = new.hasMore, currentPage = new.currentPage)
                }
            ) { current ->
                val pageToLoad = if (current != null) current.currentPage + 1 else 1
                client.thread(tid, pageToLoad).copy(currentPage = pageToLoad)
            }
        } else {
            threadLoads.load(tid, refresh) { client.thread(tid, 1).copy(currentPage = 1) }
        }
    }
    fun loadFloor(tid: Long, pid: Long, refresh: Boolean = false, append: Boolean = false): Job {
        floorObserver?.cancel()
        val state = floorState(tid, pid)
        _floor.value = state.value
        floorObserver = viewModelScope.launch { state.collect { _floor.value = it } }
        return if (append) {
            floorLoads.loadAppend(
                tid to pid,
                merge = { old, new ->
                    val combined = (old.posts + new.posts).distinctBy { it.id }.takeLast(100)
                    old.copy(posts = combined, hasMore = new.hasMore, currentPage = new.currentPage)
                }
            ) { current ->
                val pageToLoad = if (current != null) current.currentPage + 1 else 1
                client.floor(tid, pid, pageToLoad).copy(currentPage = pageToLoad)
            }
        } else {
            floorLoads.load(tid to pid, refresh) { client.floor(tid, pid, 1).copy(currentPage = 1) }
        }
    }
    fun verifyLogin(): Job {
        loginJob?.takeIf { it.isActive }?.let { return it }
        val version = accountVersion
        return viewModelScope.launch {
            try {
                val result = client.login()
                ensureActive()
                if (version == accountVersion) _message.value = "已登录：${result.user.label}"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (version == accountVersion) _message.value = error.message ?: "登录失败"
            }
        }.also { loginJob = it }
    }
    fun signAll() {
        if (signJob?.isActive == true) return
        val version = accountVersion
        signJob = viewModelScope.launch {
            _message.value = "正在签到…"
            try {
                val result = client.signAll()
                ensureActive()
                if (version == accountVersion) {
                    _message.value = "签到完成：${result.succeeded}/${result.total}，失败 ${result.failed}"
                    loadForums(refresh = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (version == accountVersion) _message.value = error.message ?: "签到失败"
            }
        }
    }
    fun toggleServer() = server.toggle()
    fun clearCredentials() = viewModelScope.launch {
        server.stop()
        invalidateAccount()
        store.clear()
        _message.value = "登录信息已清除"
    }
    fun showImage(url: String) { _imageUrl.value = url }
    fun clearMessage() { _message.value = null }
    fun address(): String = serverAddress.value

    private fun invalidateAccount() {
        accountVersion++
        homeLoads.invalidate(); forumsLoads.invalidate(); forumLoads.invalidate(); threadLoads.invalidate(); floorLoads.invalidate()
        signJob?.cancel(); loginJob?.cancel()
        signJob = null; loginJob = null
        _forum.value = LoadState.Loading; _thread.value = LoadState.Loading; _floor.value = LoadState.Loading
        _imageUrl.value = ""
        _message.value = null
        // 换账号后内容与分页都变了，位置记忆一并作废，避免复位到不存在的项
        scrollMemory.clear()
    }

    override fun onCleared() { server.stop(); super.onCleared() }
}
