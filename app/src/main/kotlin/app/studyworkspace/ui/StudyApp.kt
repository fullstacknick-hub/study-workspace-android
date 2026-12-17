package app.studyworkspace.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.List
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.studyworkspace.data.AppViewModel
import app.studyworkspace.ui.screens.CardScreen
import app.studyworkspace.ui.screens.LibraryScreen
import app.studyworkspace.ui.screens.ProjectsScreen
import app.studyworkspace.ui.screens.ReaderScreen
import app.studyworkspace.ui.screens.SettingsScreen
import app.studyworkspace.ui.screens.StudyScreen

private enum class Tab(val label: String) { Study("Study"), Library("Library"), Projects("Projects") }

/**
 * Three destinations: Study (the start screen that says what to do next), Library and
 * Projects. Settings sits in the top bar. The navigation suite shows a bar on phones and
 * a rail on tablets.
 */
@Composable
fun StudyApp(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    var tab by rememberSaveable { mutableStateOf(Tab.Study) }

    NavHost(nav, startDestination = "home") {
        composable("home") {
            NavigationSuiteScaffold(navigationSuiteItems = {
                Tab.entries.forEach { t ->
                    item(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.Study -> Icons.Outlined.Home
                                    Tab.Library -> Icons.Outlined.List
                                    Tab.Projects -> Icons.Outlined.Create
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }) {
                when (tab) {
                    Tab.Study -> StudyScreen(
                        state = state,
                        onContinueReading = { nav.navigate("reader") },
                        onOpenCard = { vm.openCard(it); nav.navigate("card") },
                        onSettings = { nav.navigate("settings") },
                    )
                    Tab.Library -> LibraryScreen(state, onOpenChapter = { nav.navigate("reader") }, onSettings = { nav.navigate("settings") })
                    Tab.Projects -> ProjectsScreen()
                }
            }
        }
        composable("reader") {
            ReaderScreen(
                state = state,
                vm = vm,
                onBack = { nav.popBackStack() },
                onCardCreated = { nav.navigate("card") },
            )
        }
        composable("card") {
            CardScreen(
                state = state,
                vm = vm,
                onBack = { vm.closeCard(); nav.popBackStack() },
                onDone = { vm.closeCard(); tab = Tab.Study; nav.popBackStack("home", inclusive = false) },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("settings") {
            SettingsScreen(state, vm, onBack = { nav.popBackStack() })
        }
    }
}
