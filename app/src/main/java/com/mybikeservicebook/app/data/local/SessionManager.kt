package com.mybikeservicebook.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.mybikeservicebook.app.data.model.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SessionManager {
    private const val PREFS_NAME = "bike_service_book_prefs"
    private const val KEY_UID = "user_uid"
    private const val KEY_EMAIL = "user_email"
    private const val KEY_NAME = "user_name"
    private const val KEY_AUTH_TOKEN = "auth_session_token"
    private const val KEY_SELECTED_BIKE_ID = "selected_bike_id"

    private var prefs: SharedPreferences? = null
    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val appPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = appPrefs
        val uid = appPrefs.getString(KEY_UID, null)
        val email = appPrefs.getString(KEY_EMAIL, null)
        val name = appPrefs.getString(KEY_NAME, "").orEmpty()
        if (!uid.isNullOrBlank() && !email.isNullOrBlank()) {
            _currentUser.value = UserProfile(uid = uid, displayName = name, email = email)
        }
    }

    fun getSessionToken(): String? = prefs?.getString(KEY_AUTH_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun saveSession(user: UserProfile, sessionToken: String? = null) {
        val editor = prefs?.edit()
            ?.putString(KEY_UID, user.uid)
            ?.putString(KEY_NAME, user.displayName)
            ?.putString(KEY_EMAIL, user.email)
        if (sessionToken.isNullOrBlank()) {
            editor?.remove(KEY_AUTH_TOKEN)
        } else {
            editor?.putString(KEY_AUTH_TOKEN, sessionToken)
        }
        editor?.apply()
        _currentUser.value = user
    }

    fun clearSession() {
        prefs?.edit()
            ?.remove(KEY_UID)
            ?.remove(KEY_NAME)
            ?.remove(KEY_EMAIL)
            ?.remove(KEY_AUTH_TOKEN)
            ?.remove(KEY_SELECTED_BIKE_ID)
            ?.apply()
        _currentUser.value = null
    }

    fun getSelectedBikeId(): String? = prefs?.getString(KEY_SELECTED_BIKE_ID, null)

    fun saveSelectedBikeId(bikeId: String?) {
        val editor = prefs?.edit() ?: return
        if (bikeId.isNullOrBlank()) {
            editor.remove(KEY_SELECTED_BIKE_ID)
        } else {
            editor.putString(KEY_SELECTED_BIKE_ID, bikeId)
        }
        editor.apply()
    }
}
