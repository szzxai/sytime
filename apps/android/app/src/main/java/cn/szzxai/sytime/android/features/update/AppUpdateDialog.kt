package cn.szzxai.sytime.android.features.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import cn.szzxai.sytime.android.core.AppState
import cn.szzxai.sytime.android.core.AppUpdatePolicy
import cn.szzxai.sytime.android.core.AppUpdateRelease
import cn.szzxai.sytime.android.core.AppUpdateStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateDialog(app: AppState) {
    val updates = app.updates
    val status = updates.status
    val context = LocalContext.current

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        updates.onInstallPermissionReturned(context)
    }

    LaunchedEffect(Unit) {
        updates.autoInstallTrigger.collect { apkFile ->
            updates.launchInstall(context, apkFile)
        }
    }

    if (!updates.showDialog) return

    val mandatory = when (status) {
        is AppUpdateStatus.Available -> status.mandatory
        is AppUpdateStatus.Downloading -> status.mandatory
        is AppUpdateStatus.Verifying -> status.mandatory
        is AppUpdateStatus.ReadyToInstall -> status.mandatory
        is AppUpdateStatus.NeedsInstallPermission -> status.mandatory
        is AppUpdateStatus.Failed -> status.mandatory
        else -> false
    }
    val allowOutsideDismiss = !mandatory && status !is AppUpdateStatus.Downloading && status !is AppUpdateStatus.Verifying

    BasicAlertDialog(
        onDismissRequest = {
            if (!mandatory) {
                if (status is AppUpdateStatus.Downloading) {
                    updates.sendToBackground()
                } else if (status !is AppUpdateStatus.Verifying) {
                    updates.dismissLater()
                }
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !mandatory && status !is AppUpdateStatus.Verifying,
            dismissOnClickOutside = allowOutsideDismiss,
        ),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (status) {
                    is AppUpdateStatus.Available -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.SystemUpdate,
                            title = if (status.mandatory) {
                                "需要更新至 ${status.release.displayVersion}"
                            } else {
                                "发现新版本 ${status.release.displayVersion}"
                            },
                            subtitle = "当前版本 v${updates.cleanCurrentVersionName} → ${status.release.displayVersion}",
                        )
                        ReleaseMetaAndNotes(release = status.release)
                        if (status.mandatory) {
                            Text(
                                text = "当前版本需要升级后继续使用，请下载安装最新版本。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { updates.startDownload(status.release) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("立即更新")
                            }
                            if (!status.mandatory) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TextButton(onClick = { updates.ignoreRelease(status.release) }) {
                                        Text("忽略此版本")
                                    }
                                    TextButton(onClick = { updates.dismissLater() }) {
                                        Text("稍后再说")
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Downloading -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.Downloading,
                            title = "正在下载 ${status.release.displayVersion}",
                            subtitle = "请保持网络连接畅通",
                        )
                        val progress = status.progress
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val sizeText = if (status.totalBytes > 0L) {
                                    "${AppUpdatePolicy.formatFileSize(status.bytesRead)} / ${AppUpdatePolicy.formatFileSize(status.totalBytes)}"
                                } else {
                                    "已下载 ${AppUpdatePolicy.formatFileSize(status.bytesRead)}"
                                }
                                Text(
                                    text = sizeText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (progress != null) {
                                    Text(
                                        text = "${(progress * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { updates.cancelDownload() }) {
                                Text("取消下载")
                            }
                            if (!status.mandatory) {
                                Spacer(Modifier.width(8.dp))
                                FilledTonalButton(onClick = { updates.sendToBackground() }) {
                                    Text("后台下载")
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Verifying -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.Verified,
                            title = "正在校验安装包",
                            subtitle = "正在核验 ${status.release.displayVersion} 安装包完整性，请稍候…",
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    is AppUpdateStatus.ReadyToInstall -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.InstallMobile,
                            title = "${status.release.displayVersion} 已准备就绪",
                            subtitle = "安装包已下载并校验通过",
                        )
                        ReleaseMetaAndNotes(release = status.release)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { updates.launchInstall(context, status.apkFile) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("立即安装")
                            }
                            if (!status.mandatory) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = { updates.dismissLater() }) {
                                        Text("稍后安装")
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.NeedsInstallPermission -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.Security,
                            title = "需要开启安装权限",
                            subtitle = "安装 ${status.release.displayVersion} 前需要系统授权",
                        )
                        Text(
                            text = "请在系统设置中允许「拾光酥糕」安装未知应用。授权完成后返回本应用，将自动继续安装。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    unknownSourcesLauncher.launch(updates.buildUnknownSourcesIntent(context))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("前往授权")
                            }
                            if (!status.mandatory) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = { updates.dismissLater() }) {
                                        Text("稍后再说")
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Failed -> {
                        UpdateDialogHeader(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "更新未完成",
                            subtitle = status.release?.displayVersion ?: "请稍后重试",
                            isError = true,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = status.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!status.mandatory) {
                                TextButton(onClick = { updates.dismissLater() }) {
                                    Text("关闭")
                                }
                            }
                            FilledTonalButton(
                                onClick = { app.openExternalUrl(context, "${app.origin}/download") },
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("浏览器下载")
                            }
                            Button(
                                onClick = {
                                    val release = status.release
                                    if (release != null) {
                                        updates.startDownload(release)
                                    } else {
                                        updates.checkForUpdates(manual = true)
                                    }
                                },
                            ) {
                                Text("重试")
                            }
                        }
                    }

                    else -> {
                        updates.dismissLater()
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateDialogHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isError: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            color = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
            shape = CircleShape,
            modifier = Modifier.size(44.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReleaseMetaAndNotes(release: AppUpdateRelease) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val metaText = listOf(release.publishedAt, release.displaySize, release.requirement)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (metaText.isNotEmpty()) {
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (release.notes.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "更新说明",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = release.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
