package com.rudnam.thirty.ui.settings

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.thirty.AppLanguage
import com.rudnam.thirty.BuildConfig
import com.rudnam.thirty.R
import com.rudnam.thirty.currentAppLanguage
import com.rudnam.thirty.setAppLanguage
import com.rudnam.thirty.core.designsystem.component.Eyebrow
import com.rudnam.thirty.core.designsystem.component.Hairline
import com.rudnam.thirty.core.designsystem.component.ErrorText
import com.rudnam.thirty.core.designsystem.component.Hint
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.core.designsystem.component.PrimaryButton
import com.rudnam.thirty.core.designsystem.component.SecondaryButton
import com.rudnam.thirty.core.designsystem.component.Segmented
import com.rudnam.thirty.core.designsystem.component.SettingRow
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.datastore.Appearance
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.ui.DayText
import com.rudnam.thirty.core.ui.TimeDialog
import com.rudnam.thirty.core.ui.currentLocale
import com.rudnam.thirty.core.ui.is24Hour
import com.rudnam.thirty.core.ui.momentName
import com.rudnam.thirty.core.ui.SubPage
import com.rudnam.thirty.core.ui.problem
import com.rudnam.thirty.system.SystemEffects
import com.rudnam.thirty.widget.ThreadWidgetProvider
import com.rudnam.thirty.widget.TodayWidgetProvider
import com.rudnam.thirty.core.ui.Tab
import com.rudnam.thirty.core.ui.TabBar
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

fun NavGraphBuilder.settingsScreen(onTab: (Tab) -> Unit, onLeaveDemo: () -> Unit) {
    composable<SettingsRoute> {
        val viewModel: SettingsViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        // Asked again each time the page shows: the user may have just allowed it.
        var exact by remember { mutableStateOf(true) }
        LifecycleResumeEffect(Unit) {
            exact = SystemEffects.exactAlarms(context)
            onPauseOrDispose {}
        }
        val manager = AppWidgetManager.getInstance(context)
        val canPin = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager?.isRequestPinAppWidgetSupported == true
        Page {
            SettingsScreen(
                state,
                viewModel,
                onTab = onTab,
                onLeaveDemo = onLeaveDemo,
                language = currentAppLanguage(context),
                onLanguage = { lang -> (context as? Activity)?.let { setAppLanguage(it, lang) } },
                onExactAlarms = if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))) }
                } else {
                    null
                },
                onPinTodayWidget = if (canPin) {
                    { manager.requestPinAppWidget(ComponentName(context, TodayWidgetProvider::class.java), null, null) }
                } else {
                    null
                },
                onPinThreadWidget = if (canPin) {
                    { manager.requestPinAppWidget(ComponentName(context, ThreadWidgetProvider::class.java), null, null) }
                } else {
                    null
                },
            )
        }
    }
}

