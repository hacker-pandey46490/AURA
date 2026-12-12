package com.aura.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.aura.core.model.SafetyRules
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.aura.automation.AuraAccessibilityService
import com.aura.core.graph.TaskGraph

class MainActivity : ComponentActivity() {

    private val settingsStore by lazy { AiSettingsStore(this) }
    private val scriptStore by lazy { ScriptStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HomeScreen(
                onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onOpenAppInfo = {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                    )
                },
                onRunDemo = ::runDemo,
                onStartGraph = ::startGraph,
                onStartAgent = ::startAgent,
                onStop = { AuraAccessibilityService.instance?.stopAutomation() },
                settingsStore = settingsStore,
                scriptStore = scriptStore,
                appNames = ::launchableAppNames,
            )
        }
    }

    private fun runDemo() {
        val service = AuraAccessibilityService.instance
        if (service == null) {
            toastServiceOff()
            return
        }
        startActivity(Intent(Settings.ACTION_SETTINGS))
        service.startDemo()
    }

    private fun startGraph(graph: TaskGraph, holdOnFailure: Boolean) {
        val service = AuraAccessibilityService.instance
        if (service == null) {
            toastServiceOff()
            return
        }
        service.startGraph(graph, holdOnFailure)
    }

    private fun startAgent(goal: String) {
        val service = AuraAccessibilityService.instance
        if (service == null) {
            toastServiceOff()
            return
        }
        val settings = settingsStore.load()
        if (!settings.isConfigured) {
            Toast.makeText(this, "Set up the AI first (AI settings)", Toast.LENGTH_LONG).show()
            return
        }
        val names = if (settings.shareAppNames) launchableAppNames() else emptyList()
        service.startAgent(goal, createProvider(settings), names, SafetyRules.parse(settings.rules))
        // Leave AURA so the agent can see and use the other apps.
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Names of launcher apps, shared with the AI only if the user switched that on. */
    @Suppress("DEPRECATION")
    private fun launchableAppNames(): List<String> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(query, 0)
            .map { it.loadLabel(packageManager).toString() }
            .distinct()
            .sorted()
            .take(150)
    }

    private fun toastServiceOff() {
        Toast.makeText(this, "Enable the AURA accessibility service first", Toast.LENGTH_LONG).show()
    }
}
