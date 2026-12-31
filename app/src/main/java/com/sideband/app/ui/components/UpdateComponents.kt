package com.sideband.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sideband.app.data.update.UpdateStatus
import com.sideband.app.data.update.UpdateUiState
import com.sideband.app.domain.update.UpdateInfo
import com.sideband.app.domain.util.TimeFormat
import java.io.File

/**
 * Calm, non-intrusive pill banner shown when a newer Sideband release is available,
 * downloading, or ready to install.
 */
@Composable
fun UpdateBannerPill(
    state: UpdateUiState,
    onOpenSheet: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = state.status
    val show = when (status) {
        is UpdateStatus.Available -> !state.bannerDismissed
        is UpdateStatus.Downloading -> true
        is UpdateStatus.ReadyToInstall -> true
        else -> false
    }
    if (!show) return

    val label = when (status) {
        is UpdateStatus.Available -> "Update available · ${status.info.tagName}"
        is UpdateStatus.Downloading -> "Downloading update · ${status.progressPercent}%"
        is UpdateStatus.ReadyToInstall -> "Update ready to install · ${status.info.tagName}"
        else -> ""
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 4.dp,
        shadowElevation = 2.dp,
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(CircleShape)
            .clickable(onClick = onOpenSheet),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status is UpdateStatus.Downloading) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (status is UpdateStatus.Available) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(Modifier.width(10.dp))
            }
        }
    }
}

/**
 * Material 3 bottom sheet presenting release notes, download size/progress, and a
 * permission-aware handoff to Android's package installer.
 */
@Composable
fun UpdateBottomSheet(
    state: UpdateUiState,
    canInstallPackages: Boolean,
    onDownload: (UpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    val status = state.status
    val info = when (status) {
        is UpdateStatus.Available -> status.info
        is UpdateStatus.Downloading -> status.info
        is UpdateStatus.ReadyToInstall -> status.info
        else -> null
    } ?: return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = info.title.ifBlank { "Sideband ${info.tagName}" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${info.asset.name} · ${TimeFormat.bytes(info.asset.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (info.releaseNotes.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                ) {
                    Text(
                        text = info.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            when (status) {
                is UpdateStatus.Available -> {
                    Button(
                        onClick = { onDownload(status.info) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download update")
                    }
                }

                is UpdateStatus.Downloading -> {
                    Text(
                        text = "Downloading… ${status.progressPercent}%",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (status.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Cancel download")
                    }
                }

                is UpdateStatus.ReadyToInstall -> {
                    if (!canInstallPackages) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Allow Sideband to install updates so Android can open the installer.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                Button(
                                    onClick = onRequestInstallPermission,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Allow installs")
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = { onInstall(status.apkFile) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Install update")
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}
