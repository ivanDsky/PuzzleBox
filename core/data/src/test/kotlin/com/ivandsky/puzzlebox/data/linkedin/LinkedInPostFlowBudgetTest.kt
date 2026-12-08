package com.ivandsky.puzzlebox.data.linkedin

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A post the player asked for against the call budget that background day syncs share (#2100). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkedInPostFlowBudgetTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val rigs = mutableListOf<LinkedInPostRig>()

    @After
    fun tearDown() {
        rigs.forEach { it.close() }
    }

    private fun TestScope.rig(): LinkedInPostRig =
        LinkedInPostRig(this, folder.newFolder(), callLimit = 6, budgetNow = { LinkedInPostRig.NOW + testScheduler.currentTime })
            .also { rigs += it }

    @Test
    fun `a post is not held when background syncs have just spent the call budget`() = runTest {
        val rig = rig()
        rig.postable()
        repeat(6) { rig.budget.tryAcquire() }
        val asked = testScheduler.currentTime

        val result = rig.submit()

        assertEquals(LinkedInPostState.Posted, result)
        assertEquals(0L, testScheduler.currentTime - asked)
    }

    @Test
    fun `the post's own calls still count against the background syncs that follow it`() = runTest {
        val rig = rig()
        rig.postable()
        repeat(6) { rig.budget.tryAcquire() }

        rig.submit()

        assertEquals(false, rig.budget.tryAcquire())
    }
}
