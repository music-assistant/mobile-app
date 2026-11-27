package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.measuring
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionViewModel.Microphone
import io.music_assistant.client.ui.utils.KeepScreenOn
import io.music_assistant.client.ui.utils.OverflowMenuOption
import io.music_assistant.client.ui.utils.ToastDuration
import io.music_assistant.client.ui.utils.ToastHost
import io.music_assistant.client.ui.utils.rememberToastState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_action
import musicassistantclient.room_correction.generated.resources.room_correction_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_discard
import musicassistantclient.room_correction.generated.resources.room_correction_discard_text_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_discard_title_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_phone_check
import musicassistantclient.room_correction.generated.resources.room_correction_replace
import musicassistantclient.room_correction.generated.resources.room_correction_replace_text
import musicassistantclient.room_correction.generated.resources.room_correction_replace_title
import musicassistantclient.room_correction.generated.resources.room_correction_replace_unsaved_text
import musicassistantclient.room_correction.generated.resources.room_correction_replace_unsaved_text_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_stay_here
import musicassistantclient.room_correction.generated.resources.room_correction_step_measure
import musicassistantclient.room_correction.generated.resources.room_correction_step_microphone
import musicassistantclient.room_correction.generated.resources.room_correction_step_prepare
import musicassistantclient.room_correction.generated.resources.room_correction_step_volume
import musicassistantclient.room_correction.generated.resources.room_correction_stop
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_text
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Room correction of one player: its saved corrections, and the steps of a measurement. A link [opening] opens the
 * setup or joins a measurement, and [onLink] opens a room correction link that arrives.
 */
