package fr.leplateau.fabrique

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.graphics.*
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.media.*
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import android.view.Surface
import android.view.ViewGroup
import android.webkit.*
import androidx.webkit.WebViewAssetLoader
import fr.leplateau.coeur.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Salle de rendu : une WebView neuve à chaque usage, posée sur un écran virtuel privé.
 * Elle n'a ni réseau, ni fichiers, ni accès au serveur MCP ; seul un petit pont lui permet de rendre ses images.
 */
class Salle(private val ctx: Context) {
    private val verrou = Mutex()
    private val fil = HandlerThread("plateau-capture").apply { start() }
    private val main = Handler(fil.looper)

    suspend fun <T> avec(w: Int, h: Int, bloc: suspend Poste.() -> T): T = verrou.withLock {
        try { ouvrir(w, h, bloc) } catch (e: PlantageRendu) {
            android.util.Log.w("plateau", "affichage relancé : ${e.message}"); System.gc(); delay(4000); ouvrir(w, h, bloc)
        }
    }

    private suspend fun <T> ouvrir(w: Int, h: Int, bloc: suspend Poste.() -> T): T {
        val poste = withContext(Dispatchers.Main) { Poste(w, h) }
        return try {
            withTimeoutOrNull(120_000) { poste.pret.await() } ?: throw ErreurRendu("la salle de rendu ne s'ouvre pas")
            poste.bloc()
        } finally { withContext(NonCancellable + Dispatchers.Main) { poste.fermer() } }
    }

    inner class Poste(val w: Int, val h: Int) {
        val pret = CompletableDeferred<Unit>()
        private val attentes = ConcurrentHashMap<String, CompletableDeferred<JsonObject>>()
        private val n = AtomicInteger()
        @Volatile var surTrame: ((ByteArray, Boolean) -> Unit)? = null
        @Volatile var surAvance: ((Float) -> Unit)? = null
        /** Images de l'écran virtuel (moteur B). Hors capture, elles sont simplement jetées. */
        private val images = Channel<Image>(Channel.UNLIMITED)
        @Volatile private var capture = false
        private val lecteur = ImageReader.newInstance(w, h + BANDE, PixelFormat.RGBA_8888, 5, HardwareBuffer.USAGE_CPU_READ_OFTEN or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        private val ecran = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).createVirtualDisplay("plateau", w, h + BANDE, 160, lecteur.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
        private val scene: Presentation
        private val web: WebView

        init {
            lecteur.setOnImageAvailableListener({ r ->
                val im = runCatching { r.acquireNextImage() }.getOrNull() ?: return@setOnImageAvailableListener
                if (!capture || images.trySend(im).isFailure) im.close()
            }, main)
            scene = Presentation(ctx, ecran.display, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            web = creerWeb(scene.context)
            scene.setContentView(web, ViewGroup.LayoutParams(w, h + BANDE))
            scene.show()
            web.loadUrl("https://$HOTE/scene/index.html")
        }

        @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
        private fun creerWeb(c: Context) = WebView(c).apply {
            settings.apply {
                javaScriptEnabled = true; allowFileAccess = false; allowContentAccess = false; domStorageEnabled = false
                cacheMode = WebSettings.LOAD_NO_CACHE; textZoom = 100; useWideViewPort = false; loadWithOverviewMode = false
                setGeolocationEnabled(false); javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false); mediaPlaybackRequiresUserGesture = true
            }
            isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
            setInitialScale(100)
            val assets = WebViewAssetLoader.Builder().setDomain(HOTE).addPathHandler("/scene/", WebViewAssetLoader.PathHandler { p ->
                runCatching { WebResourceResponse(mime(p), if (p.endsWith("woff2")) null else "utf-8", ctx.assets.open("scene/$p")) }.getOrNull()
            }).build()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse =
                    assets.shouldInterceptRequest(r.url) ?: WebResourceResponse("text/plain", "utf-8", 403, "interdit", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { echouer(PlantageRendu("le moteur d'affichage a planté, sans doute faute de mémoire")); return true }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean { if (fr.leplateau.BuildConfig.DEBUG) android.util.Log.d("plateau-scene", "${m.message()} (${m.lineNumber()})"); return true }
                override fun onJsAlert(v: WebView?, u: String?, m: String?, r: JsResult): Boolean { r.cancel(); return true }
            }
            addJavascriptInterface(Pont(), "Regie")
        }

        @Volatile private var panne: ErreurRendu? = null
        private fun echouer(e: ErreurRendu) { panne = e; pret.completeExceptionally(e); attentes.values.forEach { it.completeExceptionally(e) } }

        inner class Pont {
            @JavascriptInterface fun message(s: String) {
                val o = lireObjet(s) ?: return
                if (o.boo("pret") == true) pret.complete(Unit)
                o.dbl("avance")?.let { surAvance?.invoke(it.toFloat()) }
                val id = o.txt("id") ?: return
                attentes.remove(id)?.let { if (o.boo("ok") == true) it.complete(o.obj("r") ?: JsonObject(emptyMap())) else it.completeExceptionally(ErreurRendu(o.txt("erreur") ?: "erreur inconnue")) }
            }
            @JavascriptInterface fun trame(b64: String, cle: Boolean, ts: Double) { surTrame?.invoke(Base64.decode(b64, Base64.DEFAULT), cle) }
        }

        suspend fun executer(nom: String, args: JsonObject, delaiMs: Long = 60_000): JsonObject {
            val id = "c${n.incrementAndGet()}-${System.nanoTime()}"; val d = CompletableDeferred<JsonObject>(); attentes[id] = d; panne?.let { throw it }
            withContext(Dispatchers.Main) { web.evaluateJavascript("Moteur.executer('$id','$nom',${args.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")})", null) }
            return try { withTimeout(delaiMs) { d.await() } } catch (e: TimeoutCancellationException) { throw ErreurRendu("trop lent : « $nom » n'a pas répondu en ${delaiMs / 1000} s (boucle infinie ou scène trop lourde)") } finally { attentes.remove(id) }
        }

        suspend fun charger(p: Projet) { executer("charger", p.json(), 90_000) }

        /** Attend l'image dont le témoin binaire vaut v. */
        suspend fun capturer(scene: Int, i: Int): Image {
            capture = true
            repeat(3) {
                val v = executer("image", buildJsonObject { put("scene", scene); put("i", i); put("ips", IPS) }, 30_000).ent("v")!!
                val im = withTimeoutOrNull(2500) { var bonne: Image? = null; while (bonne == null) { val c = images.receive(); if (temoin(c) == v) bonne = c else c.close() }; bonne }
                if (im != null) return im
                withContext(Dispatchers.Main) { web.invalidate() }
            }
            throw ErreurRendu("capture impossible : l'écran virtuel ne se met plus à jour")
        }
        private fun temoin(im: Image): Int { val p = im.planes[0]; var v = 0; for (b in 0 until 16) { val o = (h + 8) * p.rowStride + (b * 16 + 8) * p.pixelStride; if (p.buffer.get(o).toInt() and 0xff > 128) v = v or (1 shl b) }; return v }

        fun fermer() {
            capture = false; runCatching { scene.dismiss() }; runCatching { web.destroy() }; runCatching { ecran.release() }
            while (true) { (images.tryReceive().getOrNull() ?: break).close() }
            main.post { runCatching { lecteur.close() } }
            attentes.values.forEach { it.cancel() }
        }
    }

