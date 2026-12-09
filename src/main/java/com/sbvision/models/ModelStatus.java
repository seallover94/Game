package com.sbvision.models;

/** Observable status of the model subsystem for the dashboard. */
public record ModelStatus(State state, String message, String activeModel) {
    public enum State { NOT_CONFIGURED, LOADING, READY, FAILED }

    public static ModelStatus notConfigured(String msg) { return new ModelStatus(State.NOT_CONFIGURED, msg, null); }
}
