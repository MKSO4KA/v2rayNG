package com.v2ray.ang.ui.base

import android.os.Bundle
import com.v2ray.ang.enums.PermissionType
import com.v2ray.ang.helper.PermissionHelper
import com.v2ray.ang.helper.QRCodeScannerHelper

/**
 * HelperBaseComponentActivity extends BaseComponentActivity and provides additional helpers for
 * activities that need permission requesting or QR code scanning functionality.
 *
 * Activities that don't need these features should extend BaseComponentActivity directly.
 *
 * Additional Responsibilities:
 * - Provide permission request helpers with callbacks.
 * - Provide QR code scanning helpers with camera permission handling.
 */
abstract class HelperBaseComponentActivity : BaseComponentActivity() {

    private lateinit var permissionRequester: PermissionHelper
    private lateinit var qrCodeScanner: QRCodeScannerHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permissionRequester = PermissionHelper(this)
        qrCodeScanner = QRCodeScannerHelper(this)
    }

    /**
     * Check if permission is granted and request it if not.
     * Convenience method that delegates to permissionRequester.
     *
     * @param permissionType The type of permission to check and request
     * @param onGranted Callback to execute when permission is granted
     */
    protected fun checkAndRequestPermission(
        permissionType: PermissionType,
        onGranted: () -> Unit
    ) {
        permissionRequester.request(permissionType, onGranted)
    }

    /**
     * Launch QR code scanner with camera permission check.
     * Convenience method that delegates to qrCodeScanner helper.
     *
     * @param onResult Callback invoked with the scan result string (null if cancelled or failed)
     */
    protected fun launchQRCodeScanner(
        onResult: (String?) -> Unit
    ) {
        qrCodeScanner.launch(onResult)
    }
}
