package com.sbvision.ui;

import javafx.scene.Node;

/** A dashboard page. refresh() is called on the FX thread at the UI tick rate. */
public interface Page {
    String title();
    Node view();
    void refresh(UiSnapshot s);
    default void onShow() {}
}
