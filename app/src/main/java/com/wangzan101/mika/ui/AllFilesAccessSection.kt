package com.wangzan101.mika.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.theme.MikaTheme

/** Optional special access; read the actual system grant whenever this screen resumes. */
@Composable
internal fun AllFilesAccessSection() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var unavailable by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = Environment.isExternalStorageManager()
    }
    GroupLabel(stringResource(R.string.all_files_access_group))
    GroupCard {
        ListRow(
            null,
            stringResource(R.string.all_files_access_title),
            stringResource(R.string.all_files_access_description),
            first = true,
            onClick = {
                unavailable = false
                try {
                    context.startActivity(Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ))
                } catch (_: ActivityNotFoundException) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (_: ActivityNotFoundException) {
                        unavailable = true
                    } catch (_: SecurityException) {
                        unavailable = true
                    }
                } catch (_: SecurityException) {
                    unavailable = true
                }
            },
        ) {
            RowValue(stringResource(if (granted) R.string.all_files_access_granted else R.string.all_files_access_not_granted))
            RowChevron()
        }
    }
    if (unavailable) {
        Text(
            stringResource(R.string.all_files_access_unavailable),
            Modifier.testTag("all-files-access-unavailable"),
            color = MikaTheme.colors.warn,
        )
    }
}
