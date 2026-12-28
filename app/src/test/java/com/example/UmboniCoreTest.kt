package com.example

import com.example.data.connectivity.QrCodeGenerator
import com.example.data.export.OoxmlReportExporter
import com.example.data.export.ReportAnalytics
import com.example.data.local.AdvanceEntity
import com.example.data.local.DailyActivityEntity
import com.example.data.local.PairEntity
import com.example.data.model.AdvanceStatus
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConnectionMethod
import com.example.data.model.DailyActivityType
import com.example.data.model.PairConnectionDoc
import com.example.data.model.ReportPeriod
import com.example.data.model.RolePreference
import com.example.data.security.LocalLockType
import com.example.data.security.UmboniSecurityManager
import com.example.ui.UmboniTab
import com.example.ui.UmboniUiState
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UmboniCoreTest {

    private fun makeAdvance(
        id: String,
        initiatorUid: String,
        initiatorName: String,
        receiverUid: String,
        receiverName: String,
        status: AdvanceStatus,
        dateIso: String = "2026-12-24",
        sharedNote: String? = null,
        privateNote: String? = null
    ) = AdvanceEntity(
        recordId = id,
        pairId = "pair_1",
        initiatorUid = initiatorUid,
        initiatorName = initiatorName,
        receiverUid = receiverUid,
        receiverName = receiverName,
        status = status.name,
        sharedNote = sharedNote,
        privateNote = privateNote,
        responseExplanation = null,
        dateIso = dateIso,
        eventTimeMillis = System.currentTimeMillis(),
        responseTimeMillis = null,
        updatedAtMillis = System.currentTimeMillis(),
        syncStatus = "SYNCED",
        lastSyncedAtMillis = System.currentTimeMillis()
    )

    @Test
    fun `TEST 1 to 7 and 14 - advances deduplicated by unique recordId`() {
        val aToB = makeAdvance("adv_1", "uid_a", "Alex", "uid_b", "Sam", AdvanceStatus.ACCEPTED, "2026-12-20", privateNote = "TOP_SECRET_A")
        val aToBDuplicate = aToB.copy() // Simulate mirror arrival from two-way sync
        val aToBDeclined = makeAdvance("adv_2", "uid_a", "Alex", "uid_b", "Sam", AdvanceStatus.DECLINED, "2026-12-21")
        val bToAAccepted = makeAdvance("adv_3", "uid_b", "Sam", "uid_a", "Alex", AdvanceStatus.ACCEPTED, "2026-12-22")
        val bToADeclined = makeAdvance("adv_4", "uid_b", "Sam", "uid_a", "Alex", AdvanceStatus.DECLINED, "2026-12-23")
        val aPending = makeAdvance("adv_5", "uid_a", "Alex", "uid_b", "Sam", AdvanceStatus.PENDING, "2026-12-24")
        val bWithdrawn = makeAdvance("adv_6", "uid_b", "Sam", "uid_a", "Alex", AdvanceStatus.WITHDRAWN, "2026-12-24")

        val daily = listOf(
            DailyActivityEntity(
                recordId = "d_1",
                pairId = null,
                ownerUid = "uid_a",
                ownerName = "Alex",
                dateIso = "2026-12-19",
                activityType = DailyActivityType.NOT_INTERESTED.name,
                shareWithPartner = false,
                privateNote = "PRIVATE_DAILY_NOTE",
                updatedAtMillis = 1L,
                syncStatus = "LOCAL_ONLY"
            )
        )

        val summary = ReportAnalytics.buildSummary(
            period = ReportPeriod.WEEKLY,
            anchorDate = LocalDate.of(2026, 12, 24),
            myUid = "uid_a",
            myName = "Alex",
            partnerUid = "uid_b",
            partnerName = "Sam",
            advances = listOf(aToB, aToBDuplicate, aToBDeclined, bToAAccepted, bToADeclined, aPending, bWithdrawn),
            dailyActivities = daily
        )

        assertEquals(6, summary.totalUniqueAdvances) // Duplicate adv_1 NOT double counted!
        assertEquals(3, summary.initiatedByA)
        assertEquals(3, summary.initiatedByB)
        assertEquals(3, summary.receivedByA)
        assertEquals(3, summary.receivedByB)
        assertEquals(2, summary.totalAccepted)
        assertEquals(2, summary.totalDeclined)
        assertEquals(1, summary.totalPending)
        assertEquals(1, summary.totalWithdrawn)
        assertEquals(1, summary.notInterestedDays)
        assertEquals(50.0, summary.overallAcceptancePercent, 0.01)
    }

    @Test
    fun `TEST 15 and 17 - docx and xlsx exports produce valid ZIPs and exclude private notes`() {
        val adv = makeAdvance(
            id = "adv_priv_test",
            initiatorUid = "uid_a",
            initiatorName = "Alex",
            receiverUid = "uid_b",
            receiverName = "Sam",
            status = AdvanceStatus.ACCEPTED,
            sharedNote = "Shared evening note",
            privateNote = "DO_NOT_LEAK_PRIVATE_NOTE"
        )
        val summary = ReportAnalytics.buildSummary(
            period = ReportPeriod.MONTHLY,
            anchorDate = LocalDate.of(2026, 12, 24),
            myUid = "uid_a",
            myName = "Alex",
            partnerUid = "uid_b",
            partnerName = "Sam",
            advances = listOf(adv),
            dailyActivities = emptyList()
        )

        val docxOut = ByteArrayOutputStream()
        OoxmlReportExporter.writeDocx(summary, docxOut)
        val docxContents = readZipEntries(docxOut.toByteArray())
        assertTrue(docxContents.containsKey("word/document.xml"))
        assertTrue(docxContents["word/document.xml"]!!.contains("Shared evening note"))
        assertFalse(docxContents["word/document.xml"]!!.contains("DO_NOT_LEAK_PRIVATE_NOTE"))

        val xlsxOut = ByteArrayOutputStream()
        OoxmlReportExporter.writeXlsx(summary, xlsxOut)
        val xlsxContents = readZipEntries(xlsxOut.toByteArray())
        assertTrue(xlsxContents.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(xlsxContents["xl/worksheets/sheet1.xml"]!!.contains("Shared evening note"))
        assertFalse(xlsxContents["xl/worksheets/sheet1.xml"]!!.contains("DO_NOT_LEAK_PRIVATE_NOTE"))
    }

    @Test
    fun `QR code generator produces valid square matrix with finder patterns`() {
        val matrix = QrCodeGenerator.encode("UMBONI|UMB-8K4P-29QR")
        assertTrue(matrix.size >= 21)
        assertEquals(matrix.size, matrix[0].size)
        // Top-left finder corner must be dark
        assertTrue(matrix[0][0])
        assertTrue(matrix[6][6])
        // Center of top-left finder (3,3) must be dark
        assertTrue(matrix[3][3])
    }

    @Test
    fun `Flo-style architecture - Receiver hides RECORD tab and Initiator shows it`() {
        val initiatorTabs = UmboniTab.visibleTabs(isAuthoritativeInitiator = true)
        val receiverTabs = UmboniTab.visibleTabs(isAuthoritativeInitiator = false)

        assertTrue(initiatorTabs.contains(UmboniTab.RECORD))
        assertEquals(5, initiatorTabs.size)

        assertFalse(receiverTabs.contains(UmboniTab.RECORD))
        assertEquals(4, receiverTabs.size)
    }

    @Test
    fun `Flo-style architecture - PairEntity resolves explicit and legacy initiator UIDs`() {
        val explicitPair = PairEntity(
            pairId = "p1",
            partnerAUid = "uid_a",
            partnerAName = "Alex",
            partnerARole = "RECEIVER",
            partnerBUid = "uid_b",
            partnerBName = "Sam",
            partnerBRole = "INITIATOR",
            initiatorUid = "uid_b",
            receiverUid = "uid_a",
            status = "ACTIVE",
            approvedByCsv = "uid_a,uid_b",
            connectionMethod = "QR_CODE",
            updatedAtMillis = 2L
        )
        assertEquals("uid_b", explicitPair.resolvedInitiatorUid())
        assertEquals("uid_a", explicitPair.resolvedReceiverUid())

        val legacyPair = explicitPair.copy(
            initiatorUid = "",
            receiverUid = "",
            partnerARole = "INITIATOR",
            partnerBRole = "RECEIVER"
        )
        assertEquals("uid_a", legacyPair.resolvedInitiatorUid())
        assertEquals("uid_b", legacyPair.resolvedReceiverUid())

        val doc = PairConnectionDoc(
            partnerAUid = "uid_a",
            partnerARole = "RECEIVER",
            partnerBUid = "uid_b",
            partnerBRole = "INITIATOR",
            initiatorUid = "",
            receiverUid = ""
        )
        assertEquals("uid_b", doc.resolvedInitiatorUid())
        assertEquals("uid_a", doc.resolvedReceiverUid())
    }

    @Test
    fun `Flo-style architecture - UmboniUiState enforces authoritative role from active pair`() {
        val pair = PairEntity(
            pairId = "p1",
            partnerAUid = "uid_a",
            partnerAName = "Alex",
            partnerARole = "INITIATOR",
            partnerBUid = "uid_b",
            partnerBName = "Sam",
            partnerBRole = "RECEIVER",
            initiatorUid = "uid_a",
            receiverUid = "uid_b",
            status = "ACTIVE",
            approvedByCsv = "uid_a,uid_b",
            connectionMethod = "QR_CODE",
            updatedAtMillis = 2L
        )

        val initiatorState = UmboniUiState(
            userId = "uid_a",
            activePair = pair
        )
        assertTrue(initiatorState.isAuthoritativeInitiator)
        assertEquals(RolePreference.INITIATOR, initiatorState.authoritativeRole)

        val receiverState = UmboniUiState(
            userId = "uid_b",
            activePair = pair
        )
        assertFalse(receiverState.isAuthoritativeInitiator)
        assertEquals(RolePreference.RECEIVER, receiverState.authoritativeRole)
    }

    @Test
    fun `v2_1 local entry - password and PIN lock switching without email`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scopeId = UmboniSecurityManager.getOrCreateLocalUserId(context)
        assertTrue(scopeId.startsWith("local_"))
        assertEquals(scopeId, UmboniSecurityManager.getOrCreateLocalUserId(context))

        val sec = UmboniSecurityManager(context, scopeId)
        sec.clearPin()
        assertEquals(LocalLockType.NONE, sec.activeLockType())
        assertFalse(sec.isLockEnabled())

        sec.setPin("2468")
        assertEquals(LocalLockType.PIN, sec.activeLockType())
        assertTrue(sec.isLockEnabled())
        assertTrue(sec.verifyCredential("2468"))
        assertFalse(sec.verifyCredential("1357"))

        sec.setPassword("MyStrong#Pass")
        assertEquals(LocalLockType.PASSWORD, sec.activeLockType())
        assertTrue(sec.isPasswordLockActive())
        assertTrue(sec.verifyCredential("MyStrong#Pass"))
        assertFalse(sec.verifyCredential("2468"))

        sec.clearPin()
        assertEquals(LocalLockType.NONE, sec.activeLockType())
        assertFalse(sec.isLockEnabled())
    }

    @Test
    fun `v2_1 local profile persistence and optional EMAIL_PAIRING connection methods`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sec = UmboniSecurityManager(context, "local_profile_test_scope")
        sec.saveLocalProfileFields(
            mapOf(
                "displayName" to "Jordan",
                "themePreset" to "MASCULINE",
                "colorPalette" to "BLUE",
                "themeMode" to "DARK",
                "fontScale" to 1.15f,
                "discreetNotifications" to false
            )
        )
        val loaded = sec.loadLocalProfile("Default")
        assertEquals("Jordan", loaded.displayName)
        assertEquals("MASCULINE", loaded.themePreset)
        assertEquals("BLUE", loaded.colorPalette)
        assertEquals("DARK", loaded.themeMode)
        assertEquals(1.15, loaded.fontScale, 0.01)
        assertFalse(loaded.discreetNotifications)

        val methods = ConnectionMethod.entries.map { it.name }.toSet()
        assertTrue(methods.contains("BLE"))
        assertTrue(methods.contains("QR_CODE"))
        assertTrue(methods.contains("LOCAL_HOTSPOT"))
        assertTrue(methods.contains("WIFI_DIRECT"))
        assertTrue(methods.contains("GOOGLE_SIGN_IN"))
        assertTrue(methods.contains("INVITE_CODE"))
        assertTrue(methods.contains("EMAIL_PAIRING"))
    }

    @Test
    fun `v2_3 AutoPairOrchestrator retries each method 3 times then switches and stops on success`() =
        kotlinx.coroutines.test.runTest {
            val attempts = mutableListOf<Pair<ConnectionMethod, Int>>()
            val orchestrator = com.example.data.connectivity.AutoPairOrchestrator(
                methods = listOf(
                    ConnectionMethod.BLE,
                    ConnectionMethod.WIFI_DIRECT,
                    ConnectionMethod.LOCAL_HOTSPOT
                ),
                maxAttemptsPerMethod = 3,
                retryDelayMillis = 0L
            )
            val result = orchestrator.runUntilPaired(
                isAlreadyPaired = { false },
                tryMethodOnce = { method, attempt ->
                    attempts.add(method to attempt)
                    method == ConnectionMethod.WIFI_DIRECT && attempt == 2
                },
                maxCycles = 1
            )
            assertEquals(ConnectionMethod.WIFI_DIRECT, result)
            // BLE tried exactly 3 times, then WIFI_DIRECT succeeded on attempt 2 and stopped immediately (no LOCAL_HOTSPOT)
            assertEquals(
                listOf(
                    ConnectionMethod.BLE to 1,
                    ConnectionMethod.BLE to 2,
                    ConnectionMethod.BLE to 3,
                    ConnectionMethod.WIFI_DIRECT to 1,
                    ConnectionMethod.WIFI_DIRECT to 2
                ),
                attempts
            )
            assertTrue(orchestrator.state.value.stoppedBecausePaired)
            assertFalse(orchestrator.state.value.isRunning)
        }

    @Test
    fun `v2_3 AutoPairOrchestrator skips immediately when already paired`() =
        kotlinx.coroutines.test.runTest {
            var calls = 0
            val orchestrator = com.example.data.connectivity.AutoPairOrchestrator(retryDelayMillis = 0L)
            val result = orchestrator.runUntilPaired(
                isAlreadyPaired = { true },
                tryMethodOnce = { _, _ ->
                    calls++
                    false
                }
            )
            assertEquals(null, result)
            assertEquals(0, calls)
            assertTrue(orchestrator.state.value.stoppedBecausePaired)
        }

    @Test
    fun `v2_3 SupabaseSyncClient blocks secret and service_role keys and falls back gracefully when unconfigured`() {
        val unconfigured = com.example.data.remote.SupabaseSyncClient(projectUrl = "", publishableKey = "")
        val unconfState = unconfigured.inspectConfig()
        assertFalse(unconfState.isConfigured)
        assertTrue(unconfState.isSafePublicKey)

        val secretKeyClient = com.example.data.remote.SupabaseSyncClient(
            projectUrl = "https://demo.supabase.co",
            publishableKey = "sb_secret_should_never_be_allowed"
        )
        assertFalse(secretKeyClient.isConfigured())
        assertFalse(secretKeyClient.inspectConfig().isSafePublicKey)

        val serviceRoleClient = com.example.data.remote.SupabaseSyncClient(
            projectUrl = "https://demo.supabase.co",
            publishableKey = "ey_fake_service_role_token"
        )
        assertFalse(serviceRoleClient.isConfigured())
        assertFalse(serviceRoleClient.inspectConfig().isSafePublicKey)

        val validClient = com.example.data.remote.SupabaseSyncClient(
            projectUrl = "https://demo.supabase.co",
            publishableKey = "sb_publishable_valid_client_key_12345"
        )
        assertTrue(validClient.isConfigured())
        assertTrue(validClient.inspectConfig().isSafePublicKey)
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                result[entry.name] = String(zis.readBytes(), Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        return result
    }
}

