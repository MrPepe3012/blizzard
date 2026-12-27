package dev.blizzard.app.ui;

import dev.blizzard.app.options.KeyNames;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.collections.FXCollections;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.input.InputEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.util.StringConverter;

/** Chooses a key by pressing it, or from a list. */
final class KeyField extends HBox {
    private final Texts texts;
    private final Consumer<String> onChoose;
    private final Runnable onUnknown;
    private final Button button = new Button();
    private final ComboBox<String> list = new ComboBox<>();
    private final EventHandler<InputEvent> listener = this::listen;
    private Scene listening;
    /** It is chosen when it is released, because it may be the first half of another one, such as AltGr. */
    private KeyCode modifier;
    private String key;

    /** {@code onUnknown} is called if there is no telling which key was pressed. */
    KeyField(Texts texts, String key, Consumer<String> onChoose, Runnable onUnknown) {
        this.texts = texts;
        this.onChoose = onChoose;
        this.onUnknown = onUnknown;
        getStyleClass().add("key-field");
        button.getStyleClass().add("key");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> start());
        button.focusedProperty().addListener((property, was, focused) -> {
            if (!focused) {
                stop();
            }
        });
        list.setConverter(new StringConverter<>() {
            @Override
            public String toString(String item) {
                return item == null ? "" : texts.keys().name(item);
            }

            @Override
            public String fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        list.setItems(FXCollections.observableArrayList(KeyNames.all()));
        list.valueProperty().addListener((property, was, chosen) -> {
            if (chosen != null && !chosen.equals(this.key)) {
                choose(chosen);
            }
        });
        getChildren().addAll(button, list);
        show(key);
    }

    private void show(String key) {
        this.key = key;
        button.setText(texts.keys().name(key));
        list.setValue(key);
    }

    private void choose(String chosen) {
        stop();
        show(chosen);
        onChoose.accept(chosen);
    }

    private void start() {
        button.requestFocus();
        button.setText(texts.get("key.press"));
        button.getStyleClass().add("listening");
        modifier = null;
        listening = getScene();
        listening.addEventFilter(InputEvent.ANY, listener);
    }

    private void stop() {
        if (listening != null) {
            listening.removeEventFilter(InputEvent.ANY, listener);
            listening = null;
            button.getStyleClass().remove("listening");
            button.setText(texts.keys().name(key));
        }
    }

    private void listen(InputEvent event) {
        if (event instanceof KeyEvent pressed) {
            // Otherwise it could also press a button or move to the next one.
            event.consume();
            listen(pressed);
        } else if (event instanceof MouseEvent mouse && mouse.getEventType() == MouseEvent.MOUSE_PRESSED) {
            if (isInside(event.getTarget())) {
                event.consume();
                finish(KeyNames.of(mouse.getButton()));
            } else {
                stop();
            }
        }
    }

    private void listen(KeyEvent event) {
        KeyCode code = event.getCode();
        if (event.getEventType() == KeyEvent.KEY_RELEASED) {
            if (code == modifier) {
                finish(KeyNames.of(code));
            }
        } else if (event.getEventType() == KeyEvent.KEY_PRESSED) {
            if (code == KeyCode.ESCAPE) {
                stop();
            } else if (code.isModifierKey() && code != KeyCode.ALT_GRAPH) {
                modifier = code;
            } else {
                finish(KeyNames.of(code));
            }
        }
    }

    private void finish(Optional<String> chosen) {
        stop();
        chosen.ifPresentOrElse(this::choose, onUnknown);
    }

    private boolean isInside(Object target) {
        for (Node node = target instanceof Node start ? start : null; node != null; node = node.getParent()) {
            if (node == button) {
                return true;
            }
        }
        return false;
    }
}
