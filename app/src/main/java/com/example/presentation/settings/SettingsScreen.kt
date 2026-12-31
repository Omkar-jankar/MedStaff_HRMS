package com.example.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.CheckState
import com.example.models.SupportedLanguage
import com.example.presentation.components.DiagnosticRow
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader

@Composable
fun SettingsScreen(
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionHeader(title = stringResource(R.string.section_language))
            }

            item {
                FoundationCard {
                    Column(modifier = Modifier.selectableGroup()) {
                        LanguageOptionRow(
                            label = stringResource(R.string.lang_english),
                            selected = selectedLanguage == SupportedLanguage.ENGLISH,
                            onClick = { onLanguageSelected(SupportedLanguage.ENGLISH) },
                            testTag = "lang_option_en",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        LanguageOptionRow(
                            label = stringResource(R.string.lang_marathi),
                            selected = selectedLanguage == SupportedLanguage.MARATHI,
                            onClick = { onLanguageSelected(SupportedLanguage.MARATHI) },
                            testTag = "lang_option_mr",
                        )
                        Text(
                            text = stringResource(R.string.lang_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp, top = 4.dp),
                        )
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.section_sdk_readiness))
            }

            item {
                FoundationCard {
                    Column {
                        DiagnosticRow(
                            icon = Icons.Outlined.Key,
                            label = stringResource(R.string.label_auth_sdk),
                            detail = stringResource(R.string.settings_auth_detail),
                            state = CheckState.READY,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        DiagnosticRow(
                            icon = Icons.Outlined.NotificationsActive,
                            label = stringResource(R.string.label_fcm_sdk),
                            detail = stringResource(R.string.settings_fcm_detail),
                            state = CheckState.READY,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        DiagnosticRow(
                            icon = Icons.Outlined.Sync,
                            label = stringResource(R.string.label_pending_queue),
                            detail = stringResource(R.string.settings_room_detail),
                            state = CheckState.VERIFIED,
                        )
                    }
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_roadmap_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.settings_roadmap_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
