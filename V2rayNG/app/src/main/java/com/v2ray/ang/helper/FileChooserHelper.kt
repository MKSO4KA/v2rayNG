package com.v2ray.ang.helper

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.toast
import com.v2ray.ang.util.LogUtil

/**
 * Helper for choosing a file using Android Storage Access Framework.
 *
 * The result launcher is registered while the activity is being created and the handler is passed
 * to the constructor (upstream `686dfd87`). The system may deliver a picker result to a recreated
 * activity, and such an instance has no callback field filled in by the click that started the
 * picker, so the handler has to belong to the instance itself.
 */
class FileChooserHelper(
    private val activity: ComponentActivity,
    private val mimeType: String = "*/*",
    onFileSelected: (Uri) -> Unit
) {
    private val fileChooserLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let(onFileSelected)
    }

    /**
     * Launch file chooser with ACTION_GET_CONTENT intent to select an existing file.
     */
    fun launch() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = mimeType
            addCategory(Intent.CATEGORY_OPENABLE)
        }

        try {
            fileChooserLauncher.launch(
                Intent.createChooser(intent, activity.getString(R.string.title_file_chooser))
            )
        } catch (ex: ActivityNotFoundException) {
            LogUtil.e(AppConfig.TAG, "File chooser activity not found", ex)
            activity.toast(R.string.toast_require_file_manager)
        }
    }
}
