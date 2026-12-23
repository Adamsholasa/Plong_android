package com.plong.feature.settings

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.designsystem.components.LiquidGlassCardShape
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhitelistScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WhitelistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        viewModel.addFolderUri(uri)
    }

    val deleteFolderWithUndo: (String) -> Unit = { uri ->
        viewModel.removeFolderUri(uri)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = "Folder dihapus dari Whitelist",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restoreFolderUri(uri)
            }
        }
    }

    val deletePackageWithUndo: (String) -> Unit = { pkg ->
        viewModel.removePackage(pkg)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = "$pkg dihapus dari Whitelist",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restorePackage(pkg)
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            SettingsTopBar(title = "Whitelist", onBack = onBack)

            // Segmented Tabs (Folder / Aplikasi)
            LiquidGlassSurface(
                shape = LiquidGlassPillShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WhitelistTab.entries.forEach { tab ->
                        val selected = state.activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(LiquidGlassPillShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { viewModel.selectTab(tab) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            PlongPrimaryPillButton(
                text = if (state.activeTab == WhitelistTab.FOLDERS) {
                    "Tambah Folder Dilindungi"
                } else {
                    "Tambah Aplikasi Dilindungi"
                },
                onClick = {
                    if (state.activeTab == WhitelistTab.FOLDERS) {
                        folderPickerLauncher.launch(viewModel.createFolderPickerIntent())
                    } else {
                        viewModel.openAppPicker()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (state.activeTab == WhitelistTab.FOLDERS) {
                    if (state.whitelistUris.isEmpty()) {
                        item(key = "empty_folders") {
                            PlongEmptyStateCard(
                                title = "Belum ada folder di Whitelist",
                                subtitle = "Folder yang ditambahkan di sini akan selalu dilewati saat pemindaian.",
                            )
                        }
                    } else {
                        items(
                            items = state.whitelistUris,
                            key = { "uri:$it" },
                        ) { uriString ->
                            SwipeableWhitelistRow(
                                title = formatSafUriLabel(uriString),
                                subtitle = uriString,
                                isFolder = true,
                                onDelete = { deleteFolderWithUndo(uriString) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                } else {
                    if (state.whitelistPackages.isEmpty()) {
                        item(key = "empty_apps") {
                            PlongEmptyStateCard(
                                title = "Belum ada aplikasi di Whitelist",
                                subtitle = "Aplikasi yang dilindungi tidak akan masuk daftar Force Stop di Pendingin HP.",
                            )
                        }
                    } else {
                        items(
                            items = state.whitelistPackages,
                            key = { "pkg:$it" },
                        ) { pkg ->
                            SwipeableWhitelistRow(
                                title = pkg,
                                subtitle = "Dilindungi dari Force Stop",
                                isFolder = false,
                                onDelete = { deletePackageWithUndo(pkg) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showAppPickerSheet) {
        ModalBottomSheet(onDismissRequest = viewModel::closeAppPicker) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Pilih Aplikasi untuk Dilindungi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(360.dp),
                ) {
                    if (state.isLoadingInstalledApps) {
                        items(count = 4, key = { "app_skel_$it" }) {
                            LiquidGlassSkeletonRow(height = 58.dp)
                        }
                    } else {
                        items(
                            items = state.installedApps,
                            key = { it.packageName },
                        ) { app ->
                            val alreadyAdded = app.packageName in state.whitelistPackages
                            LiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !alreadyAdded) {
                                        viewModel.addPackage(app.packageName)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.appName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = if (alreadyAdded) "Terlindungi" else "Tambah",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (alreadyAdded) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableWhitelistRow(
    title: String,
    subtitle: String,
    isFolder: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(LiquidGlassCardShape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Hapus dari Whitelist",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
        modifier = modifier,
    ) {
        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isFolder) Icons.Rounded.Folder else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus $title",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun formatSafUriLabel(uriString: String): String {
    val decoded = Uri.decode(uriString)
    val lastSegment = decoded.substringAfterLast(':').substringAfterLast('/')
    return lastSegment.ifBlank { decoded }
}
