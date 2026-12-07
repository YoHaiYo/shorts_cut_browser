package com.shortcut.browser

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class ArchiveListActivity : AppCompatActivity() {

    private lateinit var archiveStore: ArchiveStore
    private lateinit var prefs: Prefs
    private lateinit var tvHeaderTitle: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var llItemsContainer: LinearLayout
    private lateinit var etSearch: EditText

    private var sectionType: String = TYPE_BOOKMARK_1
    private var currentQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_archive_list)

        archiveStore = ArchiveStore(this)
        prefs = Prefs(this)
        sectionType = intent.getStringExtra(EXTRA_SECTION_TYPE) ?: TYPE_BOOKMARK_1

        // Safe-area insets for Android 15+ edge-to-edge
        val root = findViewById<View>(R.id.archiveListRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !prefs.darkMode
        controller.isAppearanceLightNavigationBars = !prefs.darkMode

        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        tvEmpty = findViewById(R.id.tvEmpty)
        llItemsContainer = findViewById(R.id.llItemsContainer)
        etSearch = findViewById(R.id.etSearch)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnClearAll).setOnClickListener {
            when (sectionType) {
                TYPE_HISTORY -> archiveStore.clearHistory()
                TYPE_BOOKMARK_1 -> archiveStore.clearBookmarks(1)
                TYPE_BOOKMARK_2 -> archiveStore.clearBookmarks(2)
            }
            Toast.makeText(this, "목록을 모두 삭제했습니다", Toast.LENGTH_SHORT).show()
            renderList()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString()?.trim()?.lowercase() ?: ""
                renderList()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        renderList()
    }

    private fun loadItems(): List<SavedItem> = when (sectionType) {
        TYPE_HISTORY -> archiveStore.getHistory()
        TYPE_BOOKMARK_1 -> archiveStore.getBookmark1()
        TYPE_BOOKMARK_2 -> archiveStore.getBookmark2()
        else -> emptyList()
    }

    private fun baseTitle(): String = when (sectionType) {
        TYPE_HISTORY -> "시청기록 전체보기"
        TYPE_BOOKMARK_1 -> "북마크 1 전체보기"
        TYPE_BOOKMARK_2 -> "북마크 2 전체보기"
        else -> "아카이브"
    }

    private fun renderList() {
        val allItems = loadItems()
        val filtered = if (currentQuery.isEmpty()) {
            allItems
        } else {
            allItems.filter {
                it.title.lowercase().contains(currentQuery) ||
                    it.url.lowercase().contains(currentQuery)
            }
        }

        tvHeaderTitle.text = "${baseTitle()} (${allItems.size})"
        llItemsContainer.removeAllViews()

        if (filtered.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            tvEmpty.text = if (currentQuery.isEmpty()) "저장된 항목이 없습니다." else "검색 결과가 없습니다."
            return
        }

        tvEmpty.visibility = View.GONE
        val inflater = LayoutInflater.from(this)

        for (item in filtered) {
            val row = inflater.inflate(R.layout.item_bookmark_row, llItemsContainer, false)
            val ivThumb = row.findViewById<ImageView>(R.id.ivThumb)
            val tvTitle = row.findViewById<TextView>(R.id.tvTitle)
            val tvUrl = row.findViewById<TextView>(R.id.tvUrl)
            val btnDelete = row.findViewById<ImageButton>(R.id.btnDelete)

            tvTitle.text = item.title
            tvUrl.text = item.url
            ThumbnailLoader.load(ivThumb, item.thumbnailUrl)

            row.setOnClickListener {
                setResult(
                    Activity.RESULT_OK,
                    Intent().putExtra(EXTRA_SELECTED_URL, item.url)
                )
                finish()
            }

            btnDelete.setOnClickListener {
                when (sectionType) {
                    TYPE_HISTORY -> archiveStore.removeHistoryItem(item.url)
                    TYPE_BOOKMARK_1 -> archiveStore.removeBookmarkItem(1, item.url)
                    TYPE_BOOKMARK_2 -> archiveStore.removeBookmarkItem(2, item.url)
                }
                renderList()
            }

            llItemsContainer.addView(row)
        }
    }

    companion object {
        const val EXTRA_SECTION_TYPE = "section_type"
        const val EXTRA_SELECTED_URL = "selected_url"
        const val TYPE_HISTORY = "history"
        const val TYPE_BOOKMARK_1 = "bookmark_1"
        const val TYPE_BOOKMARK_2 = "bookmark_2"
    }
}
