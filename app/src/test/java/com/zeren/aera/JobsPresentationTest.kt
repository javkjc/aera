package com.zeren.aera

import com.zeren.aera.data.JobViewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JobsPresentationTest {
    private fun job(
        status: String = "completed",
        exitCode: Int? = null,
        label: String = "npm test",
        finishedAt: Long? = 2_000L,
    ) = JobViewData(
        id = "job-1",
        kind = "shell",
        label = label,
        owner = null,
        status = status,
        progress = null,
        detail = null,
        exitCode = exitCode,
        startedAt = 1_000L,
        finishedAt = finishedAt,
        outputTotal = 0,
        outputEarliest = 0,
        spillPaths = emptyList(),
    )

    @Test
    fun nonzeroExitNeverLooksCompleted() {
        val failed = job(status = "failed", exitCode = 1)
        assertTrue(jobIsFailed(failed))
        assertEquals("Failed · exit 1", jobDisplayStatus(failed))
        assertTrue(jobMatchesFilter(failed, JobListFilter.FAILED))
        assertFalse(jobMatchesFilter(failed, JobListFilter.RUNNING))

        val badExitOnCompleted = job(status = "completed", exitCode = 7)
        assertEquals("Failed · exit 7", jobDisplayStatus(badExitOnCompleted))
        assertTrue(jobIsFailed(badExitOnCompleted))
    }

    @Test
    fun completedRunningAndStoppedStayDistinct() {
        assertEquals("Done", jobDisplayStatus(job(exitCode = 0)))
        assertEquals("Stopped", jobDisplayStatus(job(status = "killed")))
        assertEquals("Stopping", jobDisplayStatus(job(status = "stopping")))
        assertEquals("Running", jobDisplayStatus(job(status = "running", finishedAt = null)))
        assertTrue(jobMatchesFilter(job(status = "running"), JobListFilter.RUNNING))
        assertFalse(jobMatchesFilter(job(status = "completed"), JobListFilter.RUNNING))
        assertFalse(jobMatchesFilter(job(status = "completed"), JobListFilter.FAILED))
        assertTrue(jobMatchesFilter(job(status = "killed"), JobListFilter.ALL))
    }

    @Test
    fun previewStripsLeadingSetupNoiseButKeepsTheUsefulCommand() {
        assertEquals("npm test", jobPreviewTitle("\$env:NODE_ENV='test'; npm test"))
        assertEquals(
            "pwsh -File build.ps1",
            jobPreviewTitle("\$ROOT='C:\\repo'; Set-Location \$ROOT; pwsh -File build.ps1"),
        )
        assertEquals("npm test", jobPreviewTitle("  npm   test\n"))
        assertEquals("Write-Output 'a; b'", jobPreviewTitle("Write-Output 'a; b'"))
        assertEquals("\$env:ONLY='setup'", jobPreviewTitle("\$env:ONLY='setup'"))
    }
}
