package com.tappyai.app.reviews.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules behind "a clip that cannot play shows a friendly state, never a bare black frame". */
class ClipStatusTest {
    @Test fun `a fatal player error asks for a new cookie three times, then gives up`() {
        assertTrue(shouldReaskAfterPlayerError(0))
        assertTrue(shouldReaskAfterPlayerError(1))
        assertTrue(shouldReaskAfterPlayerError(2))
        assertFalse(shouldReaskAfterPlayerError(3))
        assertEquals(3, MAX_PLAYER_RECOVERIES)
    }

    @Test fun `each access state maps to its own status`() {
        assertEquals(ClipStatus.Loading, clipStatusFor(PlaybackAccess.Loading))
        assertEquals(ClipStatus.Unavailable, clipStatusFor(PlaybackAccess.NotAvailable))
        assertEquals(ClipStatus.Failed, clipStatusFor(PlaybackAccess.Failed))
    }

    @Test fun `only a possibly transient failure offers Try again`() {
        assertTrue(clipStatusOffersRetry(ClipStatus.Failed))
        assertFalse(clipStatusOffersRetry(ClipStatus.Unavailable))
        assertFalse(clipStatusOffersRetry(ClipStatus.Loading))
    }
}
