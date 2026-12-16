package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.data.OtaCheckResult
import cz.radekvlk.voidvanguard.data.OtaInstallResult
import cz.radekvlk.voidvanguard.data.OtaReleaseInfo
import cz.radekvlk.voidvanguard.data.OtaUpdater
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class OtaUiState {
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    NEEDS_PERMISSION,
    REPO_NOT_READY,
    ERROR
}

@Composable
fun OtaUpdateDialog(
    profile: PlayerProfile,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = profile.selectedTheme.toVoidColors()

    var uiState by remember { mutableStateOf(OtaUiState.CHECKING) }
    var releaseInfo by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var statusMessage by remember { mutableStateOf("Connecting to GitHub Releases...") }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(0L) }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }

    fun runCheck() {
        uiState = OtaUiState.CHECKING
        statusMessage = "Checking ${OtaUpdater.DEFAULT_GITHUB_REPO}..."
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                OtaUpdater.checkLatestRelease(OtaUpdater.DEFAULT_GITHUB_REPO)
            }
            when (result) {
                is OtaCheckResult.UpdateAvailable -> {
                    releaseInfo = result.release
                    uiState = OtaUiState.UPDATE_AVAILABLE
                    statusMessage = "New version v${result.release.versionName} available."
                }
                is OtaCheckResult.UpToDate -> {
                    uiState = OtaUiState.UP_TO_DATE
                    statusMessage = "You are running the latest version (v${result.currentVersion})."
                }
                is OtaCheckResult.RepoNotReady -> {
                    uiState = OtaUiState.REPO_NOT_READY
                    statusMessage = result.message
                }
                is OtaCheckResult.Error -> {
                    uiState = OtaUiState.ERROR
                    statusMessage = result.message
                }
            }
        }
    }

    fun triggerInstall(file: File) {
        when (OtaUpdater.installApk(context, file)) {
            OtaInstallResult.LAUNCHED_INSTALLER -> {
                uiState = OtaUiState.READY_TO_INSTALL
                statusMessage = "System installer launched. Confirm installation to update."
            }
            OtaInstallResult.NEEDS_INSTALL_PERMISSION -> {
                uiState = OtaUiState.NEEDS_PERMISSION
                statusMessage = "Allow installing unknown apps for Void Vanguard, then tap INSTALL NOW."
            }
            OtaInstallResult.ERROR -> {
                uiState = OtaUiState.ERROR
                statusMessage = "Failed to launch Android package installer."
            }
        }
    }

    fun startDownload() {
        val rel = releaseInfo ?: return
        uiState = OtaUiState.DOWNLOADING
        downloadProgress = 0f
        downloadedBytes = 0L
        totalBytes = rel.apkSizeBytes
        statusMessage = "Downloading ${rel.apkFileName}..."

        scope.launch {
            try {
                val apkFile = withContext(Dispatchers.IO) {
                    OtaUpdater.downloadApk(context, rel) { dl, tot ->
                        downloadedBytes = dl
                        totalBytes = tot
                        if (tot > 0L) {
                            downloadProgress = (dl.toFloat() / tot.toFloat()).coerceIn(0f, 1f)
                        }
                    }
                }
                downloadedApkFile = apkFile
                triggerInstall(apkFile)
            } catch (e: Exception) {
                uiState = OtaUiState.ERROR
                statusMessage = e.message ?: "Download failed."
            }
        }
    }

    LaunchedEffect(Unit) {
        runCheck()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.84f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        NeonPanel(
            borderColor = colors.primary,
            panelColor = colors.panel,
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth(0.92f)
                .padding(16.dp),
            borderAlpha = 0.85f
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GITHUB OTA UPDATE",
                        color = colors.primary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = colors.shield,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Text(
                    text = "REPO: ${OtaUpdater.DEFAULT_GITHUB_REPO}",
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )

                Text(
                    text = statusMessage,
                    color = when (uiState) {
                        OtaUiState.ERROR -> colors.danger
                        OtaUiState.UP_TO_DATE, OtaUiState.READY_TO_INSTALL -> colors.shield
                        OtaUiState.NEEDS_PERMISSION -> Color(0xFFFFE066)
                        else -> Color.White
                    },
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )

                val rel = releaseInfo
                if (rel != null && (uiState == OtaUiState.UPDATE_AVAILABLE ||
                        uiState == OtaUiState.DOWNLOADING ||
                        uiState == OtaUiState.READY_TO_INSTALL ||
                        uiState == OtaUiState.NEEDS_PERMISSION)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF060B12), RoundedCornerShape(10.dp))
                            .border(1.dp, colors.secondary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${rel.title} (${rel.tagName})",
                            color = colors.secondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        if (rel.apkSizeBytes > 0L) {
                            val mb = rel.apkSizeBytes / (1024f * 1024f)
                            Text(
                                text = "Package: ${rel.apkFileName} (${"%.1f".format(mb)} MB)",
                                color = colors.textMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (rel.changelog.isNotBlank()) {
                            Text(
                                text = rel.changelog,
                                color = colors.textPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (uiState == OtaUiState.DOWNLOADING) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFF121C28))
                                .border(1.dp, colors.primary.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(downloadProgress)
                                    .background(colors.primary)
                            )
                        }
                        val pct = (downloadProgress * 100f).toInt()
                        val dlMb = downloadedBytes / (1024f * 1024f)
                        val totMb = totalBytes / (1024f * 1024f)
                        Text(
                            text = if (totalBytes > 0L) {
                                "$pct% (${"%.1f".format(dlMb)} / ${"%.1f".format(totMb)} MB)"
                            } else {
                                "${"%.1f".format(dlMb)} MB downloaded..."
                            },
                            color = colors.primary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                when (uiState) {
                    OtaUiState.UPDATE_AVAILABLE -> {
                        NeonActionButton(
                            label = "DOWNLOAD & INSTALL v${rel?.versionName ?: ""}",
                            accentColor = colors.shield,
                            onClick = ::startDownload,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OtaUiState.NEEDS_PERMISSION -> {
                        NeonActionButton(
                            label = "ALLOW INSTALL PERMISSION",
                            accentColor = Color(0xFFFFE066),
                            onClick = {
                                context.startActivity(OtaUpdater.createUnknownSourcesSettingsIntent(context))
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        downloadedApkFile?.let { file ->
                            NeonActionButton(
                                label = "INSTALL NOW",
                                accentColor = colors.shield,
                                onClick = { triggerInstall(file) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    OtaUiState.READY_TO_INSTALL -> {
                        downloadedApkFile?.let { file ->
                            NeonActionButton(
                                label = "RE-OPEN INSTALLER",
                                accentColor = colors.shield,
                                onClick = { triggerInstall(file) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    else -> Unit
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonActionButton(
                        label = "RE-CHECK",
                        accentColor = colors.primary,
                        enabled = uiState != OtaUiState.CHECKING && uiState != OtaUiState.DOWNLOADING,
                        onClick = ::runCheck,
                        modifier = Modifier.weight(1f)
                    )
                    NeonActionButton(
                        label = "CLOSE",
                        accentColor = colors.danger,
                        enabled = uiState != OtaUiState.DOWNLOADING,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
