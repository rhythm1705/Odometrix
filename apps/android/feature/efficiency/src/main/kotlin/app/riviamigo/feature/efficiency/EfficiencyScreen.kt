package app.riviamigo.feature.efficiency

import androidx.compose.runtime.Composable
import app.riviamigo.feature.dashboards.DashboardPageShell
import app.riviamigo.feature.dashboards.DashboardViewModel

@Composable
fun EfficiencyDashboardScreen(
    dashboardViewModel: DashboardViewModel,
    showTitle: Boolean = false,
) {
    DashboardPageShell(
        slug = "efficiency",
        title = "Efficiency",
        viewModel = dashboardViewModel,
        showTitle = showTitle,
        showEfficiencyToggle = true,
    )
}