/** The settings page: the day's moments, the appearance, the language, the account. */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    onTab: (Tab) -> Unit,
    onLeaveDemo: () -> Unit,
    language: AppLanguage = AppLanguage.System,
    onLanguage: (AppLanguage) -> Unit = {},
    /** Alarms on the minute aren't allowed: this asks for them. */
    onExactAlarms: (() -> Unit)? = null,
    onPinTodayWidget: (() -> Unit)? = null,
    onPinThreadWidget: (() -> Unit)? = null,
    version: String = BuildConfig.VERSION_NAME,
) {
    val me = state.me
    var editing by rememberSaveable { mutableStateOf<Moment?>(null) }
    SubPage(onBack = null, title = stringResource(R.string.settings), tabs = { TabBar(Tab.Settings, onTab) }) {
        Section(stringResource(R.string.your_day), first = true) {
            Hint(stringResource(R.string.your_day_hint), Modifier.padding(bottom = 4.dp))
            Moment.entries.forEach { moment ->
                SettingRow(
                    momentName(moment),
                    onClick = { editing = moment },
                    trailing = {
                        val colors = ThirtyTheme.colors
                        Text(
                            DayText.time(state.moments.of(moment), currentLocale, is24Hour),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = colors.text,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    },
                )
            }
            if (onExactAlarms != null) {
                SettingRow(stringResource(R.string.exact_alarms), detail = stringResource(R.string.exact_alarms_off), onClick = onExactAlarms)
            }
        }
        Section(stringResource(R.string.appearance)) {
            val choices = listOf(Appearance.System, Appearance.Light, Appearance.Dark)
            Segmented(
                options = listOf(stringResource(R.string.appearance_auto), stringResource(R.string.appearance_light), stringResource(R.string.appearance_dark)),
                selected = choices.indexOf(state.appearance),
                onSelect = { actions.setAppearance(choices[it]) },
            )
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge, color = ThirtyTheme.colors.text)
            Spacer(Modifier.height(8.dp))
            val languages = listOf(AppLanguage.System, AppLanguage.English, AppLanguage.Japanese)
            Segmented(
                options = listOf(stringResource(R.string.appearance_auto), "English", "日本語"),
                selected = languages.indexOf(language),
                onSelect = { onLanguage(languages[it]) },
            )
        }
        if (onPinTodayWidget != null || onPinThreadWidget != null) {
            Section(stringResource(R.string.widgets_section)) {
                Hint(stringResource(R.string.widgets_hint), Modifier.padding(bottom = 4.dp))
                if (onPinTodayWidget != null) {
                    SettingRow(
                        stringResource(R.string.widget_today_label),
                        detail = stringResource(R.string.widget_today_description),
                        onClick = onPinTodayWidget,
                        trailing = { Text(stringResource(R.string.widget_add), style = MaterialTheme.typography.labelLarge, color = ThirtyTheme.colors.ember) },
                    )
                }
                if (onPinThreadWidget != null) {
                    SettingRow(
                        stringResource(R.string.widget_thread_label),
                        detail = stringResource(R.string.widget_thread_description),
                        onClick = onPinThreadWidget,
                        trailing = { Text(stringResource(R.string.widget_add), style = MaterialTheme.typography.labelLarge, color = ThirtyTheme.colors.ember) },
                    )
                }
            }
        }
        Section(stringResource(R.string.account)) {
            if (me != null) SettingRow(stringResource(R.string.signed_in_as), detail = me.email)
            if (me?.demo == true) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(stringResource(R.string.demo_create), onLeaveDemo, Modifier.fillMaxWidth())
                    SecondaryButton(stringResource(R.string.end_demo), actions::signOut, Modifier.fillMaxWidth())
                }
            } else {
                SecondaryButton(stringResource(R.string.sign_out), actions::signOut, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (me?.demo != true) {
            LinkButton(stringResource(R.string.delete_account), actions::askToDelete, danger = true)
        }
        Hint(stringResource(R.string.version, version), Modifier.padding(start = 8.dp))
    }
    editing?.let { moment ->
        TimeDialog(
            state.moments.of(moment),
            onPick = {
                editing = null
                actions.setMoment(moment, it)
            },
            onDismiss = { editing = null },
            title = momentName(moment),
        )
    }
    if (state.deleting && me != null) DeleteDialog(state, me.hasPassword, me.email, actions)
}

/** A part of the page on the paper: a hairline above (but the first), its name small, then its rows. */
@Composable
private fun Section(title: String, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        if (!first) Hairline(0f, Modifier.padding(bottom = 20.dp))
        Eyebrow(title, Modifier.padding(bottom = 6.dp))
        content()
    }
}

/** Deleting the account, confirmed with the password (or the email, for an account that signs in with Google). */
@Composable
private fun DeleteDialog(state: SettingsUiState, withPassword: Boolean, email: String, actions: SettingsActions) {
    var confirmation by rememberSaveable { mutableStateOf("") }
    val colors = ThirtyTheme.colors
    AlertDialog(
        onDismissRequest = { if (!state.busy) actions.cancelDelete() },
        containerColor = colors.surface,
        title = { Text(stringResource(R.string.delete_account)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.delete_account_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    confirmation,
                    { confirmation = it },
                    label = { Text(stringResource(if (withPassword) R.string.delete_password else R.string.delete_email)) },
                    placeholder = if (withPassword) null else ({ Text(email) }),
                    singleLine = true,
                    visualTransformation = if (withPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (withPassword) KeyboardType.Password else KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                state.problem?.problem()?.let { ErrorText(it) }
            }
        },
        confirmButton = {
            PrimaryButton(stringResource(R.string.delete_confirm), { actions.delete(confirmation) }, enabled = confirmation.isNotBlank() && !state.busy, danger = true)
        },
        dismissButton = { LinkButton(stringResource(R.string.cancel), actions::cancelDelete, enabled = !state.busy, quiet = true) },
    )
}
