package ua.teleportal.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.widget.FrameLayout
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.GridLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.Executors

class ShowsActivity : Activity() {
    private val bg = Color.rgb(8, 12, 25)
    private val panel = Color.rgb(20, 31, 53)
    private val accent = Color.rgb(20, 205, 235)

    private data class Genre(val title: String, val slug: String, val count: Int)
    private data class CatalogItem(val url: String, val title: String, val imageUrl: String)

    private val imageExecutor = Executors.newFixedThreadPool(3)
    private val imageCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val diskCacheLock = Any()
    private val maxDiskCacheBytes = 100L * 1024L * 1024L
    private val genres = listOf(
        Genre("Реалити", "realiti", 35), Genre("Юмор", "gumor", 19),
        Genre("Игры", "igry", 19), Genre("Семья и социальные истории", "simya-ta-sotsialni-istoriyi", 16),
        Genre("Отношения и знакомства", "stosunky-ta-znaiomstvo", 14),
        Genre("Кулинарные шоу", "kulinarni-shou", 11), Genre("Расследования", "rozsliduvannya", 11),
        Genre("Викторины", "viktoryny", 10), Genre("Ток-шоу", "tokshou", 9),
        Genre("Приключения", "prygody", 9), Genre("Путешествия", "podorozhi", 9),
        Genre("Мода и трансформации", "moda-ta-transformatsiyi", 5),
        Genre("Талант-шоу", "talant-shou", 5), Genre("Мистика", "mistyka", 2),
        Genre("Документальные циклы", "dokumentalni-tsykly", 2), Genre("Спецпроекты", "spetsproyekty", 2)
    )

