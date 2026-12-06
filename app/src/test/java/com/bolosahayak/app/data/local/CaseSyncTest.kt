package com.bolosahayak.app.data.local

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.repository.CaseSync
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A case saved while offline is uploaded once the phone is back online, and later edits go to the same server id. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CaseSyncTest {
    private class FlakySync : CaseSync {
        var online = false
        val pushed = mutableListOf<String>()
        val updated = mutableListOf<String>()
        override suspend fun push(case: CaseItem): Result<String> =
            if (online) Result.success("SRV-${pushed.size + 1}").also { pushed += case.id } else Result.failure(java.io.IOException("offline"))
        override suspend fun update(case: CaseItem): Result<Unit> = Result.success(Unit).also { updated += case.remoteId ?: case.id }
        override suspend fun delete(remoteId: String): Result<Unit> = Result.success(Unit)
    }

    @Test fun offlineCaseSyncsLater() = runBlocking {
        val sync = FlakySync()
        val repo = LocalCasesRepository(ApplicationProvider.getApplicationContext(), sync)
        repo.clearAll()

        val case = repo.fileCase(CaseType.Rail, listOf(CaseField("pnr", "PNR", "452 136 7890"))).getOrThrow()
        assertNull("saved on the phone only", repo.cases.value.single().remoteId)

        sync.online = true
        repo.refresh()
        assertEquals("SRV-1", repo.cases.value.single().remoteId)
        assertEquals(case.id, repo.cases.value.single().id) // the id the screens use does not change

        repo.addAcknowledgement(case.id, "139123")
        assertEquals(listOf("SRV-1"), sync.updated)

        repo.refresh() // nothing left to push
        assertEquals(1, sync.pushed.size)
    }
}
