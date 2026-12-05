package io.nekohasekai.sagernet.ui.carrier

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiSiteLists
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiStore
import io.nekohasekai.sagernet.ui.ThemedActivity

class ByeDpiTestSettingsActivity : ThemedActivity(R.layout.layout_config_settings) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            title = "Test settings"
            setDisplayHomeAsUpEnabled(true)
        }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings, ByeDpiTestSettingsFragment())
                .commit()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}

class ByeDpiTestSettingsFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.sharedPreferencesName = ByeDpiStore.PREFS
        setPreferencesFromResource(R.xml.byedpi_test_preferences, rootKey)

        findPreference<Preference>("site_lists")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), ByeDpiSiteListsActivity::class.java))
            true
        }
        findPreference<SwitchPreferenceCompat>("test_use_custom")?.setOnPreferenceChangeListener { _, newValue ->
            findPreference<EditTextPreference>("test_custom_commands")?.isEnabled = newValue as Boolean
            true
        }
        updateState()
    }

    override fun onResume() {
        super.onResume()
        updateState()
    }

    private fun updateState() {
        val selected = ByeDpiSiteLists.selectedNames(requireContext())
        findPreference<Preference>("site_lists")?.summary =
            selected.ifBlank { "No lists selected" }
        val custom = findPreference<SwitchPreferenceCompat>("test_use_custom")?.isChecked == true
        findPreference<EditTextPreference>("test_custom_commands")?.isEnabled = custom
    }
}
