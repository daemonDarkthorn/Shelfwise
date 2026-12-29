package com.darkthornstudios.libraryscanner2;

/** Coordinates scan sessions with the single in-flight OCR operation. */
final class ScanSessionController {

    private long generation;
    private long operationGeneration = -1;
    private boolean scanning;
    private boolean destroyed;

    synchronized long startSession() {
        if (destroyed) {
            return generation;
        }
        generation++;
        scanning = true;
        return generation;
    }

    synchronized void stopSession() {
        generation++;
        scanning = false;
    }

    synchronized void destroy() {
        generation++;
        scanning = false;
        destroyed = true;
    }

    /** Returns this operation's session generation, or -1 when the frame is rejected. */
    synchronized long tryStartOperation() {
        if (!scanning || destroyed || operationGeneration != -1) {
            return -1;
        }
        operationGeneration = generation;
        return operationGeneration;
    }

    synchronized boolean isCurrentSession(long operationSession) {
        return scanning && !destroyed && generation == operationSession;
    }

    synchronized boolean isScanning() {
        return scanning && !destroyed;
    }

    synchronized void finishOperation(long operationSession) {
        if (operationGeneration == operationSession) {
            operationGeneration = -1;
        }
    }

    synchronized boolean isOperationInFlight() {
        return operationGeneration != -1;
    }

    synchronized boolean isDestroyed() {
        return destroyed;
    }
}
