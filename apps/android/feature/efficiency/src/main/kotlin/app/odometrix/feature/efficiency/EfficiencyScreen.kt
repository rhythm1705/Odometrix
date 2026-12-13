package app.odometrix.feature.efficiency

import androidx.compose.runtime.Composable
import app.odometrix.feature.dashboards.DashboardPageShell
import app.odometrix.feature.dashboards.DashboardViewModel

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