    private lateinit var root: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var webView: WebView
    private var currentUrl = "https://teleportal.ua/ru/show"
    private val backStack = ArrayList<String>()
    private var showAllRequested = false
    private var refreshAfterReturn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val container = FrameLayout(this)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 24, 36, 28)
            setBackgroundColor(bg)
        }
        scroll.addView(root)
        container.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(container)

        root.addView(TextView(this).apply {
            text = "TELEPORTAL  TV  •  ШОУ"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
        })
        root.addView(TextView(this).apply {
            text = "КАТАЛОГ ШОУ И ПЕРЕДАЧ"
            textSize = 13f
            setTextColor(accent)
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(2, 2, 0, 12)
        })
        status = TextView(this).apply {
            text = "Выберите жанр или откройте все шоу"
            textSize = 15f
            setTextColor(Color.rgb(190, 205, 225))
            setPadding(0, 8, 0, 20)
        }
        root.addView(status)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)

        webView = WebView(this).apply {
            // A real viewport lets lazy-loaded thumbnails enter the visible area.
            alpha = 0.01f
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onItems(json: String) { runOnUiThread { showItems(json) } }
            }, "ShowsBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.postDelayed({
                        if (isFinishing || isDestroyed) return@postDelayed
                        val script = """
                            (async function() {
                              // Scroll through the page to trigger lazy loading and IntersectionObserver.
                              const step = Math.max(300, Math.floor(window.innerHeight * 0.7));
                              const maxY = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                              for (let y = 0; y <= maxY; y += step) {
                                window.scrollTo(0, y);
                                await new Promise(resolve => setTimeout(resolve, 180));
                              }
                              window.scrollTo(0, 0);
                              await new Promise(resolve => setTimeout(resolve, 350));
                              const parseLd = doc => {
                                const roots = [];
                                for (const s of Array.from(doc.querySelectorAll('script[type="application/ld+json"]'))) {
                                  try { roots.push(JSON.parse(s.textContent)); } catch (_) {}
                                }
                                const out = [];
                                const visit = value => {
                                  if (!value) return;
                                  if (Array.isArray(value)) { value.forEach(visit); return; }
                                  if (typeof value !== 'object') return;
                                  out.push(value);
                                  if (value['@graph']) visit(value['@graph']);
                                };
                                roots.forEach(visit);
                                return out;
                              };
                              const types = value => (Array.isArray(value) ? value : [value]).map(type =>
                                String(type || '').split('/').pop().toLowerCase());
                              const currentPath = location.pathname.replace(/\/+$/, '');
                              const depth = path => path.split('/').filter(Boolean).length;
                              const absolute = value => {
                                try {
                                  const u = new URL(value, location.href);
                                  return u.protocol === 'https:' && u.hostname.endsWith('teleportal.ua') ? u.href : '';
                                } catch (_) { return ''; }
                              };
                              const isDirectEpisode = url => {
                                if (!url) return false;
                                const path = new URL(url).pathname.replace(/\/+$/, '');
                                const currentDepth = depth(currentPath);
                                // Genre pages are virtual filters: their show URLs are not
                                // nested beneath /realiti or /gumor, but are one level deeper
                                // under /show/<channel>/<show>.
                                const isGenrePage = currentDepth === 3 && currentPath.startsWith('/ru/show/');
                                return depth(path) === currentDepth + 1 &&
                                  (isGenrePage || path.startsWith(currentPath + '/'));
                              };
                              let items = [];
                              const pageDepth = depth(currentPath);
                              // ItemList contains episode links only on an actual season page.
                              // Genre and show pages contain show/season cards and must use
                              // their own direct DOM links instead.
                              const seasonLists = pageDepth >= 5 ? parseLd(document).filter(node =>
                                types(node['@type']).includes('itemlist') && Array.isArray(node.itemListElement)) : [];
                              const candidates = seasonLists.map(seasonList => seasonList.itemListElement.map(entry => {
                                const obj = entry && (entry.item || entry);
                                const raw = obj && (obj['@id'] || obj.url);
                                const url = absolute(raw);
                                const title = String((obj && (obj.name || obj.title)) || (entry && entry.name) || '').trim();
                                return {url, title, imageUrl: ''};
                              }).filter(item => isDirectEpisode(item.url)));
                              let children = candidates.sort((x, y) => y.length - x.length)[0] || [];
                              // If structured data is absent or malformed, use the season's
                              // own direct episode links as a safe fallback.
                              if (!children.length) {
                                children = Array.from(document.querySelectorAll('a[href]')).map(a => ({
                                  url: absolute(a.href),
                                  title: (a.innerText || a.getAttribute('title') || a.getAttribute('aria-label') || '').trim(),
                                  imageUrl: ''
                                })).filter(item => isDirectEpisode(item.url));
                              }
                              if (children.length && pageDepth >= 5) {
                                const hydrated = await Promise.all(children.map(async item => {
                                  try {
                                    const response = await fetch(item.url, {credentials:'same-origin'});
                                    if (!response.ok) return item;
                                    const html = await response.text();
                                    const doc = new DOMParser().parseFromString(html, 'text/html');
                                    const nodes = parseLd(doc);
                                    const episode = nodes.find(node => types(node['@type']).includes('tvepisode'));
                                    const video = nodes.find(node => types(node['@type']).includes('videoobject'));
                                    const thumbnail = video && video.thumbnailUrl;
                                    const image = Array.isArray(thumbnail) ? thumbnail[0] : thumbnail;
                                    return {
                                      url: item.url,
                                      title: item.title || String((episode && episode.name) || '').trim(),
                                      imageUrl: absolute(image)
                                    };
                                  } catch (_) { return item; }
                                }));
                                items = hydrated;
                              } else {
                                // Keep the existing link-based catalogue extraction for genres and shows.
                                const links = Array.from(document.querySelectorAll('a[href]'));
                                const usable = value => {
                                  if (!value) return '';
                                  const candidate = String(value).trim().split(',')[0].trim().split(/\s+/)[0];
                                  if (!candidate || /^(data:|blob:|about:)/i.test(candidate)) return '';
                                  if (/(placeholder|no[-_]?image|transparent|spacer|blank\.gif)/i.test(candidate)) return '';
                                  return candidate;
                                };
                                const fromSet = value => {
                                  if (!value) return '';
                                  const parts = String(value).split(',');
                                  for (let i = parts.length - 1; i >= 0; i--) {
                                    const candidate = usable(parts[i].trim().split(/\s+/)[0]);
                                    if (candidate) return candidate;
                                  }
                                  return '';
                                };
                                items = links.map(a => {
                                  try {
                                    const card = a.closest('article, li, [class*="card"], [class*="item"]');
                                    const scope = card || a;
                                    const images = Array.from(scope.querySelectorAll('img, picture source'));
                                    let imageUrl = '';
                                    for (const img of images) {
                                      const candidates = [
                                        img.getAttribute('data-src'), img.getAttribute('data-original'),
                                        img.getAttribute('data-lazy-src'), img.getAttribute('data-fallback-src'),
                                        fromSet(img.getAttribute('data-srcset')), fromSet(img.getAttribute('srcset')),
                                        img.getAttribute('src'), img.currentSrc
                                      ];
                                      for (const candidate of candidates) {
                                        imageUrl = usable(candidate);
                                        if (imageUrl) break;
                                      }
                                      if (imageUrl) break;
                                    }
                                    if (!imageUrl && card) {
                                      const nodes = [card, ...card.querySelectorAll('*')];
                                      for (const node of nodes) {
                                        const bg = window.getComputedStyle(node).backgroundImage;
                                        const match = bg && bg.match(/url\(["']?(.*?)["']?\)/);
                                        imageUrl = match ? usable(match[1]) : '';
                                        if (imageUrl) break;
                                      }
                                    }
                                    try { if (imageUrl) imageUrl = new URL(imageUrl, document.baseURI).href; }
                                    catch (_) { imageUrl = ''; }
                                    const firstImage = images.length ? images[0] : null;
                                    const title = (a.innerText || a.getAttribute('aria-label') ||
                                      a.getAttribute('title') || (firstImage ? firstImage.getAttribute('alt') : '') || '').trim();
                                    return {url:a.href, title, imageUrl};
                                  } catch (_) {
                                    return {url:a.href, title:(a.innerText || '').trim(), imageUrl:''};
                                  }
                                });
                              }
                              // Fill show logos from each show's own page, and season cards
                              // from the first episode's real VideoObject thumbnail.
                              const getImageValue = value => {
                                if (Array.isArray(value)) {
                                  for (const entry of value) {
                                    const found = getImageValue(entry);
                                    if (found) return found;
                                  }
                                  return '';
                                }
                                if (typeof value === 'string') return absolute(value);
                                if (value && typeof value === 'object') return absolute(value.url || value.contentUrl || value['@id'] || '');
                                return '';
                              };
                              const getMetaImage = doc =>
                                absolute((doc.querySelector('meta[property="og:image"]') || {}).content ||
                                  (doc.querySelector('meta[name="twitter:image"]') || {}).content || '');
                              const getFirstEpisodeUrl = doc => {
                                const lists = parseLd(doc).filter(node =>
                                  types(node['@type']).includes('itemlist') && Array.isArray(node.itemListElement));
                                for (const node of lists) {
                                  for (const entry of node.itemListElement) {
                                    const obj = entry && (entry.item || entry);
                                    const url = absolute(obj && (obj['@id'] || obj.url));
                                    if (url) return url;
                                  }
                                }
                                const link = Array.from(doc.querySelectorAll('a[href]')).find(a =>
                                  /\/(vypusk|vipusk|episode)[-\/]/i.test(new URL(a.href).pathname));
                                return link ? absolute(link.href) : '';
                              };
                              const fetchDoc = async url => {
                                const response = await fetch(url, {credentials:'same-origin'});
                                if (!response.ok) return null;
                                return new DOMParser().parseFromString(await response.text(), 'text/html');
                              };
                              if (pageDepth === 3 && currentPath.startsWith('/ru/show/')) {
                                items = await Promise.all(items.map(async item => {
                                  try {
                                    const doc = await fetchDoc(item.url);
                                    if (!doc) return item;
                                    const nodes = parseLd(doc);
                                    const series = nodes.find(node => types(node['@type']).some(t =>
                                      ['tvseries','creativework','tvshow'].includes(t)));
                                    const logo = series && (series.logo || series.image);
                                    const imageUrl = getImageValue(logo) || getMetaImage(doc);
                                    return {...item, imageUrl};
                                  } catch (_) { return item; }
                                }));
                              } else if (pageDepth === 4 && currentPath.startsWith('/ru/show/')) {
                                items = await Promise.all(items.map(async item => {
                                  try {
                                    const seasonDoc = await fetchDoc(item.url);
                                    if (!seasonDoc) return item;
                                    const firstEpisodeUrl = getFirstEpisodeUrl(seasonDoc);
                                    if (!firstEpisodeUrl) return {...item, imageUrl:getMetaImage(seasonDoc)};
                                    const episodeDoc = await fetchDoc(firstEpisodeUrl);
                                    if (!episodeDoc) return {...item, imageUrl:getMetaImage(seasonDoc)};
                                    const video = parseLd(episodeDoc).find(node =>
                                      types(node['@type']).includes('videoobject'));
                                    const imageUrl = getImageValue(video && video.thumbnailUrl) ||
                                      getMetaImage(seasonDoc);
                                    return {...item, imageUrl};
                                  } catch (_) { return item; }
                                }));
                              }
                              if (window.ShowsBridge) {
                                const ldCount = document.querySelectorAll('script[type="application/ld+json"]').length;
                                const listCount = seasonLists.length;
                                const fallbackCount = children.length;
                                // Render catalogue first; post diagnostics last so showItems()
                                ShowsBridge.onItems(JSON.stringify(items));
                              }
                            })();
                        """.trimIndent()
                        view.evaluateJavascript(script, null)
                    }, 1200)
                }            }
            loadUrl(currentUrl)
        }
        // Keep the hidden WebView behind the visible catalogue UI.
        // A full-screen WebView placed above the ScrollView can intercept remote/touch input.
        container.addView(webView, 0, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        showRootGenres()
        root.isFocusableInTouchMode = true
        root.requestFocus()
    }

    override fun onPause() {
        super.onPause()
        refreshAfterReturn = true
    }

    override fun onResume() {
        super.onResume()
        if (refreshAfterReturn && ::webView.isInitialized && !isFinishing) {
            refreshAfterReturn = false
            webView.reload()
        }
    }

    private fun showRootGenres() {
        list.removeAllViews()
        addButton(list, "Все шоу") {
            showAllRequested = true
            status.text = "Загружаем все передачи…"
            list.removeAllViews()
            addButton(list, "← Назад к жанрам") { showAllRequested = false; showRootGenres() }
            webView.reload()
        }
        list.addView(TextView(this).apply {
            text = "ЖАНРЫ"
            textSize = 15f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 20, 0, 10)
        })
        val grid = GridLayout(this).apply { columnCount = 4; useDefaultMargins = false }
        genres.forEach { genre ->
            val card = TextView(this).apply {
                text = genre.title
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(14, 14, 14, 14)
                setBackgroundColor(panel)
                isFocusable = true
                isFocusableInTouchMode = true
                setOnFocusChangeListener { v, focused ->
                    v.setBackgroundColor(if (focused) accent else panel)
                    (v as TextView).setTextColor(if (focused) Color.BLACK else Color.WHITE)
                }
                setOnClickListener { navigate("https://teleportal.ua/ru/show/${genre.slug}") }
            }
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply { width = 0; height = 190; setMargins(7, 7, 7, 7) }
            grid.addView(card, lp)
        }
        list.addView(grid)
    }

    private fun navigate(url: String) {
        if (url == currentUrl) return
        showAllRequested = false
        backStack.add(currentUrl)
        currentUrl = url
        status.text = "Загружаем каталог…"
        list.removeAllViews()
        addButton(list, "← Назад") { goBack() }
        webView.loadUrl(url)
    }

    private fun goBack() {
        if (backStack.isEmpty()) { finish(); return }
        currentUrl = backStack.removeAt(backStack.lastIndex)
        showAllRequested = false
        status.text = "Загружаем каталог…"
        list.removeAllViews()
        addButton(list, "← Назад") { goBack() }
        if (currentUrl == "https://teleportal.ua/ru/show") showRootGenres()
        webView.loadUrl(currentUrl)
    }

    private fun showItems(json: String) {
        if (currentUrl == "https://teleportal.ua/ru/show" && !showAllRequested) return
        val items = LinkedHashMap<String, CatalogItem>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val url = item.optString("url").trim()
                val uri = android.net.Uri.parse(url)
                val path = uri.path.orEmpty().trimEnd('/')
                if (!uri.host.orEmpty().endsWith("teleportal.ua") || !path.startsWith("/ru/show/")) continue
                val currentPath = android.net.Uri.parse(currentUrl).path.orEmpty().trimEnd('/')
                if (path == currentPath) continue

                // Показываем только непосредственный следующий уровень каталога:
                // жанр -> шоу (4 сегмента), шоу -> сезон, сезон -> выпуск.
                // На странице "Все шоу" ссылки на карточки имеют 4 сегмента.
                val pathDepth = path.split('/').filter { it.isNotBlank() }.size
                val currentDepth = currentPath.split('/').filter { it.isNotBlank() }.size
                val expectedDepth = if (currentPath == "/ru/show") 4 else currentDepth + 1
                // For nested navigation, accept only direct children of the current page.
                // Depth alone also admits episodes from unrelated shows elsewhere on the site.
                val isGenrePage = currentPath.startsWith("/ru/show/") &&
                    currentDepth == 3
                val isDirectChild = if (currentPath == "/ru/show" || isGenrePage) {
                    // Genre pages are virtual categories; their show URLs are not
                    // children of /realiti, /gumor, etc. Match the next catalogue level.
                    pathDepth == expectedDepth
                } else {
                    path.startsWith("$currentPath/") && pathDepth == expectedDepth
                }
                if (!isDirectChild) continue

                val title = item.optString("title").replace(Regex("\\s+"), " ").trim()
                val imageUrl = item.optString("imageUrl").trim()
                if (title.isNotBlank()) items.putIfAbsent(url, CatalogItem(url, title, imageUrl))
            }
        } catch (_: Exception) { }

        if (currentUrl == "https://teleportal.ua/ru/show") {
            status.text = "Все передачи"
        } else {
            status.text = ""
        }
        list.removeAllViews()
        addButton(list, "← Назад") { goBack() }
        if (items.isEmpty()) {
            status.text = "Пока нет доступных элементов"
            addButton(list, "Открыть страницу Teleportal") {
                startActivity(Intent(this, ChannelWebActivity::class.java)
                    .putExtra(ChannelWebActivity.EXTRA_URL, currentUrl))
            }
            return
        }

        val grid = GridLayout(this).apply { columnCount = 4; useDefaultMargins = false }
        items.forEach { (_, item) ->
            val path = android.net.Uri.parse(item.url).path.orEmpty().lowercase()
            val last = android.net.Uri.parse(item.url).lastPathSegment.orEmpty().lowercase()
            val isEpisode = last.contains("vypusk") || last.contains("vipusk") ||
                last.contains("episode") || path.contains("/vypusk-") || path.contains("/vipusk-")
            val watched = isEpisode && getSharedPreferences("watch_progress", MODE_PRIVATE)
                .getBoolean("watched_${item.url.hashCode()}", false)
            addCatalogItem(grid, item, watched) {
                if (isEpisode) {
                    startActivity(Intent(this, ChannelWebActivity::class.java)
                        .putExtra(ChannelWebActivity.EXTRA_URL, item.url)
                        .putExtra(ChannelWebActivity.EXTRA_EPISODE_URL, item.url))
                } else navigate(item.url)
            }
        }
        list.addView(grid)
    }


    private fun addCatalogItem(parent: GridLayout, item: CatalogItem, watched: Boolean, action: () -> Unit) {
        val density = resources.displayMetrics.density
        val dp: (Int) -> Int = { value -> (value * density).toInt() }
        // Four columns: calculate a 16:9 thumbnail area from the real available width.
        val innerWidth = (resources.displayMetrics.widthPixels - dp(72) - dp(56)) / 4 - dp(16)
        val thumbnailHeight = (innerWidth.coerceAtLeast(dp(100)) * 9) / 16
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(panel)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnFocusChangeListener { v, focused -> v.setBackgroundColor(if (focused) Color.rgb(35, 65, 91) else panel) }
            setOnClickListener { action() }
        }
        val thumbnail = ImageView(this).apply {
            // Fit the complete artwork inside a 16:9 frame instead of cropping faces.
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(12, 20, 35))
            contentDescription = item.title
        }
        card.addView(thumbnail, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, thumbnailHeight))
        val label = TextView(this).apply {
            text = (if (watched) "✓  " else "") + item.title
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(if (watched) Color.rgb(70, 220, 170) else Color.WHITE)
            maxLines = 2
            setPadding(dp(8), dp(10), dp(8), dp(8))
        }
        card.addView(label, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(66)))
        val cardHeight = thumbnailHeight + dp(66) + dp(16)
        val lp = GridLayout.LayoutParams(
            GridLayout.spec(GridLayout.UNDEFINED, 1f),
            GridLayout.spec(GridLayout.UNDEFINED, 1f)
        ).apply { width = 0; height = cardHeight; setMargins(dp(7), dp(7), dp(7), dp(7)) }
        parent.addView(card, lp)
        if (item.imageUrl.isNotBlank()) loadThumbnail(item.imageUrl, thumbnail)
    }

    private fun thumbnailCacheFile(imageUrl: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(imageUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val directory = File(cacheDir, "show_thumbnails")
        if (!directory.exists()) directory.mkdirs()
        return File(directory, "$digest.img")
    }

    private fun trimThumbnailCache() {
        synchronized(diskCacheLock) {
            val directory = File(cacheDir, "show_thumbnails")
            val files = directory.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxDiskCacheBytes) return
            for (file in files.sortedBy { it.lastModified() }) {
                if (total <= maxDiskCacheBytes) break
                val size = file.length()
                if (file.delete()) total -= size
            }
        }
    }

    private fun loadThumbnail(imageUrl: String, target: ImageView) {
        val cached = imageCache.get(imageUrl)
        if (cached != null) {
            target.setImageBitmap(cached)
            return
        }
        target.tag = imageUrl
        imageExecutor.execute {
            var bitmap: Bitmap? = null
            try {
                val diskFile = thumbnailCacheFile(imageUrl)
                synchronized(diskCacheLock) {
                    if (diskFile.exists()) {
                        bitmap = BitmapFactory.decodeFile(diskFile.absolutePath)
                        if (bitmap != null) diskFile.setLastModified(System.currentTimeMillis())
                        else diskFile.delete()
                    }
                }
                if (bitmap == null) {
                    val connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 10000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                        setRequestProperty("Referer", "https://teleportal.ua/")
                        setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    }
                    try {
                        connection.inputStream.use { input ->
                            val bytes = input.readBytes()
                            if (bytes.size <= 15 * 1024 * 1024) {
                                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bitmap != null) {
                                    synchronized(diskCacheLock) {
                                        FileOutputStream(diskFile).use { it.write(bytes) }
                                    }
                                }
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                    trimThumbnailCache()
                }
                bitmap?.let { imageCache.put(imageUrl, it) }
            } catch (_: Exception) { }
            val result = bitmap
            if (result != null) runOnUiThread {
                if (target.tag == imageUrl) target.setImageBitmap(result)
            }
        }
    }

    private fun addButton(parent: LinearLayout, title: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = title
            textSize = 17f
            minHeight = 58
            isAllCaps = false
            gravity = Gravity.CENTER_VERTICAL
            setPadding(22, 8, 22, 8)
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(panel))
            setOnFocusChangeListener { view, focused ->
                view.setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (focused) accent else panel))
                (view as Button).setTextColor(if (focused) Color.BLACK else Color.WHITE)
            }
            setOnClickListener { action() }
            isFocusable = true
            isFocusableInTouchMode = true
        }
        parent.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 7 })
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.removeJavascriptInterface("ShowsBridge")
            webView.destroy()
        }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() { goBack() }
}
