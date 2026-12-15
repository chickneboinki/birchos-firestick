package app.birchos.tv.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.ItemBridgeAdapter
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import app.birchos.tv.R
import app.birchos.tv.data.Session
import app.birchos.tv.data.UpdateChecker

class BirchActivity : FragmentActivity() {
    private lateinit var tabBar: HorizontalGridView
    private lateinit var searchBtn: TextView
    private lateinit var layoutBtn: TextView
    private lateinit var searchPanel: LinearLayout
    private lateinit var searchInput: EditText
    private val tabsAdapter = ArrayObjectAdapter(TabPresenter())
    private var currentTab = Tab.HOME
    private val fragments = mutableMapOf<Tab, androidx.fragment.app.Fragment>()
    private var activeSearchQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Session.restore(this)
        if (!Session.isConnected) {
            startActivity(android.content.Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_birch)
        tabBar = findViewById(R.id.tab_bar)
        searchBtn = findViewById(R.id.search_btn)
        layoutBtn = findViewById(R.id.layout_btn)
        updateLayoutBtn()
        layoutBtn.setOnFocusChangeListener { _, focused ->
            layoutBtn.background = ContextCompat.getDrawable(
                this, if (focused) R.drawable.search_focus_bg else R.drawable.tab_selected_bg
            )
            layoutBtn.setTextColor(ContextCompat.getColor(this, if (focused) R.color.accent else R.color.text_primary))
            layoutBtn.animate().scaleX(if (focused) 1.06f else 1f).scaleY(if (focused) 1.06f else 1f).setDuration(140).start()
        }
        layoutBtn.setOnClickListener { toggleLayout() }
        layoutBtn.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { tabBar.setSelectedPosition(Tab.values().lastIndex); tabBar.requestFocus(); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { searchBtn.requestFocus(); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { focusContent(); true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> { toggleLayout(); true }
                else -> false
            }
        }
        searchPanel = findViewById(R.id.search_panel)
        searchInput = findViewById(R.id.search_input)

        Tab.values().forEach { tabsAdapter.add(TabItem(it)) }
        tabBar.adapter = ItemBridgeAdapter(tabsAdapter)
        tabBar.setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: androidx.recyclerview.widget.RecyclerView,
                child: androidx.recyclerview.widget.RecyclerView.ViewHolder?,
                position: Int,
                subposition: Int
            ) {
                if (position in Tab.values().indices) {
                    val tab = Tab.values()[position]
                    // Re-selecting Home (or any catalog tab) clears stuck search results
                    if (activeSearchQuery.isNotEmpty() && tab in listOf(Tab.HOME, Tab.MOVIES, Tab.TV, Tab.ANIME)) {
                        clearSearch(keepTab = true)
                    }
                    selectTab(tab, refreshAdapter = true)
                }
            }
        })
        tabBar.setOnKeyInterceptListener { event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyInterceptListener false
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> { focusContent(); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (tabBar.selectedPosition >= Tab.values().lastIndex) {
                        if (layoutBtn.visibility == View.VISIBLE) layoutBtn.requestFocus() else searchBtn.requestFocus()
                        true
                    } else false
                }
                else -> false
            }
        }

        searchBtn.setOnFocusChangeListener { _, focused ->
            searchBtn.background = ContextCompat.getDrawable(
                this,
                if (focused) R.drawable.search_focus_bg else R.drawable.tab_selected_bg
            )
            searchBtn.setTextColor(
                ContextCompat.getColor(this, if (focused) R.color.accent else R.color.text_primary)
            )
            searchBtn.text = if (activeSearchQuery.isNotEmpty() && !focused) "Search · clear" else "Search"
        }
        searchBtn.setOnClickListener { openSearch() }
        searchBtn.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (layoutBtn.visibility == View.VISIBLE) layoutBtn.requestFocus()
                    else { tabBar.setSelectedPosition(Tab.values().lastIndex); tabBar.requestFocus() }
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> { focusContent(); true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                    openSearch()
                    true
                }
                else -> false
            }
        }

        findViewById<TextView>(R.id.search_go).setOnClickListener { runSearch() }
        findViewById<TextView>(R.id.search_cancel).setOnClickListener {
            closeSearch()
            if (activeSearchQuery.isNotEmpty()) clearSearch()
        }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch()
                true
            } else false
        }
        searchInput.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                runSearch()
                true
            } else if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_BACK) {
                closeSearch()
                true
            } else false
        }

        selectTab(Tab.HOME, refreshAdapter = true)
        tabBar.requestFocus()
        UpdateChecker.checkOnLaunch(this)
    }

    private fun openSearch() {
        searchPanel.visibility = View.VISIBLE
        searchInput.setText(activeSearchQuery)
        searchInput.setSelection(searchInput.text?.length ?: 0)
        searchInput.requestFocus()
    }

    private fun closeSearch() {
        searchPanel.visibility = View.GONE
        searchBtn.requestFocus()
    }

    private fun clearSearch(keepTab: Boolean = false) {
        activeSearchQuery = ""
        searchBtn.text = "Search"
        val tabs = listOf(Tab.HOME, Tab.MOVIES, Tab.TV, Tab.ANIME)
        tabs.forEach { t -> (fragments[t] as? CatalogFragment)?.applySearch("") }
        if (!keepTab && currentTab !in tabs) {
            selectTab(Tab.HOME, refreshAdapter = true)
            tabBar.setSelectedPosition(0)
        }
    }

    private fun runSearch() {
        val q = searchInput.text?.toString()?.trim().orEmpty()
        closeSearch()
        if (q.isEmpty()) {
            clearSearch()
            return
        }
        activeSearchQuery = q
        searchBtn.text = "Search · clear"
        if (currentTab !in listOf(Tab.HOME, Tab.MOVIES, Tab.TV, Tab.ANIME)) {
            selectTab(Tab.HOME, refreshAdapter = true)
            tabBar.setSelectedPosition(0)
            (fragments[Tab.HOME] as? CatalogFragment)?.applySearch(q)
        } else {
            (fragments[currentTab] as? CatalogFragment)?.applySearch(q)
        }
        focusContent()
    }

    private fun selectTab(tab: Tab, refreshAdapter: Boolean) {
        if (refreshAdapter) {
            for (index in 0 until tabsAdapter.size()) {
                val item = tabsAdapter.get(index) as TabItem
                val shouldSelect = item.tab == tab
                if (item.selected != shouldSelect) {
                    item.selected = shouldSelect
                    tabsAdapter.notifyArrayItemRangeChanged(index, 1)
                }
            }
        }
        if (tab == currentTab && supportFragmentManager.findFragmentByTag(tab.name) != null) return
        currentTab = tab
        updateLayoutBtn()
        val fragment = fragments.getOrPut(tab) {
            when (tab) {
                Tab.HOME -> CatalogFragment.newInstance("home")
                Tab.MOVIES -> CatalogFragment.newInstance("movies")
                Tab.TV -> CatalogFragment.newInstance("tv")
                Tab.ANIME -> CatalogFragment.newInstance("anime")
                Tab.LIVE -> LiveTvFragment(sports = false)
                Tab.SPORTS -> LiveTvFragment(sports = true)
                Tab.SETTINGS -> SettingsFragment()
            }
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.content_container, fragment, tab.name)
            .commitNowAllowingStateLoss()
    }

    private fun isCatalogTab(t: Tab) = t == Tab.HOME || t == Tab.MOVIES || t == Tab.TV || t == Tab.ANIME

    private fun updateLayoutBtn() {
        if (!::layoutBtn.isInitialized) return
        val mode = app.birchos.tv.data.AppPreferences.load(this).layoutMode
        layoutBtn.text = "Layout: " + if (mode == "grid") "Grid" else "Rows"
        layoutBtn.visibility = if (isCatalogTab(currentTab)) View.VISIBLE else View.GONE
    }

    private fun toggleLayout() {
        val prefs = app.birchos.tv.data.AppPreferences.load(this)
        val next = if (prefs.layoutMode == "grid") "rows" else "grid"
        app.birchos.tv.data.AppPreferences.save(this, prefs.copy(layoutMode = next))
        updateLayoutBtn()
        fragments.values.forEach { (it as? CatalogFragment)?.reloadLayout() }
    }

    private fun focusContent() {
        val container = findViewById<View>(R.id.content_container)
        val target = container.focusSearch(View.FOCUS_DOWN) ?: container
        if (!target.requestFocus()) container.requestFocus()
    }

    fun focusTabBar() {
        tabBar.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (searchPanel.visibility == View.VISIBLE) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                closeSearch()
                return true
            }
        }
        // Back while search results are showing → restore normal catalog
        if (keyCode == KeyEvent.KEYCODE_BACK && activeSearchQuery.isNotEmpty()) {
            clearSearch()
            focusTabBar()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            val focused = currentFocus
            if (focused != null && focused.id != R.id.tab_bar && !isDescendantOfTabBar(focused) && focused !== searchBtn) {
                val container = findViewById<View>(R.id.content_container)
                val movedWithinContent =
                    focused.focusSearch(View.FOCUS_UP)?.let { isDescendantOf(it, container) } == true
                if (!movedWithinContent) {
                    focusTabBar()
                    return true
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_SEARCH || keyCode == KeyEvent.KEYCODE_MENU) {
            openSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isDescendantOfTabBar(view: View): Boolean = isDescendantOf(view, tabBar)
    private fun isDescendantOf(view: View, ancestor: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }
}
