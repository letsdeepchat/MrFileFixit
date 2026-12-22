package com.mrfilefixit.app.di

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Tells people new to the app from those who only updated it: the walkthrough is for the first group. */
class InstallState(val isNewInstall: Boolean) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime },
    )
}
