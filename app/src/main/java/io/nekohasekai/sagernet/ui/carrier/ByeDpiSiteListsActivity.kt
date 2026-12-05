package io.nekohasekai.sagernet.ui.carrier

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiSiteList
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiSiteLists
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ByeDpiSiteListsActivity : ThemedActivity(R.layout.layout_byedpi_site_lists) {

    private lateinit var adapter: SiteListAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            title = "Domain lists"
            setDisplayHomeAsUpEnabled(true)
        }
        adapter = SiteListAdapter(
            onToggle = { list ->
                ByeDpiSiteLists.toggle(this, list.id)
                reload()
            },
            onEdit = { list -> showEditDialog(list) },
            onCopy = { list -> copyDomains(list) },
            onDelete = { list -> showDeleteDialog(list) },
        )
        findViewById<RecyclerView>(R.id.site_lists).apply {
            layoutManager = LinearLayoutManager(this@ByeDpiSiteListsActivity)
            adapter = this@ByeDpiSiteListsActivity.adapter
        }
        findViewById<View>(R.id.site_list_add).setOnClickListener { showAddDialog() }
        reload()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_REFRESH, Menu.NONE, "Refresh")
            .setIcon(R.drawable.ic_baseline_refresh_24)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(Menu.NONE, MENU_RESET, Menu.NONE, "Reset lists")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                finish()
                return true
            }
            MENU_REFRESH -> {
                refreshLists()
                return true
            }
            MENU_RESET -> {
                ByeDpiSiteLists.reset(this)
                reload()
                toast("Lists reset to defaults")
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun reload() {
        adapter.submit(ByeDpiSiteLists.lists(this))
    }

    private fun refreshLists() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { ByeDpiSiteLists.refresh(this@ByeDpiSiteListsActivity) }
            result.onSuccess {
                Toast.makeText(this@ByeDpiSiteListsActivity, "Lists updated", Toast.LENGTH_LONG).show()
                reload()
            }.onFailure {
                Toast.makeText(this@ByeDpiSiteListsActivity, "Update failed: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showAddDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 10)
        }
        val nameInput = EditText(this).apply { hint = "List name" }
        val domainsInput = EditText(this).apply {
            hint = "Domains, one per line"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            gravity = android.view.Gravity.TOP
        }
        content.addView(nameInput)
        content.addView(domainsInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("Add list")
            .setView(content)
            .setPositiveButton("Add") { _, _ ->
                val name = nameInput.text.toString().trim()
                val domains = domainsInput.text.toString().lines()
                    .map { it.trim() }.filter { it.isNotEmpty() }
                if (name.isEmpty()) {
                    toast("Enter a list name")
                    return@setPositiveButton
                }
                if (domains.isEmpty()) {
                    toast("Enter at least one domain")
                    return@setPositiveButton
                }
                ByeDpiSiteLists.addCustom(this, name, domains)
                reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEditDialog(list: ByeDpiSiteList) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 10)
        }
        val nameInput = EditText(this).apply {
            hint = "List name"
            setText(list.name)
        }
        val domainsInput = EditText(this).apply {
            hint = "Domains, one per line"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            gravity = android.view.Gravity.TOP
            setText(list.domains.joinToString("\n"))
        }
        content.addView(nameInput)
        content.addView(domainsInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("Edit list")
            .setView(content)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim()
                val domains = domainsInput.text.toString().lines()
                    .map { it.trim() }.filter { it.isNotEmpty() }
                if (name.isEmpty() || domains.isEmpty()) {
                    toast("Name and domains are required")
                    return@setPositiveButton
                }
                if (list.builtIn) {
                    ByeDpiSiteLists.delete(this, list.id)
                    ByeDpiSiteLists.addCustom(this, name, domains)
                } else {
                    ByeDpiSiteLists.updateCustom(this, list.id, name, domains)
                }
                reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDeleteDialog(list: ByeDpiSiteList) {
        if (list.builtIn) {
            ByeDpiSiteLists.delete(this, list.id)
            reload()
            toast("List removed. Use Reset lists to restore built-ins.")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete ${list.name}?")
            .setMessage("The custom domain list will be removed.")
            .setPositiveButton("Delete") { _, _ ->
                ByeDpiSiteLists.delete(this, list.id)
                reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun copyDomains(list: ByeDpiSiteList) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText(list.name, list.domains.joinToString("\n")))
        toast("Domains copied")
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private inner class SiteListAdapter(
        private val onToggle: (ByeDpiSiteList) -> Unit,
        private val onEdit: (ByeDpiSiteList) -> Unit,
        private val onCopy: (ByeDpiSiteList) -> Unit,
        private val onDelete: (ByeDpiSiteList) -> Unit,
    ) : RecyclerView.Adapter<SiteListHolder>() {

        private val items = mutableListOf<ByeDpiSiteList>()

        fun submit(lists: List<ByeDpiSiteList>) {
            items.clear()
            items.addAll(lists)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SiteListHolder =
            SiteListHolder(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_byedpi_site_list, parent, false),
            )

        override fun onBindViewHolder(holder: SiteListHolder, position: Int) {
            holder.bind(items[position], onToggle, onEdit, onCopy, onDelete)
        }

        override fun getItemCount(): Int = items.size
    }

    private inner class SiteListHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val name: TextView = view.findViewById(R.id.site_list_name)
        private val domains: TextView = view.findViewById(R.id.site_list_domains)
        private val check: CheckBox = view.findViewById(R.id.site_list_check)
        private val content: View = view.findViewById(R.id.site_list_content)

        fun bind(
            list: ByeDpiSiteList,
            onToggle: (ByeDpiSiteList) -> Unit,
            onEdit: (ByeDpiSiteList) -> Unit,
            onCopy: (ByeDpiSiteList) -> Unit,
            onDelete: (ByeDpiSiteList) -> Unit,
        ) {
            name.text = list.name
            val preview = list.domains.take(5).joinToString("\n")
            domains.text = if (list.domains.size > 5) "$preview\n…" else preview
            check.setOnCheckedChangeListener(null)
            check.isChecked = list.active
            check.setOnCheckedChangeListener { _, _ -> onToggle(list) }
            content.setOnClickListener {
                val options = if (list.builtIn) {
                    arrayOf("Copy domains", "Delete list")
                } else {
                    arrayOf("Edit list", "Copy domains", "Delete list")
                }
                MaterialAlertDialogBuilder(itemView.context)
                    .setTitle(list.name)
                    .setItems(options) { _, which ->
                        when {
                            list.builtIn && which == 0 -> onCopy(list)
                            list.builtIn && which == 1 -> onDelete(list)
                            !list.builtIn && which == 0 -> onEdit(list)
                            !list.builtIn && which == 1 -> onCopy(list)
                            !list.builtIn && which == 2 -> onDelete(list)
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private companion object {
        const val MENU_REFRESH = 1
        const val MENU_RESET = 2
    }
}
