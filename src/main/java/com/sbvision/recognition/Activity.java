package com.sbvision.recognition;

/** Activity states reported by the engine. */
public enum Activity {
    UNKNOWN, IDLE, MINING, FISHING, FARMING, COMBAT;

    /** The activities that have dedicated recognisers. */
    public static final Activity[] RECOGNISED = {MINING, FISHING, FARMING, COMBAT};

    public boolean isRecognisedActivity() {
        return this == MINING || this == FISHING || this == FARMING || this == COMBAT;
    }
}
