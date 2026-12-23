package io.nekohasekai.sagernet.ui.profile

import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.activity.result.contract.ActivityResultContracts
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.ui.carrier.ByeDpiTestActivity

/** ByeDPI profile: loopback port, strategy mode and every desync option. */
class ByeDpiSettingsActivity : BindingSettingsActivity<ByeDpi>() {

    override fun createEntity() = ByeDpi()

    override val preferencesResource = R.xml.byedpi_preferences

    private val testLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            recreate()
        }
    }

    init {
        pbm.text("name")
        pbm.int("serverPort")
        pbm.text("mode")
        pbm.text("args")
        pbm.int("maxConnections")
        pbm.bool("disableUdp")
        pbm.int("bufferSize")
        pbm.int("defaultTtl")
        pbm.bool("noDomain")
        pbm.bool("desyncHttp")
        pbm.bool("desyncHttps")
        pbm.bool("desyncUdp")
        pbm.text("desyncMethod")
        pbm.int("splitPosition")
        pbm.bool("splitAtHost")
        pbm.int("fakeTtl")
        pbm.text("fakeSni")
        pbm.int("fakeOffset")
        pbm.text("oobChar")
        pbm.bool("hostMixedCase")
        pbm.bool("domainMixedCase")
        pbm.bool("hostRemoveSpaces")
        pbm.bool("tlsRecordSplit")
        pbm.int("tlsRecordSplitPosition")
        pbm.bool("tlsRecordSplitAtSni")
        pbm.text("hostsMode")
        pbm.text("hosts")
        pbm.bool("tcpFastOpen")
        pbm.int("udpFakeCount")
        pbm.bool("dropSack")
    }

    override fun PreferenceFragmentCompat.onPreferencesCreated() {
        portInput("serverPort")
        val args = findPreference<EditTextPreference>("args")
        val uiOptions = findPreference<PreferenceCategory>("ui_options")
        onMenu("mode") { mode ->
            args?.isEnabled = mode == "cmd"
            uiOptions?.isVisible = mode != "cmd"
        }

        val profileId = DataStore.editingId
        findPreference<Preference>("test_strategies")?.apply {
            isEnabled = profileId != 0L
            if (profileId == 0L) summary = "Save the profile first"
            setOnPreferenceClickListener {
                if (profileId != 0L) {
                    testLauncher.launch(ByeDpiTestActivity.intent(requireContext(), profileId))
                }
                true
            }
        }
    }
}
