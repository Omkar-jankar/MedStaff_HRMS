package com.example.presentation.foundation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.data.local.LanguagePreferences
import com.example.domain.usecase.VerifyFoundationUseCase
import com.example.models.FoundationSnapshot
import com.example.models.SchemaCollectionSpec
import com.example.models.SupportedLanguage
import com.example.repositories.SchemaRegistryRepository
import com.example.services.OfflineSyncScheduler
import com.example.services.SyncReadinessState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FoundationViewModel(
    private val verifyFoundationUseCase: VerifyFoundationUseCase,
    private val schemaRegistryRepository: SchemaRegistryRepository,
    private val languagePreferences: LanguagePreferences,
    offlineSyncScheduler: OfflineSyncScheduler,
) : ViewModel() {

    private val _foundationState = MutableStateFlow<UiState<FoundationSnapshot>>(UiState.Loading)
    val foundationState: StateFlow<UiState<FoundationSnapshot>> = _foundationState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _showIdempotentOnly = MutableStateFlow(false)
    val showIdempotentOnly: StateFlow<Boolean> = _showIdempotentOnly.asStateFlow()

    val syncReadiness: StateFlow<SyncReadinessState> = offlineSyncScheduler.observeReadiness()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SyncReadinessState(isOnline = false, pendingOperations = 0),
        )

    val selectedLanguage: StateFlow<SupportedLanguage> = languagePreferences.preferredLanguage
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SupportedLanguage.ENGLISH,
        )

    val allCollections: List<SchemaCollectionSpec> = schemaRegistryRepository.getAllCollections()

    init {
        verifyFoundation()
    }

    fun verifyFoundation() {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val snapshot = verifyFoundationUseCase()
                _foundationState.value = UiState.Success(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _foundationState.value = UiState.Error(e.localizedMessage ?: "Verification failed")
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun setSchemaFilter(idempotentOnly: Boolean) {
        _showIdempotentOnly.value = idempotentOnly
    }

    fun selectLanguage(language: SupportedLanguage) {
        viewModelScope.launch {
            languagePreferences.setLanguage(language)
        }
    }

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    FoundationViewModel(
                        verifyFoundationUseCase = container.verifyFoundationUseCase,
                        schemaRegistryRepository = container.schemaRegistryRepository,
                        languagePreferences = container.languagePreferences,
                        offlineSyncScheduler = container.offlineSyncScheduler,
                    )
                }
            }
    }
}
