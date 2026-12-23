// SPDX-License-Identifier: AGPL-3.0-or-later
package com.github.muelli.synctang

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * From Android 17, an app may reach the devices on the network around it only with the person's permission
 * (one of the "Nearby devices" permissions). It covers finding a machine by its multicast announcement and
 * connecting to it directly. Reaching it over the Internet, through a relay, needs none, so the app asks when
 * there is something to do and carries on whatever the answer is.
 */
internal object LocalNetwork {
    const val PERMISSION: String = Manifest.permission.ACCESS_LOCAL_NETWORK

    /** Whether there is something to ask for: an Android that has the permission, which has not granted it. */
    fun missing(context: Context): Boolean =
        missing(Build.VERSION.SDK_INT) { context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED }

    fun missing(sdk: Int, granted: () -> Boolean): Boolean = sdk >= Build.VERSION_CODES.CINNAMON_BUN && !granted()

    /** The app's page in the system's settings, where a permission that was refused can be given after all. */
    fun settings(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
}
