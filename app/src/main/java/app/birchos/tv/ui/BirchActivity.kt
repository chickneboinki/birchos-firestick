package app.birchos.tv.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.ItemBridgeAdapter
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import app.birchos.tv.R
import app.birchos.tv.data.Session

/**
 * Up from any content row moves focus to the tab bar; Left/Right on the bar switches the
 * selected tab (HorizontalGridView's own focus search); Down from the bar (or Enter) drops
 * focus into the current tab's content. Content fragments are swapped, not stacked, so Back
 * from any tab exits rather than popping a tab history.
 */
class BirchActivity : FragmentActivity() {
    private lateinit var tabBar: HorizontalGridView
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
        Tab.values().forEach { tabsAdapter.add(TabItem(it)) }
        val bridge = ItemBridgeAdapter(tabsAdapter)
        tabBar.adapter = bridge
        tabBar.setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(parent: androidx.recyclerview.widget.RecyclerView, child: androidx.recyclerview.widget.RecyclerView.ViewHolder?, position: Int, subposition: Int) {
                if (position in Tab.values().indices) selectTab(Tab.values()[position], refreshAdapter = true)
            }
        })
        tabBar.setOnKeyInterceptListener { event ->
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusContent()
                true
            } else false
        }
        selectTab(Tab.HOME, refreshAdapter = true)
        tabBar.requestFocus()
    }

    private fun selectTab(tab: Tab, refreshAdapter: Boolean) {
        if (refreshAdapter) {
            for (index in 0 until tabsAdapter.size()) {
                val item = tabsAdapter.get(index) as TabItem
                val shouldSelect = item.tab == tab
                if (item.selected != shouldSelect) { item.selected = shouldSelect; tabsAdapter.notifyArrayItemRangeChanged(index, 1) }
            }
        }
        if (tab == currentTab && supportFragmentManager.findFragmentByTag(tab.name) != null) return
        currentTab = tab
        val fragment = fragments.getOrPut(tab) {
            when (tab) {
                Tab.HOME -> CatalogFragment("home")
                Tab.MOVIES -> CatalogFragment("movies")
                Tab.TV -> CatalogFragment("tv")
                Tab.ANIME -> CatalogFragment("anime")
                Tab.LIVE -> LiveTvFragment(sports = false)
                Tab.SPORTS -> LiveTvFragment(sports = true)
            }
        }
        supportFragmentManager.beginTransaction().replace(R.id.content_container, fragment, tab.name).commitNowAllowingStateLoss()
    }

    private fun focusContent() {
        val container = findViewById<View>(R.id.content_container)
        val target = container.focusSearch(View.FOCUS_DOWN) ?: container
        if (!target.requestFocus()) container.requestFocus()
    }

    /** Lets content fragments send D-pad Up straight back to the tab bar even when they're deep in a grid. */
    fun focusTabBar() {
        tabBar.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            val focused = currentFocus
            if (focused != null && focused.id != R.id.tab_bar && !isDescendantOfTabBar(focused)) {
                val container = findViewById<View>(R.id.content_container)
                val movedWithinContent = focused.focusSearch(View.FOCUS_UP)?.let { isDescendantOf(it, container) } == true
                if (!movedWithinContent) { focusTabBar(); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isDescendantOfTabBar(view: View): Boolean = isDescendantOf(view, tabBar)
    private fun isDescendantOf(view: View, ancestor: View): Boolean {
        var current: View? = view
        while (current != null) { if (current === ancestor) return true; current = current.parent as? View }
        return false
    }
}
