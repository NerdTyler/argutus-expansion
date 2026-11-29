package com.argutus.schemes.hook;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;

/**
 * HIGH-1 (1.0.1): the hook resolution discipline — transients NEVER
 * latch, success latches, only a genuine post-enable failure may
 * hard-latch. This is the state machine every Schemes hook now
 * resolves through.
 */
class HookLatchTest {

    @Test void transientMissesNeverSettle() {
        HookLatch l = new HookLatch();
        for (int i = 0; i < 100; i++) l.noteTransient();
        assertTrue(l.isPending());
        assertFalse(l.isConnected());
        assertFalse(l.isHardFailed());
        assertEquals(100, l.transientAttempts());
    }

    @Test void firstTransientIsSignalledExactlyOnce() {
        HookLatch l = new HookLatch();
        assertTrue(l.noteTransient(), "first transient miss is the log-once signal");
        assertFalse(l.noteTransient());
        assertFalse(l.noteTransient());
    }

    @Test void transientThenSuccessConnects() {
        HookLatch l = new HookLatch();
        l.noteTransient();
        l.noteTransient();
        l.connect();
        assertTrue(l.isConnected());
        assertTrue(l.isSettled());
    }

    @Test void successIsTerminal() {
        HookLatch l = new HookLatch();
        l.connect();
        l.hardFail();
        assertFalse(l.noteTransient());
        assertTrue(l.isConnected(), "a connected latch cannot be moved by later failure/transient notes");
        assertFalse(l.isHardFailed());
    }

    @Test void hardFailIsTerminal() {
        HookLatch l = new HookLatch();
        l.noteTransient();
        l.hardFail();
        l.connect();
        assertTrue(l.isHardFailed(), "a hard-failed latch cannot be resurrected by a later connect()");
        assertFalse(l.isConnected());
    }

    @Test void hardFailAfterTransientsKeepsAttemptCount() {
        HookLatch l = new HookLatch();
        l.noteTransient();
        l.noteTransient();
        l.noteTransient();
        l.hardFail();
        assertEquals(3, l.transientAttempts());
        assertTrue(l.isSettled());
    }
}
