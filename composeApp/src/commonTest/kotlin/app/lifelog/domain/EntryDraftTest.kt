package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EntryDraftTest {
    @Test fun trimsAndDeduplicatesTags() {
        val draft = EntryDraft(title = " A ", body = " B ", tagsInput = "work, #Work, home")
        assertEquals("A", draft.normalizedTitle)
        assertEquals(listOf("work", "home"), draft.tags)
        assertIs<DraftValidation.Valid>(draft.validate())
    }
    @Test fun rejectsEmptyEntry() {
        assertIs<DraftValidation.Invalid>(EntryDraft().validate())
    }
    @Test fun rejectsLongTitle() {
        assertIs<DraftValidation.Invalid>(EntryDraft(title = "x".repeat(181)).validate())
    }
}
