package com.maislog.nextpad;

import javafx.application.Application;

/**
 * Entry point for packaged installers. JavaFX refuses to start when the main class itself
 * extends {@link Application} and JavaFX is on the class path, so the installers start here.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(NextPadApplication.class, args);
    }
}
