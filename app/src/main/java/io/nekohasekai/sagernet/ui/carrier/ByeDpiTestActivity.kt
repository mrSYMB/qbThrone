package io.nekohasekai.sagernet.ui.carrier

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiSiteResult
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiStrategyResult
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiTestProgress
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiTestRunner
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ByeDpiTestActivity : ThemedActivity(R.layout.activity_byedpi_test) {

    private lateinit var status: TextView
    private lateinit var start: Button
    private lateinit var adapter: StrategyAdapter
    private var job: Job? = null
    private var appliedCommand: String? = null
    private var profileId: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            title = "Strategy test"
            setDisplayHomeAsUpEnabled(true)
        }

        status = findViewById(R.id.test_status)
        start = findViewById(R.id.test_start)
        adapter = StrategyAdapter()
        profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L)
        val outbound = if (profileId > 0L) {
            SagerDatabase.proxyDao.getById(profileId)?.outbound as? ByeDpi
        } else {
            null
        }
        if (outbound?.mode.equals("cmd", ignoreCase = true)) {
            appliedCommand = outbound?.args?.trim()
        }
        findViewById<RecyclerView>(R.id.test_list).apply {
            layoutManager = LinearLayoutManager(this@ByeDpiTestActivity)
            adapter = this@ByeDpiTestActivity.adapter
        }
        start.setOnClickListener {
            if (job == null) startTest() else stopTest()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_COPY_LOG, Menu.NONE, "Copy log")
        menu.add(Menu.NONE, MENU_SETTINGS, Menu.NONE, "Settings")
            .setIcon(R.drawable.ic_action_settings)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                finish()
                return true
            }
            MENU_COPY_LOG -> {
                copyLog()
                return true
            }
            MENU_SETTINGS -> {
                startActivity(android.content.Intent(this, ByeDpiTestSettingsActivity::class.java))
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun startTest() {
        start.isEnabled = false
        status.text = "Testing…"
        job = lifecycleScope.launch {
            try {
                val results = ByeDpiTestRunner.run(this@ByeDpiTestActivity) { progress ->
                    runOnUiThread { showProgress(progress) }
                }
                status.text = "Test complete"
                adapter.submit(results, running = false)
            } catch (error: Throwable) {
                status.text = if (error is CancellationException) {
                    "Stopped"
                } else {
                    "Failed: ${error.message ?: error::class.java.simpleName}"
                }
            } finally {
                job = null
                start.isEnabled = true
                start.text = "START TEST"
            }
        }
        start.text = "STOP"
        start.postDelayed({ start.isEnabled = true }, 1_000)
    }

    private fun stopTest() {
        job?.cancel()
        job = null
        start.text = "START TEST"
        status.text = "Stopped"
    }

    private fun showProgress(progress: ByeDpiTestProgress) {
        adapter.submit(progress.results, progress.running, progress.current)
        status.text = when {
            progress.running && progress.current > 0 ->
                "Strategy ${progress.current} / ${progress.results.size}"
            progress.running -> "Testing…"
            progress.results.isNotEmpty() -> "Test complete"
            else -> ""
        }
    }

    private fun copyLog() {
        val lines = adapter.completedLog()
        if (lines.isBlank()) {
            Toast.makeText(this, "Nothing to copy yet", Toast.LENGTH_SHORT).show()
            return
        }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("byedpi_test", lines))
        Toast.makeText(this, "Test log copied", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private inner class StrategyAdapter : RecyclerView.Adapter<StrategyHolder>() {
        private val items = mutableListOf<ByeDpiStrategyResult>()
        private var running = false

        fun submit(results: List<ByeDpiStrategyResult>, running: Boolean, current: Int = 0) {
            this.running = running
            items.clear()
            items.addAll(
                if (running) {
                    results
                } else {
                    results.sortedWith(
                        compareByDescending<ByeDpiStrategyResult> { it.completed }
                            .thenByDescending { it.percent }
                            .thenByDescending { it.success },
                    )
                },
            )
            notifyDataSetChanged()
        }

        fun completedLog(): String {
            val builder = StringBuilder()
            for (strategy in items.filter { it.completed }) {
                builder.appendLine(strategy.command)
                builder.appendLine()
                for (site in strategy.siteResults) {
                    builder.appendLine("${site.site} - ${site.success}/${site.total}")
                }
                builder.appendLine()
                builder.appendLine("${strategy.success}/${strategy.total}")
                builder.appendLine("-------------")
            }
            return builder.toString()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StrategyHolder =
            StrategyHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_byedpi_strategy, parent, false))

        override fun onBindViewHolder(holder: StrategyHolder, position: Int) {
            holder.bind(items[position], running)
        }

        override fun getItemCount(): Int = items.size
    }

    private inner class StrategyHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val command: TextView = view.findViewById(R.id.strategy_command)
        private val progressLayout: View = view.findViewById(R.id.strategy_progress_layout)
        private val progressBar: android.widget.ProgressBar = view.findViewById(R.id.strategy_progress)
        private val result: TextView = view.findViewById(R.id.strategy_result)
        private val expandRow: View = view.findViewById(R.id.strategy_expand)
        private val expandText: TextView = view.findViewById(R.id.strategy_expand_text)
        private val expandIcon: ImageView = view.findViewById(R.id.strategy_expand_icon)
        private val apply: Button = view.findViewById(R.id.strategy_apply)
        private val sites: RecyclerView = view.findViewById(R.id.strategy_sites)

        fun bind(item: ByeDpiStrategyResult, running: Boolean) {
            command.text = item.command
            command.setOnClickListener {
                showCommandMenu(item.command)
            }

            if (item.total > 0) {
                progressLayout.visibility = View.VISIBLE
                val indeterminate = running && !item.completed
                progressBar.isIndeterminate = indeterminate
                if (!indeterminate) {
                    progressBar.max = item.total
                    progressBar.progress = item.success
                }
                result.text = "${item.success}/${item.total}"
            } else {
                progressLayout.visibility = View.GONE
            }

            apply.isEnabled = item.completed && item.success > 0
            apply.text = if (item.command.trim() == appliedCommand) "Applied" else "Apply"
            apply.setOnClickListener {
                applyToProfile(item.command)
            }

            if (item.siteResults.isNotEmpty()) {
                expandRow.visibility = View.VISIBLE
                expandText.text = if (item.isExpanded) "Hide details" else "Show details"
                expandIcon.rotation = if (item.isExpanded) 180f else 0f
                sites.visibility = if (item.isExpanded) View.VISIBLE else View.GONE
                if (item.isExpanded) {
                    sites.layoutManager = LinearLayoutManager(itemView.context)
                    sites.adapter = SiteAdapter(item.siteResults)
                }
                expandRow.setOnClickListener {
                    item.isExpanded = !item.isExpanded
                    adapter.notifyItemChanged(bindingAdapterPosition)
                }
            } else {
                expandRow.visibility = View.GONE
                sites.visibility = View.GONE
            }
        }
    }

    private fun applyToProfile(command: String) {
        val entity = if (profileId > 0L) SagerDatabase.proxyDao.getById(profileId) else null
        val outbound = entity?.outbound as? ByeDpi
        if (entity == null || outbound == null) {
            Toast.makeText(this, "Open the test from a saved ByeDPI profile", Toast.LENGTH_LONG).show()
            return
        }
        outbound.mode = "cmd"
        outbound.args = command
        entity.putOutbound(outbound)
        lifecycleScope.launch { ProfileManager.updateOutbound(entity) }
        DataStore.profileCacheStore.putString("mode", "cmd")
        DataStore.profileCacheStore.putString("args", command)
        appliedCommand = command.trim()
        adapter.notifyDataSetChanged()
        Toast.makeText(this, "Applied to this profile. Reconnect the VPN.", Toast.LENGTH_LONG).show()
    }

    private fun showCommandMenu(command: String) {
        val items = arrayOf("Apply", "Copy")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Strategy")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> applyToProfile(command)
                    1 -> {
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("strategy", command))
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private class SiteAdapter(
        private val sites: List<ByeDpiSiteResult>,
    ) : RecyclerView.Adapter<SiteAdapter.SiteHolder>() {

        class SiteHolder(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.site_name)
            val result: TextView = view.findViewById(R.id.site_result)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SiteHolder =
            SiteHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_byedpi_site_result, parent, false))

        override fun onBindViewHolder(holder: SiteHolder, position: Int) {
            val site = sites[position]
            holder.name.text = site.site
            holder.result.text = "${site.success}/${site.total}"
        }

        override fun getItemCount(): Int = sites.size
    }

    companion object {
        const val EXTRA_PROFILE_ID = "profileId"
        private const val MENU_COPY_LOG = 1
        private const val MENU_SETTINGS = 2

        fun intent(context: Context, profileId: Long): android.content.Intent =
            android.content.Intent(context, ByeDpiTestActivity::class.java)
                .putExtra(EXTRA_PROFILE_ID, profileId)
    }
}
