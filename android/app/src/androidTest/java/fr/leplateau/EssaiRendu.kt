package fr.leplateau

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import fr.leplateau.donnees.*
import fr.leplateau.fabrique.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Essai sur un vrai Android, sans bibliothèque de test : chaque moteur rend une petite scène, puis on la monte avec du son.
 * adb shell am instrument -w -e images 30 -e largeur 640 fr.leplateau.test/fr.leplateau.EssaiRendu
 */
class EssaiRendu : Instrumentation() {
    private var args = Bundle()
    override fun onCreate(b: Bundle?) { super.onCreate(b); args = b ?: Bundle(); start() }
    override fun onStart() {
        val res = Bundle(); var ok = true
        fun noter(nom: String, bloc: () -> String) { val t = SystemClock.elapsedRealtime(); val r = try { "OK " + bloc() } catch (e: Throwable) { ok = false; "ÉCHEC ${e.javaClass.simpleName} : ${e.message}" }
            res.putString(nom, "$r (${(SystemClock.elapsedRealtime() - t) / 1000} s)"); sendStatus(0, Bundle().apply { putString(nom, res.getString(nom)) }) }
        val n = args.getString("images")?.toInt() ?: 30; val w = args.getString("largeur")?.toInt() ?: 640; val h = w * 9 / 16; val moteurs = (args.getString("moteurs") ?: "A,B").split(',').filter { it.isNotEmpty() }
        val c = targetContext; val f = FabriqueAndroid(c); val d = File(c.filesDir, "essai").apply { deleteRecursively(); mkdirs() }
        fun lire(x: String) = c.assets.open("demo/$x.js").bufferedReader().use { it.readText() }
        val id = Identite(codeAvatar = lire("avatar"))
        val p = Projet(w, h, listOf(1, 2).map { ScenePrete(it, "essai", lire(if (it == 1) "proto" else "scene1"), n, listOf(PhraseCalee("Bonjour, ceci est un essai.", 0, n * 1000L / IPS, null)), listOf(100L to "souffle")) }, id)
        for (m in moteurs) noter("moteur$m") { runBlocking {
            val dd = File(d, m); p.scenes.forEach { f.rendreScene(p, it, dd, m) {} }
            val k = f.monter(p, dd, """{"ambiance":"curieux","tempo":92,"graine":11}""", File(d, "essai-$m.mp4")) {}; check(k.ok) { k.remarques.joinToString() }; "${k.dureeMs} ms, ${File(d, "essai-$m.mp4").length()} octets" } }
        args.getString("apercus")?.split(',')?.forEach { x -> noter("apercu $x") { runBlocking { val r = f.planches(Projet(1920, 1080, listOf(ScenePrete(1, x, lire(x), 150, listOf(PhraseCalee("Bonjour.", 0, 4000, null)), emptyList())), id), listOf(1 to 2.0)); "${r.images.size} planche, ${r.problemes}" } } }
        // Une scène malveillante qui récupère quand même « window » ne doit joindre personne.
        if (args.getString("isolement") != "non") noter("isolement") { ServerSocket(0).use { s -> val vues = AtomicInteger(); thread(isDaemon = true) { runCatching { while (true) { s.accept().close(); vues.incrementAndGet() } } }
            val u = "http://127.0.0.1:${s.localPort}/"
            val code = """function render(ctx,t,B){ const w=(()=>{}).constructor('return this')(); if(!w||!w.document) throw new Error('évasion impossible'); try{w.fetch('$u')}catch(e){} try{new w.Image().src='$u'}catch(e){} try{new w.WebSocket('${u.replace("http", "ws")}')}catch(e){} try{const f=w.document.createElement('iframe');f.src='$u';w.document.body.append(f)}catch(e){} try{w.location.href='$u'}catch(e){} try{w.navigator.sendBeacon('$u','x')}catch(e){} ctx.fillRect(0,0,9,9); }"""
            val e = runCatching { runBlocking { f.planches(Projet(w, h, listOf(ScenePrete(1, "x", code, n, emptyList(), emptyList())), id), listOf(1 to .1, 1 to .3)); Thread.sleep(3000) } }.exceptionOrNull(); check(vues.get() == 0) { "${vues.get()} connexions" }; "aucune connexion" + (e?.message?.let { " ; $it" } ?: "") } }
        finish(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, res)
    }
}
