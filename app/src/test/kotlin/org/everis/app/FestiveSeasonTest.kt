package org.everis.app

import org.everis.app.data.BackupPayload
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FestiveSeasonTest {
    @Test fun seasonStartsOnFirstDecemberAndEndsAfterFourteenthJanuary() {
        assertFalse(festiveSeason(LocalDate.of(2026, 11, 30)))
        assertTrue(festiveSeason(LocalDate.of(2026, 12, 1)))
        assertTrue(festiveSeason(LocalDate.of(2026, 12, 31)))
        assertTrue(festiveSeason(LocalDate.of(2027, 1, 1)))
        assertTrue(festiveSeason(LocalDate.of(2027, 1, 15)))
        assertTrue(festiveSeason(LocalDate.of(2027, 2, 28)))
        assertTrue(festiveSeason(LocalDate.of(2028, 2, 29)))
        assertFalse(festiveSeason(LocalDate.of(2027, 3, 1)))
        assertFalse(festiveSeason(LocalDate.of(2027, 7, 1)))
    }

    @Test fun decorIsOnByDefaultAndTheChoiceSurvivesBackups() {
        assertTrue(DiaryState().festiveDecor)
        val decoded = BackupPayload.validate(BackupPayload.encode(JSONObject().put("festiveDecor", false)))
        assertFalse(decoded.getBoolean("festiveDecor"))
    }

    @Test fun failedWriteRollsBackDecorPreview() {
        val saved = DiaryState(festiveDecor = true)
        assertTrue(saved.copy(festiveDecor = false).withPreferencesFrom(saved).festiveDecor)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonBooleanDecorPreferenceIsRejected() {
        val bytes = """{"format":"everis-backup","version":1,"payload":{"festiveDecor":"yes"}}""".toByteArray()
        BackupPayload.validate(bytes)
    }
}
