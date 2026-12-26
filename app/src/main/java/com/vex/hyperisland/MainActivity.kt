package com.vex.hyperisland

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vex.hyperisland.ui.theme.HyperIslandTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            HyperIslandTheme {
                val viewModel: IslandViewModel = viewModel()
                val settings by viewModel.settings.collectAsStateWithLifecycle()

                HyperIslandDashboard(
                    settings = settings,
                    onYOffsetChange = viewModel::setYOffset,
                    onXOffsetChange = viewModel::setXOffset,
                    onPillWidthChange = viewModel::setPillWidth,
                    onPillHeightChange = viewModel::setPillHeight,
                    onMediaEnabledChange = viewModel::setMediaEnabled,
                    onChargingEnabledChange = viewModel::setChargingEnabled,
                    onNotificationsEnabledChange = viewModel::setNotificationsEnabled,
                    onAutoExpandChange = viewModel::setAutoExpand,
                    onReset = viewModel::resetToDefaults,
                    onTestIsland = viewModel::testIsland
                )
            }
        }
    }
}
