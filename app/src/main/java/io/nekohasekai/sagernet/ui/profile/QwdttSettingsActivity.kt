package io.nekohasekai.sagernet.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkApiJoin
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkCallCreator
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkCredsProvider
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkLoginActivity
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkSession
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.stripVkUrl
import io.nekohasekai.sagernet.outbound.types.Qwdtt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** qWDTT profile: server, VK account/calls, transport and loopback ports. */
class QwdttSettingsActivity : BindingSettingsActivity<Qwdtt>() {

    private var vkStatus: Preference? = null
    private var vkLogin: Preference? = null
    private var credsStatus: Preference? = null
    private var vkHashes: EditTextPreference? = null
    private var vkAccountCategory: Preference? = null
    private var vkCallsCategory: Preference? = null
    private var teamsCategory: Preference? = null
    private var teamsStatus: Preference? = null
    private var accountPerHash: Preference? = null
    private var vkMode = "teams"

    override fun createEntity() = Qwdtt()

    override val preferencesResource = R.xml.qwdtt_preferences

    init {
        pbm.text("name")
        pbm.text("server")
        pbm.int("serverPort")
        pbm.text("password")
        pbm.text("vkHashes")
        pbm.text("workers")
        pbm.text("vkAuthMode")
        pbm.text("captchaMode")
        pbm.int("accountPerHash")
        pbm.text("obfs")
        pbm.text("turnTransport")
        pbm.text("turnHost")
        pbm.text("goDns")
        pbm.text("dnsFallback")
        pbm.int("internalPort")
        pbm.int("socksPort")
        pbm.bool("noDtls")
    }

    override fun PreferenceFragmentCompat.onPreferencesCreated() {
        portInput("serverPort")
        portInput("internalPort")
        portInput("socksPort")
        passwordSummary("password")

        vkStatus = findPreference("vk_status")
        vkLogin = findPreference("vk_login")
        credsStatus = findPreference("creds_status")
        vkHashes = findPreference("vkHashes")
        vkAccountCategory = findPreference("vk_account_category")
        vkCallsCategory = findPreference("vk_calls_category")
        teamsCategory = findPreference("teams_category")
        teamsStatus = findPreference("teams_status")
        accountPerHash = findPreference("accountPerHash")

        val modePref = findPreference<androidx.preference.DropDownPreference>("vkAuthMode")
        vkMode = modePref?.value ?: "teams"
        modePref?.setOnPreferenceChangeListener { _, newValue ->
            vkMode = newValue?.toString() ?: "teams"
            view?.post { refreshVk() }
            true
        }
        findPreference<Preference>("teams_reset")?.setOnPreferenceClickListener {
            Qwdtt.teamsCacheFile(this@QwdttSettingsActivity).delete()
            toast("VK Teams cache deleted")
            refreshVk()
            true
        }

        vkLogin?.setOnPreferenceClickListener {
            startActivity(Intent(this@QwdttSettingsActivity, VkLoginActivity::class.java))
            true
        }
        findPreference<Preference>("vk_logout")?.setOnPreferenceClickListener {
            VkSession.clear(this@QwdttSettingsActivity)
            VkCredsProvider.clear(this@QwdttSettingsActivity)
            toast("VK session and TURN credentials deleted")
            refreshVk()
            true
        }
        findPreference<Preference>("create_call")?.setOnPreferenceClickListener {
            createCall()
            true
        }
        findPreference<Preference>("test_join")?.setOnPreferenceClickListener {
            testJoin()
            true
        }
        refreshVk()
    }

    override fun onResume() {
        super.onResume()
        refreshVk()
    }

    private fun refreshVk() {
        val teams = vkMode == "teams"
        val account = vkMode == "account"
        vkAccountCategory?.isVisible = account
        vkCallsCategory?.isVisible = account
        teamsCategory?.isVisible = teams
        accountPerHash?.isVisible = account

        val teamsCache = Qwdtt.teamsCacheFile(this)
        teamsStatus?.summary = if (teamsCache.isFile) {
            val ageMin = (System.currentTimeMillis() - teamsCache.lastModified()) / 60_000
            "${teamsCache.length() / 1024} KB, ${ageMin} min old; reused while valid"
        } else {
            "Empty; a room is created on the first connect"
        }

        val signedIn = VkSession.hasSession(this)
        if (signedIn) {
            VkSession.persistCookies(this)
        }
        vkStatus?.summary = if (signedIn) {
            "Signed in. VK cookies stay on this device."
        } else {
            "Not signed in. Account mode needs a VK session to get TURN credentials."
        }
        vkLogin?.title = if (signedIn) "Sign in to another VK account" else "Sign in to VK"

        val creds = VkCredsProvider.credsFile(this)
        credsStatus?.summary = if (creds.isFile) {
            val ageMin = (System.currentTimeMillis() - creds.lastModified()) / 60_000
            val calls = runCatching {
                JSONObject(creds.readText()).optJSONObject("hashes")?.length() ?: 0
            }.getOrDefault(0)
            "$calls call(s), ${ageMin} min old; refreshed when the profile connects"
        } else {
            "None yet; requested automatically when the profile connects"
        }
    }

    private fun createCall() {
        if (!VkSession.hasSession(this)) {
            toast("Sign in to VK first")
            return
        }
        lifecycleScope.launch {
            val result = VkCallCreator.createHash(this@QwdttSettingsActivity)
            result.onSuccess { hash ->
                val link = "https://vk.com/call/join/$hash"
                copy(link)
                val current = vkHashes?.text?.trim().orEmpty()
                val existing = current.split(',', ';', ' ', '\n', '\t')
                    .map { stripVkUrl(it.trim()) }
                    .filter { it.isNotEmpty() }
                if (hash !in existing) {
                    vkHashes?.text = if (current.isEmpty()) hash else "$current, $hash"
                }
                MaterialAlertDialogBuilder(this@QwdttSettingsActivity)
                    .setTitle("VK call created")
                    .setMessage(
                        "The call link is copied and added to this profile:\n\n$link\n\n" +
                            "Press Apply to save the profile, then reconnect the VPN.",
                    )
                    .setPositiveButton("OK", null)
                    .show()
            }.onFailure {
                toast("Could not create a VK call: ${it.message}")
            }
            refreshVk()
        }
    }

    private fun testJoin() {
        if (!VkSession.hasSession(this)) {
            toast("Sign in to VK first")
            return
        }
        val hash = vkHashes?.text.orEmpty()
            .split(',', ';', ' ', '\n', '\t')
            .map { stripVkUrl(it.trim()) }
            .firstOrNull { it.length >= 8 }
        if (hash == null) {
            toast("Add a VK call link or hash to this profile first")
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                VkApiJoin.join(this@QwdttSettingsActivity, hash)
            }
            result.onSuccess {
                MaterialAlertDialogBuilder(this@QwdttSettingsActivity)
                    .setTitle("TURN credentials received")
                    .setMessage("Servers: ${it.urls.size}\n\n" + it.urls.joinToString("\n"))
                    .setPositiveButton("OK", null)
                    .show()
            }.onFailure {
                toast("Join failed: ${it.message}")
            }
        }
    }

    private fun copy(text: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("VK call", text))
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }
}
