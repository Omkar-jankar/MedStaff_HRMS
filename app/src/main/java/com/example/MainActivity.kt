package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.MedStaffApplication
import com.example.models.SupportedLanguage
import com.example.navigation.MedStaffNavHost
import com.example.presentation.auth.SuperAdminAuthViewModel
import com.example.presentation.auth.UnifiedAuthViewModel
import com.example.presentation.foundation.FoundationViewModel
import com.example.ui.theme.MedStaffTheme
import com.example.utils.LocaleHelper

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as MedStaffApplication).container
        setContent {
            val viewModel: FoundationViewModel = viewModel(
                factory = FoundationViewModel.provideFactory(container),
            )
            val authViewModel: SuperAdminAuthViewModel = viewModel(
                factory = SuperAdminAuthViewModel.provideFactory(container),
            )
            val unifiedAuthViewModel: UnifiedAuthViewModel = viewModel(
                factory = UnifiedAuthViewModel.provideFactory(container),
            )
            val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
            val baseContext = LocalContext.current
            val localizedContext = remember(baseContext, selectedLanguage) {
                LocaleHelper.createLocalizedContext(baseContext, selectedLanguage.code)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
            ) {
                MedStaffTheme(isMarathi = selectedLanguage == SupportedLanguage.MARATHI) {
                    MedStaffNavHost(
                        container = container,
                        viewModel = viewModel,
                        authViewModel = authViewModel,
                        unifiedAuthViewModel = unifiedAuthViewModel,
                    )
                }
            }
        }
    }
}
