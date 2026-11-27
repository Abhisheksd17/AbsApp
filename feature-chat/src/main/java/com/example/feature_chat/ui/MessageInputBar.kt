package com.example.feature_chat.ui

import android.Manifest
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.common.R as common
import com.example.feature_chat.utils.formatRecordingTime
import com.example.feature_chat.utils.rememberMediaPicker
import com.example.feature_chat.utils.rememberVoiceRecorder
import com.example.feature_chat.utils.PickedMedia
import com.example.ui.theme.Black
import com.example.ui.theme.LightGrayBackground
import com.example.ui.theme.SlateGray
import com.example.ui.theme.SoftLightGray
import com.example.ui.R as ui
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import java.io.File

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MessageInputBar(
    message: String,
    onMessageChange: (String) -> Unit,
    onSend: () -> Unit = {},
    onMediaPicked: (PickedMedia) -> Unit = {},
    onMediaPickedWithCaption: (PickedMedia, String) -> Unit = { media, _ -> onMediaPicked(media) },
    onPhotoCaptured: (Uri) -> Unit = {},
    onVoiceRecorded: (File) -> Unit = {},
) {
    var selectedMedia by remember { mutableStateOf<PickedMedia?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

    val (_, launchGallery, launchCamera, launchPdf) = rememberMediaPicker(
        onMediaPicked   = { media -> selectedMedia = media },
        onPhotoCaptured = { uri -> selectedMedia = PickedMedia(uri = uri, type = "image") },
    )
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    val audioPermission  = rememberPermissionState(Manifest.permission.RECORD_AUDIO)

    val (recorderState, startRecording, stopRecording) = rememberVoiceRecorder(
        onRecordingComplete  = onVoiceRecorded,
        onRecordingCancelled = {},
    )

    val startRef  = rememberUpdatedState(startRecording)
    val stopRef   = rememberUpdatedState(stopRecording)
    val audioGrantedRef = rememberUpdatedState(audioPermission.status.isGranted)
    val requestAudioRef = rememberUpdatedState({ audioPermission.launchPermissionRequest() })

    val cancelThresholdPx = -200f


    val pulseScale by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue  = 1f,
        targetValue   = 1.22f,
        animationSpec = infiniteRepeatable(
            animation  = tween(500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micScale"
    )


    val dragOffsetX = remember { mutableStateOf(0f) }
    val isCancelMode = dragOffsetX.value < cancelThresholdPx

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LightGrayBackground)
    ) {
        AnimatedVisibility(visible = selectedMedia != null) {
            selectedMedia?.let { media ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, SlateGray, RoundedCornerShape(12.dp))
                            .background(SoftLightGray)
                    ) {
                        if (media.type == "pdf") {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFE53935)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = stringResource(common.string.pdf_document),
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        } else {
                            AsyncImage(
                                model = media.uri,
                                contentDescription = stringResource(common.string.selected_media_preview),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            if (media.type == "video") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.3f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = stringResource(common.string.call),
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f))
                                .clickable { selectedMedia = null },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(common.string.remove_media),
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (media.type) {
                                "video" -> stringResource(common.string.video_attached)
                                "pdf" -> stringResource(common.string.pdf_attached)
                                else -> stringResource(common.string.photo_attached)
                            },
                            color = SlateGray,
                            fontSize = 13.sp
                        )
                        if (media.type == "pdf" && !media.name.isNullOrEmpty()) {
                            Text(
                                text = media.name,
                                color = Black,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = recorderState.isRecording) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color.Red)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text  = formatRecordingTime(recorderState.elapsedSeconds),
                        color = Color.Red,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text  = if (isCancelMode) stringResource(common.string.release_to_cancel) else stringResource(common.string.slide_to_cancel),
                    color = if (isCancelMode) Color.Red else SlateGray,
                    fontSize = 13.sp,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Box {
                Icon(
                    painter            = painterResource(ui.drawable.attach_ic),
                    contentDescription = stringResource(common.string.attach),
                    modifier           = Modifier
                        .size(24.dp)
                        .clickable { showAttachmentMenu = true },
                    tint = Color.Unspecified
                )

                DropdownMenu(
                    expanded = showAttachmentMenu,
                    onDismissRequest = { showAttachmentMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(common.string.gallery)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showAttachmentMenu = false
                            launchGallery()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(common.string.document)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showAttachmentMenu = false
                            launchPdf()
                        }
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Box(modifier = Modifier.weight(1f)) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Black, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(SoftLightGray)
                        .padding(vertical = 14.dp, horizontal = 12.dp)
                        .alpha(if (recorderState.isRecording) 0f else 1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value         = message,
                        onValueChange = onMessageChange,
                        modifier      = Modifier.weight(1f),
                        textStyle     = TextStyle(fontSize = 14.sp, color = Black),
                        decorationBox = { inner ->
                            if (message.isEmpty()) {
                                Text(
                                    if (selectedMedia != null) stringResource(common.string.add_caption) else stringResource(common.string.write_message),
                                    color = SlateGray,
                                    fontSize = 12.sp
                                )
                            }
                            inner()
                        }
                    )
                }

                if (recorderState.isRecording) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SoftLightGray),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(common.string.recording), color = SlateGray, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            if ((message.isNotBlank() || selectedMedia != null) && !recorderState.isRecording) {
                Icon(
                    painter            = painterResource(ui.drawable.send_ic),
                    contentDescription = stringResource(common.string.send),
                    modifier           = Modifier
                        .size(40.dp)
                        .clickable {
                            val currentMedia = selectedMedia
                            if (currentMedia != null) {
                                onMediaPickedWithCaption(currentMedia, message)
                                selectedMedia = null
                            } else {
                                onSend()
                            }
                        },
                    tint = Color.Unspecified
                )
            } else {
                if (!recorderState.isRecording) {
                    Icon(
                        painter            = painterResource(ui.drawable.camera_ic),
                        contentDescription = stringResource(common.string.camera),
                        modifier           = Modifier
                            .size(24.dp)
                            .clickable {
                                if (cameraPermission.status.isGranted) launchCamera()
                                else cameraPermission.launchPermissionRequest()
                            },
                        tint = Color.Unspecified
                    )
                    Spacer(Modifier.width(12.dp))
                }

                Icon(
                    painter            = painterResource(ui.drawable.vr_ic),
                    contentDescription = stringResource(common.string.record_voice),
                    tint               = if (recorderState.isRecording) Color.Red
                    else Color.Unspecified,
                    modifier           = Modifier
                        .size(24.dp)
                        .scale(if (recorderState.isRecording) pulseScale else 1f)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val down = awaitFirstDown(requireUnconsumed = false)

                                    if (!audioGrantedRef.value) {
                                        requestAudioRef.value()
                                        continue
                                    }

                                    dragOffsetX.value = 0f
                                    startRef.value()

                                    var startX = down.position.x

                                    loop@ while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val ptr   = event.changes.firstOrNull() ?: break@loop

                                        dragOffsetX.value = ptr.position.x - startX

                                        if (!ptr.pressed) {
                                            if (dragOffsetX.value < cancelThresholdPx) {
                                                stopRef.value()
                                            } else {
                                                stopRef.value()
                                            }
                                            dragOffsetX.value = 0f
                                            break@loop
                                        }
                                        ptr.consume()
                                    }
                                }
                            }
                        }
                )
            }
        }
    }
}

private fun Modifier.alpha(alpha: Float): Modifier =
    this.then(Modifier.graphicsLayer { this.alpha = alpha })