package com.mrfilefixit.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

internal const val TARGET_PACKAGE = "com.mrfilefixit.app"
private const val TIMEOUT_MS = 5_000L
private const val WALKTHROUGH_TIMEOUT_MS = 2_000L

/** Opens each top-level tab, so the profile covers every feature's first frame. No files are picked. */
internal fun MacrobenchmarkScope.visitTopLevelScreens() {
    // A fresh install opens with the walkthrough on top of Home.
    device.wait(Until.findObject(By.res("walkthrough_skip")), WALKTHROUGH_TIMEOUT_MS)?.click()
    device.wait(Until.hasObject(By.res("home")), TIMEOUT_MS)
    listOf("nav_scan", "nav_image", "nav_pdf", "nav_more").forEach { tag ->
        device.findObject(By.res(tag))?.click()
        device.waitForIdle()
    }
    device.findObject(By.res("nav_home"))?.click()
    device.waitForIdle()
    // Resume and Exams open from the Home grid, below the first rows.
    listOf("home_resume", "home_exam").forEach { tag ->
        device.wait(Until.findObject(By.res("home")), TIMEOUT_MS)?.scroll(Direction.DOWN, 1f)
        device.wait(Until.findObject(By.res(tag)), TIMEOUT_MS)?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }
}
