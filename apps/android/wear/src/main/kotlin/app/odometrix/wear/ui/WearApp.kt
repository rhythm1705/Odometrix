package app.odometrix.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController

private const val ROUTE_HOME = "home"
private const val ROUTE_ACTIONS = "actions"

@Composable
fun WearApp(viewModel: WearViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    MaterialTheme {
        AppScaffold {
            if (!state.isSignedIn) {
                WearAuthSyncScreen(
                    state = state,
                    onSyncClick = viewModel::requestPhoneSync,
                )
            } else {
                val navController = rememberSwipeDismissableNavController()
                SwipeDismissableNavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                ) {
                    composable(ROUTE_HOME) {
                        WearVehicleHomeScreen(
                            state = state,
                            onRefresh = viewModel::refresh,
                            onSwitchVehicle = viewModel::selectNextVehicle,
                            onOpenActions = { navController.navigate(ROUTE_ACTIONS) },
                        )
                    }
                    composable(ROUTE_ACTIONS) {
                        WearActionsScreen(
                            state = state,
                            onExecuteAction = viewModel::executeAction,
                            onClearFeedback = viewModel::clearFeedback,
                        )
                    }
                }
            }
        }
    }
}