    companion object {
        const val BANDE = 16
        const val HOTE = "appassets.androidplatform.net"
        private fun mime(p: String) = when (p.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; "woff2" -> "font/woff2"; else -> "application/octet-stream" }
    }
}

/** Moteur A : WebCodecs dans la page, image par image. */
suspend fun Salle.Poste.rendreA(s: ScenePrete, r: ScenesRendues, avance: (Float) -> Unit) = withContext(Dispatchers.IO) {
    r.Ecrivain(s.numero).use { e ->
        surTrame = { b, cle -> e.trame(b, cle) }; surAvance = avance
        try { executer("encoder", buildJsonObject { put("scene", s.numero); put("ips", IPS); put("debit", DEBIT) }, 120_000L + s.images * 2500L) } finally { surTrame = null; surAvance = null }
        e.valider(s.images)
    }
}

/** Moteur B : l'écran virtuel est capturé puis encodé par MediaCodec. */
suspend fun Salle.Poste.rendreB(s: ScenePrete, r: ScenesRendues, avance: (Float) -> Unit) = withContext(Dispatchers.IO) {
    val f = MediaFormat.createVideoFormat("video/avc", w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, DEBIT); setInteger(MediaFormat.KEY_FRAME_RATE, IPS); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
    }
    val codec = MediaCodec.createEncoderByType("video/avc")
    var surface: Surface? = null; var precedente: Image? = null
    try {
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); surface = codec.createInputSurface(); codec.start()
        val info = MediaCodec.BufferInfo()
        r.Ecrivain(s.numero).use { e ->
            var tete = ByteArray(0)
            fun vider(fin: Boolean): Boolean {
                while (true) {
                    val k = codec.dequeueOutputBuffer(info, if (fin) 10_000 else 0)
                    if (k == MediaCodec.INFO_TRY_AGAIN_LATER) return false
                    if (k < 0) continue
                    val b = ByteArray(info.size); codec.getOutputBuffer(k)!!.apply { position(info.offset); get(b) }
                    val cfg = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0; val cle = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                    if (cfg) tete = b else if (info.size > 0) e.trame(if (cle && H264.entetes(b) == null) tete + b else b, cle)
                    codec.releaseOutputBuffer(k, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                }
            }
            val source = Rect(0, 0, w, h)
            for (i in 0 until s.images) {
                ensureActive()
                val im = capturer(s.numero, i)
                val hb = im.hardwareBuffer!!; val bmp = Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB))!!
                val c = surface!!.lockHardwareCanvas(); c.drawBitmap(bmp, source, source, null); surface!!.unlockCanvasAndPost(c)
                hb.close(); precedente?.close(); precedente = im // l'image doit vivre jusqu'à la fin du tracé GPU
                vider(false); if (i % 10 == 0) avance(i.toFloat() / s.images)
            }
            codec.signalEndOfInputStream(); val limite = System.nanoTime() + 20_000_000_000
            while (!vider(true)) if (System.nanoTime() > limite) throw ErreurRendu("l'encodeur ne termine pas")
            e.valider(s.images)
        }
    } finally { precedente?.close(); runCatching { codec.stop() }; codec.release(); surface?.release() }
}
