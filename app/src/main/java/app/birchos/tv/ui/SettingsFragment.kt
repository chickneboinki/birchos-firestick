package app.birchos.tv.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.ItemBridgeAdapter
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.VerticalGridView
import app.birchos.tv.BuildConfig
import app.birchos.tv.R
import app.birchos.tv.data.AppPreferences
import app.birchos.tv.data.AppPrefs
import app.birchos.tv.data.UpdateChecker

private sealed class SettingItem {
    data class Header(val title: String) : SettingItem()
    data class Toggle(val key: String, val title: String, val subtitle: String, val value: Boolean) : SettingItem()
    data class Choice(val key: String, val title: String, val subtitle: String, val valueLabel: String) : SettingItem()
    data class Action(val key: String, val title: String, val subtitle: String) : SettingItem()
}

class SettingsFragment : Fragment(R.layout.fragment_settings) {
    private val rows = ArrayObjectAdapter(SettingsRowPresenter(::onActivate))
    private lateinit var prefs: AppPrefs

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = AppPreferences.load(requireContext())
        view.findViewById<TextView>(R.id.settings_version).text =
            "BirchOS TV ${BuildConfig.VERSION_NAME}  ·  build ${BuildConfig.VERSION_CODE}"
        val list = view.findViewById<VerticalGridView>(R.id.settings_list)
        list.setNumColumns(1)
        list.adapter = ItemBridgeAdapter(rows)
        // Escape to tab bar when already at the top of Settings
        list.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                val pos = list.selectedPosition
                if (pos <= 0) {
                    (activity as? BirchActivity)?.focusTabBar()
                    true
                } else false
            } else false
        }
        rebuild()
        list.requestFocus()
    }

    private fun rebuild() {
        prefs = AppPreferences.load(requireContext())
        rows.clear()
        fun add(item: SettingItem) = rows.add(item)

        add(SettingItem.Header("Updates"))
        add(SettingItem.Action("check_updates", "Check for updates", "Download and install over this app when a newer build is published"))
        add(SettingItem.Toggle("auto_check", "Auto-check on launch", "Look for a new APK at most once every 6 hours", prefs.autoCheckUpdates))

        add(SettingItem.Header("Playback"))
        add(SettingItem.Toggle("auto_start", "Auto-start playback", "Start streams as soon as a source is ready", prefs.autoStart))
        add(SettingItem.Choice("quality", "Preferred quality", "Used when the source offers multiple qualities", AppPreferences.label(AppPreferences.QUALITIES, prefs.preferredQuality)))
        add(SettingItem.Choice("player", "Default player / source", "Fallback embed style when native streams fail", AppPreferences.label(AppPreferences.PLAYERS, prefs.defaultPlayer)))

        add(SettingItem.Header("Language"))
        add(SettingItem.Choice("audio", "Audio language", "Preferred soundtrack when available", AppPreferences.label(AppPreferences.LANGUAGES, prefs.audioLanguage)))
        add(SettingItem.Choice("sub_lang", "Subtitle language", "Preferred caption language", AppPreferences.label(AppPreferences.SUBTITLE_LANGS, prefs.subtitleLanguage)))
        add(SettingItem.Toggle("subs_on", "Subtitles enabled", "Ask players to show captions by default", prefs.subtitlesEnabled))

        add(SettingItem.Header("Captions"))
        add(SettingItem.Choice("sub_size", "Subtitle size", "Caption text size", AppPreferences.label(AppPreferences.SUBTITLE_SIZES, prefs.subtitle.size)))
        add(SettingItem.Choice("sub_color", "Subtitle color", "Caption text color", AppPreferences.label(AppPreferences.SUBTITLE_COLORS, prefs.subtitle.color)))
        add(SettingItem.Choice("sub_pos", "Subtitle position", "Where captions sit on screen", AppPreferences.label(AppPreferences.SUBTITLE_POSITIONS, prefs.subtitle.position)))
        add(SettingItem.Toggle("sub_bg", "Subtitle background", "Dark plate behind caption text", prefs.subtitle.background))

        add(SettingItem.Header("Anime"))
        add(SettingItem.Choice("anime_audio", "Anime audio", "Sub (Japanese) or Dub (English)", AppPreferences.label(AppPreferences.ANIME_AUDIO, prefs.animeAudio)))
        add(SettingItem.Choice("anime_server", "Anime server", "Preferred anime stream provider", AppPreferences.label(AppPreferences.ANIME_SERVERS, prefs.animeServer)))

        add(SettingItem.Header("Appearance"))
        add(SettingItem.Choice("layout_mode", "Layout", "Rows (horizontal rails) or Grid (poster wall)", AppPreferences.label(AppPreferences.LAYOUTS, prefs.layoutMode)))
        add(SettingItem.Choice("accent", "Accent color", "Highlight color for focus and ratings", AppPreferences.label(AppPreferences.ACCENTS, prefs.accent)))

        add(SettingItem.Header("Reset"))
        add(SettingItem.Action("reset", "Reset all settings", "Restore BirchOS defaults for this device"))
    }

    private fun onActivate(item: SettingItem) {
        when (item) {
            is SettingItem.Header -> Unit
            is SettingItem.Toggle -> {
                prefs = when (item.key) {
                    "auto_check" -> prefs.copy(autoCheckUpdates = !prefs.autoCheckUpdates)
                    "auto_start" -> prefs.copy(autoStart = !prefs.autoStart)
                    "subs_on" -> prefs.copy(subtitlesEnabled = !prefs.subtitlesEnabled)
                    "sub_bg" -> prefs.copy(subtitle = prefs.subtitle.copy(background = !prefs.subtitle.background))
                    else -> prefs
                }
                AppPreferences.save(requireContext(), prefs)
                rebuild()
            }
            is SettingItem.Choice -> openChoice(item)
            is SettingItem.Action -> when (item.key) {
                "check_updates" -> UpdateChecker.checkNow(requireActivity())
                "reset" -> {
                    AppPreferences.reset(requireContext())
                    Toast.makeText(requireContext(), "Settings reset", Toast.LENGTH_SHORT).show()
                    rebuild()
                }
            }
        }
    }

    private fun openChoice(item: SettingItem.Choice) {
        val options = when (item.key) {
            "quality" -> AppPreferences.QUALITIES
            "player" -> AppPreferences.PLAYERS
            "audio" -> AppPreferences.LANGUAGES
            "sub_lang" -> AppPreferences.SUBTITLE_LANGS
            "sub_size" -> AppPreferences.SUBTITLE_SIZES
            "sub_color" -> AppPreferences.SUBTITLE_COLORS
            "sub_pos" -> AppPreferences.SUBTITLE_POSITIONS
            "anime_audio" -> AppPreferences.ANIME_AUDIO
            "anime_server" -> AppPreferences.ANIME_SERVERS
            "layout_mode" -> AppPreferences.LAYOUTS
            "accent" -> AppPreferences.ACCENTS
            else -> return
        }
        val labels = options.map { it.second }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(item.title)
            .setItems(labels) { _, which ->
                val code = options[which].first
                prefs = when (item.key) {
                    "quality" -> prefs.copy(preferredQuality = code)
                    "player" -> prefs.copy(defaultPlayer = code)
                    "audio" -> prefs.copy(audioLanguage = code)
                    "sub_lang" -> prefs.copy(subtitleLanguage = code)
                    "sub_size" -> prefs.copy(subtitle = prefs.subtitle.copy(size = code))
                    "sub_color" -> prefs.copy(subtitle = prefs.subtitle.copy(color = code))
                    "sub_pos" -> prefs.copy(subtitle = prefs.subtitle.copy(position = code))
                    "anime_audio" -> prefs.copy(animeAudio = code)
                    "anime_server" -> prefs.copy(animeServer = code)
                    "layout_mode" -> prefs.copy(layoutMode = code)
                    "accent" -> prefs.copy(accent = code)
                    else -> prefs
                }
                AppPreferences.save(requireContext(), prefs)
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

private class SettingsRowPresenter(private val onActivate: (SettingItem) -> Unit) : Presenter() {
    class VH(view: View) : Presenter.ViewHolder(view) {
        val root: LinearLayout = view.findViewById(R.id.settings_row)
        val title: TextView = view.findViewById(R.id.settings_title)
        val subtitle: TextView = view.findViewById(R.id.settings_subtitle)
        val value: TextView = view.findViewById(R.id.settings_value)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_settings_row, parent, false)
        val holder = VH(view)
        holder.root.setOnFocusChangeListener { v, focused ->
            v.background = ContextCompat.getDrawable(
                v.context,
                if (focused) R.drawable.channel_card_selected else R.drawable.channel_card_bg
            )
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as VH
        val row = item as SettingItem
        when (row) {
            is SettingItem.Header -> {
                holder.title.text = row.title
                holder.subtitle.text = ""
                holder.value.text = ""
                holder.root.isFocusable = false
                holder.root.isClickable = false
                holder.root.setOnClickListener(null)
                holder.title.setTextColor(ContextCompat.getColor(holder.view.context, R.color.text_muted))
                holder.title.textSize = 12f
            }
            is SettingItem.Toggle -> {
                holder.title.text = row.title
                holder.subtitle.text = row.subtitle
                holder.value.text = if (row.value) "On" else "Off"
                holder.root.isFocusable = true
                holder.root.isClickable = true
                holder.root.setOnClickListener { onActivate(row) }
                holder.title.setTextColor(ContextCompat.getColor(holder.view.context, R.color.text_primary))
                holder.title.textSize = 16f
            }
            is SettingItem.Choice -> {
                holder.title.text = row.title
                holder.subtitle.text = row.subtitle
                holder.value.text = row.valueLabel
                holder.root.isFocusable = true
                holder.root.isClickable = true
                holder.root.setOnClickListener { onActivate(row) }
                holder.title.setTextColor(ContextCompat.getColor(holder.view.context, R.color.text_primary))
                holder.title.textSize = 16f
            }
            is SettingItem.Action -> {
                holder.title.text = row.title
                holder.subtitle.text = row.subtitle
                holder.value.text = "›"
                holder.root.isFocusable = true
                holder.root.isClickable = true
                holder.root.setOnClickListener { onActivate(row) }
                holder.title.setTextColor(ContextCompat.getColor(holder.view.context, R.color.text_primary))
                holder.title.textSize = 16f
            }
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
