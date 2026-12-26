package dev.blizzard.app;

import dev.blizzard.app.ui.App;
import javafx.application.Application;

/** Java refuses to start a class that is itself a JavaFX application from the class path. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        Application.launch(App.class, args);
    }
}
