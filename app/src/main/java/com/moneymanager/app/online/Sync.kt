package com.moneymanager.app.online

import android.content.Context
import com.moneymanager.app.data.Backup
import org.json.JSONObject

/**
 * Two-way sync with the server, as merges (nothing is ever deleted):
 * download the server copy → merge it into this phone → upload this phone's data with the version we
 * started from. If another device uploaded in between, the server says 409 and we go round again.
 */
object Sync {

    sealed class Result {
        data class Ok(val newTxns: Int, val newLoans: Int) : Result()
        object SignedOut : Result()
        data class Failed(val error: Exception) : Result()
    }

    private val lock = Any()

    /** Background thread only. */
    fun run(ctx: Context): Result = synchronized(lock) {
        val app = ctx.applicationContext
        val token = Account.token(app) ?: return Result.SignedOut
        val server = Account.server(app)
        try {
            var added = Backup.Result(0, 0)
            repeat(3) {
                val got = Api.call(server, "GET", "/api/data", token = token)
                val version = got.getInt("version")
                if (!got.isNull("data")) {
                    val r = Backup.importJson(app, got.getJSONObject("data").toString(), includePrivate = false)
                    added = Backup.Result(added.txns + r.txns, added.loans + r.loans)
                }
                val mine = JSONObject(Backup.exportJson(app, includePrivate = false))
                try {
                    val put = Api.call(server, "PUT", "/api/data", JSONObject().put("base", version).put("data", mine), token)
                    Account.synced(app, put.getInt("version"))
                    return Result.Ok(added.txns, added.loans)
                } catch (e: ApiError) {
                    if (e.status != 409) throw e
                }
            }
            error("busy")
        } catch (e: ApiError) {
            if (e.status == 401) { Account.signOut(app); return Result.SignedOut }
            Account.syncFailed(app, e.code)
            return Result.Failed(e)
        } catch (e: Exception) {
            Account.syncFailed(app, e.javaClass.simpleName)
            return Result.Failed(e)
        }
    }
}
