package fr.leplateau.youtube

import android.accounts.Account
import android.accounts.AccountManager
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Accès Google par Google Identity Services. Le jeton vit une heure, en mémoire seulement ; Play Services garde l'autorisation. */
class JetonGoogle(private val ctx: Context, private val compte: () -> String) {
    @Volatile private var jeton: String? = null
    @Volatile private var expire = 0L
    private val scopes = listOf("https://www.googleapis.com/auth/youtube.force-ssl", "https://www.googleapis.com/auth/yt-analytics.readonly")
    private val demande get() = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) })
        .setAccount(Account(compte().ifEmpty { throw ErreurYoutube(Panne.JETON, "choisis d'abord le compte Google de la chaîne") }, "com.google")).build()

    /** Le sélecteur de comptes d'Android. Sans compte imposé, Google reprend en silence le dernier utilisé. */
    fun choisirCompte(): Intent = AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)

    /** Renvoie l'écran Google à ouvrir, ou null si l'accès est déjà donné. */
    suspend fun demander(): PendingIntent? { val r = Identity.getAuthorizationClient(ctx).authorize(demande).attendre(); if (r.hasResolution()) return r.pendingIntent; garder(r); return null }
    fun recevoir(i: Intent?) = garder(Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(i))
    private fun garder(r: AuthorizationResult) {
        val manque = scopes - r.grantedScopes.toSet()
        if (manque.isNotEmpty()) throw ErreurYoutube(Panne.JETON, "il manque une autorisation Google : coche toutes les cases")
        jeton = r.accessToken; expire = System.currentTimeMillis() + 50 * 60_000
    }

    suspend fun obtenir(renouveler: Boolean): String {
        val j = jeton
        if (renouveler && j != null) { runCatching { Identity.getAuthorizationClient(ctx).clearToken(ClearTokenRequest.builder().setToken(j).build()).attendre() }; jeton = null }
        jeton?.takeIf { System.currentTimeMillis() < expire }?.let { return it }
        try { if (demander() != null) throw ErreurYoutube(Panne.JETON, "l'autorisation Google a expiré : reconnecte la chaîne") }
        catch (e: ApiException) { throw ErreurYoutube(if (e.statusCode in setOf(CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.INTERNAL_ERROR)) Panne.RESEAU else Panne.JETON, "Google : code ${e.statusCode}" + if (e.statusCode == CommonStatusCodes.DEVELOPER_ERROR) " (client OAuth Android absent, ou empreinte SHA-1 différente)" else "") }
        return jeton ?: throw ErreurYoutube(Panne.JETON, "Google n'a pas donné d'accès")
    }
    suspend fun oublier() { jeton?.let { t -> runCatching { Identity.getAuthorizationClient(ctx).clearToken(ClearTokenRequest.builder().setToken(t).build()).attendre() } }; jeton = null }
}

private suspend fun <T> Task<T>.attendre(): T = suspendCancellableCoroutine { c -> addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resumeWithException(it) }.addOnCanceledListener { c.cancel() } }
