package fr.flal.navipk.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import kotlin.reflect.KProperty

/** Look and behaviour choices. Observable by Compose and kept across sign-outs. */
object UiPrefs {
    private lateinit var store: SharedPreferences
    private val all = mutableListOf<Pref>()

    class Pref(private val key: String, private val default: String) {
        private val state = mutableStateOf(default)
        operator fun getValue(o: Any?, p: KProperty<*>): String = state.value
        operator fun setValue(o: Any?, p: KProperty<*>, v: String) {
            state.value = v
            store.edit().putString(key, v).apply()
        }
        fun load() { state.value = store.getString(key, default) ?: default }
    }
    private fun pref(key: String, default: String) = Pref(key, default).also { all += it }

    var accent by pref("accent", "violet")
    var amoled by pref("amoled", "off")
    var corner by pref("corner", "24")
    var textScale by pref("text_scale", "1.0")
    var tabs by pref("tabs", "library,search,favorites,playlists")
    var tabLabels by pref("tab_labels", "on")
    var artSize by pref("art_size", "1.0")
    var showAlbum by pref("show_album", "on")
    var showModes by pref("show_modes", "on")
    var tap by pref("g_tap", "lyrics")
    var doubleTap by pref("g_double", "play_pause")
    var longPress by pref("g_long", "none")
    var swipeUp by pref("g_up", "queue")
    var swipeDown by pref("g_down", "close")
    var swipeLeft by pref("g_left", "next")
    var swipeRight by pref("g_right", "previous")

    fun init(context: Context) {
        store = context.getSharedPreferences("sk_ui_prefs", Context.MODE_PRIVATE)
        all.forEach { it.load() }
    }
}