@Composable
internal fun RoomCorrectionScreen(
    playerId: String,
    playerName: String,
    opening: RoomCorrectionLink?,
    onClose: () -> Unit,
    onLink: (RoomCorrectionLink) -> Unit,
    playerControls: @Composable (playerId: String, playerName: String) -> Unit,
) {
    val viewModel = koinViewModel<RoomCorrectionViewModel> { parametersOf(playerId, opening) }
    val profilesViewModel = koinViewModel<RoomCorrectionProfilesViewModel> { parametersOf(playerId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
    val preview by viewModel.preview.state.collectAsStateWithLifecycle()
    val session = state.session
    val page = state.page
    var confirmStop by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf<(() -> Unit)?>(null) }
    val toastState = rememberToastState()
    // Each shows on its own, because the error of a measurement stays until the next command.
    val measurementError = state.error?.let { errorText(it) }
    LaunchedEffect(measurementError) { measurementError?.let { toastState.showToast(it, ToastDuration.LONG) } }
    val profilesError = profilesState.error?.let { errorText(it) }
    LaunchedEffect(profilesError) { profilesError?.let { toastState.showToast(it, ToastDuration.LONG) } }
    val previewError = preview.error?.let { errorText(it) }
    LaunchedEffect(previewError) { previewError?.let { toastState.showToast(it, ToastDuration.LONG) } }

    LifecycleStartEffect(viewModel) {
        viewModel.setForeground(true)
        onStopOrDispose { viewModel.setForeground(false) }
    }
    KeepScreenOn(enabled = page.microphone)
    // The steps of a measurement turn with a phone held upside down.
    val hold = rememberPhoneHold(enabled = page.stepNumber != null && state.phoneAtBottom)
    val upsideDown = hold.upsideDownOnScreen
    LaunchedEffect(hold.turnedOver, page == Page.PREPARE) {
        if (page == Page.PREPARE) viewModel.phoneTurned(hold.turnedOver)
    }
    val feedback = rememberFeedback()
    LaunchedEffect(viewModel) { viewModel.spotRecorded.collect { feedback.vibrate() } }
    // The BackHandler of the nav module does nothing on iOS.
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None)) {
        when {
            state.countdown != null -> viewModel.cancelCountdown()
            page == Page.PROFILES -> onClose()
            page == Page.SETUP -> viewModel.closeSetup()
            page == Page.INTRO -> viewModel.showIntro(false)
            page == Page.NAME -> viewModel.nameResult(false)
            page == Page.SOUND -> viewModel.changeSound(false)
            page == Page.CALIBRATION -> viewModel.chooseMicrophone(Microphone.PHONE_BOTTOM)
            session?.measuring == true -> confirmStop = true
            viewModel.hasUnsavedChanges() -> confirmDiscard = viewModel::restart
            else -> viewModel.restart()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        TurnableContent(upsideDown) {
            Column(Modifier.fillMaxSize()) {
                RoomCorrectionTopBar(
                    title = stringResource(Res.string.room_correction_action),
                    subtitle = playerName,
                    experimental = page == Page.PROFILES,
                    onClose = {
                        when {
                            session?.measuring == true -> {
                                viewModel.cancelCountdown()
                                confirmStop = true
                            }

                            viewModel.hasUnsavedChanges() -> confirmDiscard = onClose
                            else -> onClose()
                        }
                    },
                )
                page.stepNumber?.let { current ->
                    StepIndicator(
                        current,
                        labels = listOf(
                            stringResource(
                                if (state.measuringWith == Microphone.CALIBRATED) {
                                    Res.string.room_correction_step_microphone
                                } else {
                                    Res.string.room_correction_step_prepare
                                },
                            ),
                            stringResource(Res.string.room_correction_step_volume),
                            stringResource(Res.string.room_correction_phone_check),
                            stringResource(Res.string.room_correction_step_measure),
                        ),
                    )
                }
                AnimatedContent(
                    targetState = page,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.padding(top = 8.dp),
                    label = "step",
                ) { shown ->
                    // The page fading out still reads the latest session, so each page copes with any state.
                    when {
                        shown == Page.PROFILES -> ProfilesStep(
                            profilesState,
                            playerName,
                            profilesViewModel,
                            actions = { MeasureEntry(state, profilesState.profiles, viewModel::openSetup) },
                            header = { ProfilesHeader(state, viewModel) },
                            profileOptions = { profile ->
                                listOfNotNull(
                                    OverflowMenuOption(stringResource(Res.string.room_correction_adjust)) {
                                        val adjust = { viewModel.adjust(profile.profileId) }
                                        val asks = viewModel.dropsOpenChanges(profile.profileId)
                                        if (asks) confirmDiscard = adjust else adjust()
                                    }.takeIf { !state.busy },
                                )
                            },
                        )
                        shown == Page.INTRO -> IntroStep(state.mode, state.busy, onGotIt = viewModel::start)
                        shown == Page.SETUP || session == null -> SetupStep(
                            state,
                            viewModel,
                            onStart = { viewModel.showIntro(true) },
                        )

                        shown == Page.PREPARE -> PrepareStep(
                            hold.turnedOver,
                            onMicrophone = viewModel::chooseMicrophone,
                        )

                        shown == Page.CALIBRATION -> CalibrationStep(
                            session,
                            state,
                            onContinue = viewModel::calibratedMicrophoneReady,
                            onReconnect = viewModel::reconnectMicrophone,
                        )

                        shown == Page.LEVEL -> LevelStep(session, state, viewModel)
                        shown == Page.PHONE_CHECK ->
                            PhoneCheckStep(session, state, viewModel, onStop = { confirmStop = true })

                        shown == Page.MEASURING -> MeasureStep(session, state, viewModel)
                        shown == Page.COMPUTING -> ComputingStep(session, onStop = { confirmStop = true })
                        shown == Page.RESULT -> ResultStep(
                            session,
                            state,
                            preview,
                            playerName,
                            onPreview = viewModel.preview::select,
                            onChangeSound = { viewModel.changeSound(true) },
                            onSave = viewModel::saveResult,
                            playerControls = playerControls,
                        )

                        shown == Page.SOUND -> SoundStep(
                            session,
                            state,
                            preview,
                            onPreview = viewModel.preview::select,
                            onSound = viewModel.preview::setSound,
                            onOptions = viewModel.preview::setOptions,
                            onVariant = viewModel.preview::selectVariant,
                            onReset = viewModel.preview::resetAdvanced,
                            onBack = { viewModel.changeSound(false) },
                            onSave = viewModel::saveResult,
                        )

                        shown == Page.NAME -> NameStep(
                            playerName,
                            enabled = !state.busy,
                            onSave = viewModel::save,
                            onBack = { viewModel.nameResult(false) },
                        )

                        shown == Page.UPDATE_APP -> UpdateAppStep(onDone = onClose)
                        else -> EndedStep(session, onDone = onClose, onTryAgain = viewModel::restart)
                    }
                }
            }
            ToastHost(toastState)
        }
    }
    if (state.confirmReplace) {
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_replace_title),
            message = stringResource(
                when {
                    state.open?.state != RoomCorrectionState.RESULT -> Res.string.room_correction_replace_text
                    state.open?.profileId != null -> Res.string.room_correction_replace_unsaved_text_adjust
                    else -> Res.string.room_correction_replace_unsaved_text
                },
            ),
            confirmLabel = stringResource(Res.string.room_correction_replace),
            onConfirm = { viewModel.replace(true) },
            onDismiss = { viewModel.replace(false) },
        )
    }
    confirmDiscard?.let { discard ->
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_discard_title_adjust),
            message = stringResource(Res.string.room_correction_discard_text_adjust),
            confirmLabel = stringResource(Res.string.room_correction_discard),
            onConfirm = discard,
            onDismiss = { confirmDiscard = null },
            dismissLabel = stringResource(Res.string.room_correction_stay_here),
        )
    }
    FollowRoomCorrectionLinks(
        session,
        onOpen = onLink,
        modifier = Modifier.turnedOver(upsideDown),
        unsavedChanges = viewModel::hasUnsavedChanges,
    )
    if (confirmStop) {
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_stop_confirm_title),
            message = stringResource(Res.string.room_correction_stop_confirm_text),
            confirmLabel = stringResource(Res.string.room_correction_stop),
            onConfirm = onClose,
            onDismiss = { confirmStop = false },
            modifier = Modifier.turnedOver(upsideDown),
            dismissLabel = stringResource(Res.string.room_correction_stay_here),
        )
    }
}
