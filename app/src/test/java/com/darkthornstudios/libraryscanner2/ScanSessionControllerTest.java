package com.darkthornstudios.libraryscanner2;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ScanSessionControllerTest {

    @Test
    public void newSessionWaitsForPreviousOperationAndIgnoresOldResults() {
        ScanSessionController sessions = new ScanSessionController();

        sessions.startSession();
        long sessionAOperation = sessions.tryStartOperation();
        assertTrue(sessionAOperation >= 0);

        sessions.stopSession();
        long sessionB = sessions.startSession();

        assertFalse(sessions.isCurrentSession(sessionAOperation));
        assertEquals(-1, sessions.tryStartOperation());

        sessions.finishOperation(sessionAOperation);
        long sessionBOperation = sessions.tryStartOperation();

        assertEquals(sessionB, sessionBOperation);
        sessions.finishOperation(sessionAOperation);
        assertTrue(sessions.isOperationInFlight());
        assertTrue(sessions.isCurrentSession(sessionBOperation));

        sessions.finishOperation(sessionBOperation);
        assertFalse(sessions.isOperationInFlight());
    }

    @Test
    public void destroyedControllerRejectsNewOperations() {
        ScanSessionController sessions = new ScanSessionController();
        sessions.startSession();
        sessions.destroy();

        assertFalse(sessions.isScanning());
        assertEquals(-1, sessions.tryStartOperation());
    }

    @Test
    public void stoppingAndStartingSessionInvalidatesPreviousGeneration() {
        ScanSessionController sessions = new ScanSessionController();
        sessions.startSession();
        long oldOperation = sessions.tryStartOperation();

        sessions.stopSession();
        long nextSession = sessions.startSession();

        assertFalse(sessions.isCurrentSession(oldOperation));
        assertTrue(nextSession > oldOperation);
        assertEquals(-1, sessions.tryStartOperation());

        sessions.finishOperation(oldOperation);
        assertEquals(nextSession, sessions.tryStartOperation());
    }
}
