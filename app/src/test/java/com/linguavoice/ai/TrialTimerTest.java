package com.linguavoice.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** No Android clock or sleep needed. A fresh timer represents a new process. */
public class TrialTimerTest {
    private long now = 1_000_000;
    private long balance = TrialTimer.LIMIT_MS;
    private boolean writable = true;

    private TrialTimer open() {
        TrialTimer timer = new TrialTimer(balance, () -> now, value -> {
            if (!writable) return false;
            balance = value;
            return true;
        });
        timer.resume();
        return timer;
    }

    @Test public void setupDoesNotConsumeTheEightMinutes() {
        TrialTimer timer = open();
        now += 900_000;
        timer.pause();
        timer.resume();
        assertFalse(timer.running());
        assertEquals(480_000, balance);
        assertEquals(480_000, timer.remainingMs());
        timer.start();
        assertTrue(timer.running());
        assertEquals(480_000, timer.remainingMs());
    }

    @Test public void repeatedStartsDoNotResetTheDeadlineAndExpiryIsPermanent() {
        TrialTimer timer = open();
        timer.start();
        now += 179_000;
        timer.start();
        timer.resume();
        now += 300_999;
        assertEquals(1, timer.remainingMs());
        assertTrue(timer.running());
        now++;
        assertEquals(0, timer.remainingMs());
        assertFalse(timer.running());
        assertEquals(0, balance);
        TrialTimer reopened = open();
        reopened.start();
        assertFalse(reopened.running());
        assertEquals(0, reopened.remainingMs());
        assertFalse(reopened.storageError());
    }

    @Test public void backgroundTimeIsFreeAndTheBalanceSurvivesRelaunch() {
        TrialTimer timer = open();
        timer.start();
        now += 12_345;
        timer.pause();
        now += 86_400_000;
        timer.pause();
        assertFalse(timer.running());
        assertEquals(467_655, timer.remainingMs());
        assertEquals(467_655, balance);
        TrialTimer reopened = open();
        assertTrue(reopened.running());
        now += 1_250;
        reopened.pause();
        assertEquals(466_405, balance);
        reopened.resume();
        now += 466_405;
        reopened.pause();
        assertEquals(0, balance);
    }

    @Test public void immediatePauseStillRecordsFirstUse() {
        TrialTimer timer = open();
        timer.start();
        timer.pause();
        assertTrue(open().running());
    }

    @Test public void delayedTickChargesElapsedTimeAndClampsAtZero() {
        TrialTimer timer = open();
        timer.start();
        now += 35_698;
        assertEquals(444_302, timer.remainingMs());
        now += 600_000;
        assertEquals(0, timer.remainingMs());
        assertEquals(0, balance);
        assertFalse(timer.running());
    }

    @Test public void backwardTickCannotIncreaseTimeOrChargeAnIntervalTwice() {
        TrialTimer timer = open();
        timer.start();
        now += 3_500;
        assertEquals(476_500, timer.remainingMs());
        now -= 1_000;
        assertEquals(476_500, timer.remainingMs());
        now += 1_500;
        assertEquals(476_000, timer.remainingMs());
    }

    @Test public void uncleanExitUsesTheReservationAndCleanPauseReturnsUnusedTime() {
        TrialTimer timer = open();
        timer.start();
        assertEquals(475_000, balance);
        now += 5_000;
        assertEquals(475_000, timer.remainingMs());
        assertEquals(470_000, balance);
        // Process dies without pausing. Reopening cannot recover the reserved seconds.
        TrialTimer replacement = open();
        assertEquals(470_000, replacement.remainingMs());
        now += 700;
        replacement.pause();
        assertEquals(469_300, balance);
    }

    @Test public void renewsBeforeTheNextRepaintCanPassTheReservation() {
        TrialTimer timer = open();
        timer.start();
        now += 4_003;
        assertEquals(475_997, timer.remainingMs());
        assertEquals(470_997, balance);
        now += 1_010;
        assertTrue(open().remainingMs() <= 480_000 - 5_013);
    }

    @Test public void failedReservationStopsUseImmediately() {
        TrialTimer timer = open();
        timer.start();
        now += 5_000;
        writable = false;
        assertEquals(0, timer.remainingMs());
        assertTrue(timer.storageError());
        timer.start();
        assertFalse(timer.running());
        assertEquals(475_000, balance);
    }

    @Test public void invalidStoredBalancesDoNotGrantAnotherTrial() {
        for (long invalid : new long[]{-1, 480_001, Long.MAX_VALUE}) {
            balance = invalid;
            TrialTimer timer = open();
            assertTrue(timer.storageError());
            assertEquals(0, timer.remainingMs());
            assertFalse(timer.running());
        }
    }

    @Test public void displayRoundsUpUntilTheLastMillisecond() {
        assertEquals("8:00", TrialTimer.display(480_000));
        assertEquals("8:00", TrialTimer.display(479_001));
        assertEquals("7:59", TrialTimer.display(479_000));
        assertEquals("1:00", TrialTimer.display(59_999));
        assertEquals("0:01", TrialTimer.display(1));
        assertEquals("0:00", TrialTimer.display(0));
    }
}
