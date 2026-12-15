package app.birchos.tv.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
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
    private val tabsAdapter = ArrayObjectAdapter(TabPresenter())
    private var currentTab = Tab.HOME
    private val fragments = mutableMapOf<Tab, androidx.fragment.app.Fragment>()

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
        Tab.values().forEach { tabsAdapter.add(TabItem(it)) }
        val bridge = ItemBridgeAdapter(tabsAdapter)
        tabBar.adapter = bridge
        tabBar.setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: androidx.recyclerview.widget.RecyclerView,
                child: androidx.recyclerview.widget.RecyclerView.ViewHolder?,
                position: Int,
                subposition: Int
            ) {
                if (position in Tab.values().indices) selectTab(Tab.values()[position], refreshAdapter = true)
            }
        })
        tabBar.setOnKeyInterceptListener { event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyInterceptListener false
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    focusContent()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    // Last tab → Search
                    if (tabBar.selectedPosition >= Tab.values().lastIndex) {
                        searchBtn.requestFocus()
                        true
                    } else false
                }
                else -> false
            }
        }

        searchBtn.setOnClickListener { openSearch() }
        searchBtn.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        tabBar.setSelectedPosition(Tab.values().lastIndex)
                        tabBar.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        focusContent()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        openSearch()
                        true
                    }
                    else -> false
                }
            } else false
        }

        selectTab(Tab.HOME, refreshAdapter = true)
        tabBar.requestFocus()
        UpdateChecker.checkOnLaunch(this)
    }

    private fun openSearch() {
        val input = EditText(this).apply {
            hint = "Search movies, shows, anime…"
            setSingleLine()
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0x88FFFFFF.toInt())
            setBackgroundColor(0xFF1A1F2A.toInt())
            setPadding(28, 24, 28, 24)
        }
        AlertDialog.Builder(this)
            .setTitle("Search")
            .setView(input)
            .setPositiveButton("Go") { _, _ ->
                val q = input.text?.toString()?.trim().orEmpty()
                val frag = fragments[currentTab] as? CatalogFragment
                    ?: fragments[Tab.HOME] as? CatalogFragment
                if (frag != null) {
                    if (currentTab !in listOf(Tab.HOME, Tab.MOVIES, Tab.TV, Tab.ANIME)) {
                        selectTab(Tab.HOME, refreshAdapter = true)
                        (fragments[Tab.HOME] as? CatalogFragment)?.applySearch(q)
                    } else {
                        frag.applySearch(q)
                    }
                }
            }
            .setNegativeButton("Clear") { _, _ ->
                (fragments[currentTab] as? CatalogFragment)?.applySearch("")
            }
            .setNeutralButton("Cancel", null)
            .show()
        input.requestFocus()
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

    private fun focusContent() {
        val container = findViewById<View>(R.id.content_container)
        val target = container.focusSearch(View.FOCUS_DOWN) ?: container
        if (!target.requestFocus()) container.requestFocus()
    }

    fun focusTabBar() {
        tabBar.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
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
