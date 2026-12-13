package app.riviamigo.feature.efficiency

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import app.riviamigo.feature.dashboards.DashboardPageShell
import app.riviamigo.feature.dashboards.DashboardViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EfficiencyDashboardScreen(
    dashboardViewModel: DashboardViewModel,
) {
    DashboardPageShell(
        slug = "efficiency",
        title = "Efficiency",
        viewModel = dashboardViewModel,
        showEfficiencyToggle = true,
    )
}
