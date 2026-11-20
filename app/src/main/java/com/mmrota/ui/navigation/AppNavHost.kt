package com.mmrota.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mmrota.ui.screen.ExportScreen
import com.mmrota.ui.screen.FiltersScreen
import com.mmrota.ui.screen.HomeScreen
import com.mmrota.ui.screen.RideDetailScreen
import com.mmrota.ui.screen.SettingsScreen
import com.mmrota.ui.screen.StatisticsScreen
import com.mmrota.ui.screen.VehicleCostsScreen
import com.mmrota.ui.viewmodel.MainViewModel

@Composable
fun AppNavHost(viewModel: MainViewModel) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                viewModel = viewModel,
                onNavigateToRideDetail = { ride -> navController.navigate("ride_detail/${ride.id}") },
                onNavigateToSettings = { navController.navigate("settings") },
                onNavigateToStatistics = { navController.navigate("statistics") },
                onNavigateToVehicleCosts = { navController.navigate("vehicle_costs") },
                onNavigateToFilters = { navController.navigate("filters") },
                onNavigateToExport = { navController.navigate("export") }
            )
        }

        composable(
            route = "ride_detail/{rideId}",
            arguments = listOf(navArgument("rideId") { type = NavType.StringType })
        ) { backStackEntry ->
            RideDetailScreen(
                viewModel = viewModel,
                rideId = backStackEntry.arguments?.getString("rideId").orEmpty(),
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable("settings") {
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToVehicleCosts = { navController.navigate("vehicle_costs") },
                onNavigateToFilters = { navController.navigate("filters") },
                onNavigateToExport = { navController.navigate("export") }
            )
        }

        composable("statistics") {
            StatisticsScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
        }

        composable("vehicle_costs") {
            VehicleCostsScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
        }

        composable("filters") {
            FiltersScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
        }

        composable("export") {
            ExportScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
        }
    }
}
