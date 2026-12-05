package com.locusable.ginkgo.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.IOException

class PendingInstallTest {
    private val apk = File("${"a".repeat(64)}.apk")
    private var granted = false
    private var cached = true
    private fun flow(saved: String? = null) = PendingInstall(
        { name -> apk.takeIf { cached && it.name == name } }, { granted },
    ).also { it.saved = saved }

    @Test fun deniedReturnOffersRetryWithoutReopeningSettings() {
        val original = flow()
        assertEquals(InstallStep.Ask(apk.name, false), original.proceed(apk.name))
        assertEquals(InstallStep.Settings(apk), original.proceed(apk.name, openSettings = true))

        val restored = flow(original.saved)
        assertEquals(InstallStep.Ask(apk.name, true), restored.resume())
        assertNull(restored.saved) // Closing the prompt leaves no settings trip to resume.
        assertEquals(InstallStep.Settings(apk), restored.proceed(apk.name, openSettings = true))
        assertEquals(InstallStep.Ask(apk.name, true), restored.resume())
        assertNull(restored.resume())
    }

    @Test fun grantAfterRecreationInstallsOnceAndInstallerReturnDoesNotCheckAgain() {
        val original = flow()
        original.proceed(apk.name, openSettings = true)
        granted = true
        val restored = flow(original.saved)
        assertEquals(InstallStep.Install(apk), restored.resume())
        assertNull(restored.saved)
        restored.installerOpened()

        val afterInstaller = flow(restored.saved)
        assertEquals(InstallStep.Finished, afterInstaller.resume())
        assertNull(afterInstaller.resume())
    }

    @Test fun resolverIoFailureIsHandledOnInitialInstallAndPermissionReturn() {
        val flow = PendingInstall({ throw IOException() }, { error("A missing APK does not need permission") })
        assertEquals(InstallStep.Missing, flow.proceed(apk.name))
        assertNull(flow.saved)
        flow.saved = apk.name
        assertEquals(InstallStep.Missing, flow.resume())
        assertNull(flow.saved)
    }

    @Test fun retryRechecksLocalPermissionAndFileBeforeLeavingTheApp() {
        val flow = flow()
        granted = true
        assertEquals(InstallStep.Install(apk), flow.proceed(apk.name, openSettings = true))
        cached = false
        assertEquals(InstallStep.Missing, flow.proceed(apk.name, openSettings = true))
        flow.saved = apk.name
        assertEquals(InstallStep.Missing, flow.resume())
        assertNull(flow.saved)
    }
}
