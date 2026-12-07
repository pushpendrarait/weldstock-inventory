package com.weldstock.inventory.data

import android.content.Context
import android.content.SharedPreferences
import com.weldstock.inventory.model.UserProfile
import com.weldstock.inventory.network.WeldApiClient

class SessionPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveBackendUrl(url: String) {
        val clean = WeldApiClient.normalizeBaseUrl(url).ifEmpty { WeldApiClient.FIREBASE_SPARK_URL }
        prefs.edit().putString(KEY_BACKEND_URL_V2, clean).apply()
    }

    fun getBackendUrl(): String {
        val saved = prefs.getString(KEY_BACKEND_URL_V2, null)
        return WeldApiClient.normalizeBaseUrl(saved).ifEmpty { WeldApiClient.FIREBASE_SPARK_URL }
    }

    fun saveSession(user: UserProfile) {
        prefs.edit()
            .putString(KEY_JWT_TOKEN, user.jwtToken)
            .putString(KEY_REFRESH_TOKEN, user.refreshToken)
            .putLong(KEY_TOKEN_EXPIRES_AT, user.tokenExpiresAtMs)
            .putString(KEY_UID, user.uid)
            .putString(KEY_USERNAME, user.username)
            .putString(KEY_FULL_NAME, user.fullName)
            .putString(KEY_BUSINESS_NAME, user.businessName)
            .putString(KEY_ACCOUNT_ID, user.accountId)
            .putString(KEY_ROLE, user.role)
            .apply()
    }

    fun loadSession(): UserProfile? {
        val token = prefs.getString(KEY_JWT_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val username = prefs.getString(KEY_USERNAME, null)?.takeIf { it.isNotBlank() } ?: return null
        return UserProfile(
            uid = prefs.getString(KEY_UID, "usr_saved") ?: "usr_saved",
            username = username,
            fullName = prefs.getString(KEY_FULL_NAME, username) ?: username,
            businessName = prefs.getString(KEY_BUSINESS_NAME, null)?.takeIf { it.isNotBlank() },
            accountId = prefs.getString(KEY_ACCOUNT_ID, null)?.takeIf { it.isNotBlank() },
            role = prefs.getString(KEY_ROLE, "ROLE_OPERATOR") ?: "ROLE_OPERATOR",
            jwtToken = token,
            refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null)?.takeIf { it.isNotBlank() },
            tokenExpiresAtMs = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
        )
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_JWT_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_UID)
            .remove(KEY_USERNAME)
            .remove(KEY_FULL_NAME)
            .remove(KEY_BUSINESS_NAME)
            .remove(KEY_ACCOUNT_ID)
            .remove(KEY_ROLE)
            .apply()
    }

    fun saveSelectedDepotId(depotId: String?) {
        val editor = prefs.edit()
        if (depotId.isNullOrBlank()) {
            editor.remove(KEY_SELECTED_DEPOT_ID)
        } else {
            editor.putString(KEY_SELECTED_DEPOT_ID, depotId.trim())
        }
        editor.apply()
    }

    fun getSelectedDepotId(): String? =
        prefs.getString(KEY_SELECTED_DEPOT_ID, null)?.takeIf { it.isNotBlank() }

    companion object {
        private const val PREFS_NAME = "weldstock_inventory_prefs"
        private const val KEY_BACKEND_URL_V2 = "backend_url_v2_firebase"
        private const val KEY_SELECTED_DEPOT_ID = "selected_depot_id"
        private const val KEY_JWT_TOKEN = "jwt_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_TOKEN_EXPIRES_AT = "token_expires_at"
        private const val KEY_UID = "user_uid"
        private const val KEY_USERNAME = "user_username"
        private const val KEY_FULL_NAME = "user_full_name"
        private const val KEY_BUSINESS_NAME = "user_business_name"
        private const val KEY_ACCOUNT_ID = "user_account_id"
        private const val KEY_ROLE = "user_role"
    }
}
