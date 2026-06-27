package com.moseti.multitasker.sync

import android.content.Context
import androidx.core.content.edit

/**
 * Holds Supabase config (URL + anon key) and a stable device id used to scope
 * "your" sessions in the cloud table. No login required for now — every install
 * gets its own UUID, generated once and persisted forever.
 *
 * Replace SUPABASE_URL / SUPABASE_ANON_KEY with your actual project values, or
 * better: load them from local.properties / BuildConfig so they're not hardcoded
 * in source (see setup guide).
 */
object SupabaseConfig {
    private const val PREFS = "supabase_prefs"
    private const val KEY_DEVICE_ID = "device_id"

    // TODO: replace with your project's values (see setup walkthrough)
    const val SUPABASE_URL = "https://asstmcgoszlzyvgeuqmf.supabase.co"
    const val SUPABASE_ANON_KEY = "sb_publishable_u8vKQT_sCq8wO2F_J_Ym8w_OdwPqyik"

    fun getDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var id = prefs.getString(KEY_DEVICE_ID, null)
        if (id == null) {
            id = java.util.UUID.randomUUID().toString()
            prefs.edit { putString(KEY_DEVICE_ID, id) }
        }
        return id
    }
}