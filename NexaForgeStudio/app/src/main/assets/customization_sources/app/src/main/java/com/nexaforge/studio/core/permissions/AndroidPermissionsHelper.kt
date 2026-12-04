package com.nexaforge.studio.core.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

data class StoragePermissionStatus(
    val sdkInt: Int,
    val usesPhotoPickerByDefault: Boolean,
    val readMediaPermissionName: String,
    val readMediaGranted: Boolean,
    val needsWritePermissionForMediaStoreExport: Boolean,
    val writePermissionGranted: Boolean
)

object AndroidPermissionsHelper {

    fun requiredImageReadPermission(sdkInt: Int = Build.VERSION.SDK_INT): String {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun inspectStoragePermissions(context: Context): StoragePermissionStatus {
        val sdkInt = Build.VERSION.SDK_INT
        val readPerm = requiredImageReadPermission(sdkInt)
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            readPerm
        ) == PackageManager.PERMISSION_GRANTED

        val needsWrite = sdkInt < Build.VERSION_CODES.Q
        val writeGranted = if (needsWrite) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        return StoragePermissionStatus(
            sdkInt = sdkInt,
            usesPhotoPickerByDefault = sdkInt >= Build.VERSION_CODES.TIRAMISU,
            readMediaPermissionName = readPerm,
            readMediaGranted = readGranted,
            needsWritePermissionForMediaStoreExport = needsWrite,
            writePermissionGranted = writeGranted
        )
    }
}
