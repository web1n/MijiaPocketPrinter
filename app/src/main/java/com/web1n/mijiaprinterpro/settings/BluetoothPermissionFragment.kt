package com.web1n.mijiaprinterpro.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.web1n.mijiaprinterpro.R

class BluetoothPermissionFragment : PreferenceFragmentCompat() {
    private val requestBluetoothPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshPermissionRow()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
        installBluetoothPermissionPreference()
        refreshPermissionRow()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionRow()
    }

    private fun installBluetoothPermissionPreference() {
        findPreference<Preference>(PERMISSION_KEY)?.setOnPreferenceClickListener {
            requestBluetoothPermissionIfNeeded()
            refreshPermissionRow()
            true
        }
    }

    private fun requestBluetoothPermissionIfNeeded() {
        if (hasBluetoothPermission()) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestBluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    private fun hasBluetoothPermission(): Boolean {
        val context = requireContext()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshPermissionRow() {
        val permissionGranted = hasBluetoothPermission()
        findPreference<Preference>(PERMISSION_KEY)?.apply {
            summary = getString(
                if (permissionGranted) {
                    R.string.bluetooth_permission_granted
                } else {
                    R.string.bluetooth_permission_not_granted
                },
            )
            isSelectable = !permissionGranted
        }
    }

    private companion object {
        const val PERMISSION_KEY = "bluetooth_connect_permission"
    }
}
