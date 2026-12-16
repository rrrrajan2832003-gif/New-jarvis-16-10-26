package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.core.configureAppCheck
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WebWorkspaceScreen
import com.example.ui.theme.JarvisTheme
import com.example.viewmodel.JarvisViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val ROUTE_HOME = "home"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_BROWSER = "browser"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            JarvisTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: JarvisViewModel = viewModel(
                key = uid,
                factory = JarvisViewModel.factory(
                    userId = uid,
                    userName = user.displayName ?: "Commander",
                    userEmail = user.email
                )
            )
            val navController = rememberNavController()
            val openWorkspace by viewModel.shouldOpenWorkspace.collectAsStateWithLifecycle()

            LaunchedEffect(openWorkspace) {
                if (openWorkspace) {
                    viewModel.consumeWorkspaceOpenSignal()
                    navController.navigate(ROUTE_BROWSER) {
                        launchSingleTop = true
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = ROUTE_HOME
            ) {
                composable(ROUTE_HOME) {
                    JarvisHomeScreen(
                        viewModel = viewModel,
                        onOpenSettings = {
                            navController.navigate(ROUTE_SETTINGS) {
                                launchSingleTop = true
                            }
                        },
                        onOpenWebWorkspace = {
                            navController.navigate(ROUTE_BROWSER) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable(ROUTE_SETTINGS) {
                    SettingsScreen(
                        viewModel = viewModel,
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }
                composable(ROUTE_BROWSER) {
                    WebWorkspaceScreen(
                        viewModel = viewModel,
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }
            }
        }
    }
}
