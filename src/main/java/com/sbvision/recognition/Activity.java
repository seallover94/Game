package com.sbvision.recognition;

/** Activity states reported by the engine. */
public enum Activity {
    UNKNOWN, IDLE, MINING, FISHING, FARMING;

    /** The three activities that have dedicated recognisers. */
    public static final Activity[] RECOGNISED = {MINING, FISHING, FARMING};

    public boolean isRecognisedActivity() {
        return this == MINING || this == FISHING || this == FARMING;
    }
}
