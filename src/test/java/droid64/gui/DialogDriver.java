package droid64.gui;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import javax.swing.AbstractButton;
import javax.swing.JFormattedTextField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Answers the dialogs a test opens, one action for each dialog in the order they open. A dialog without an action
 * is closed, like with the close button of its window. The titles of the dialogs are kept, to check what was shown.
 */
final class DialogDriver implements AutoCloseable {

	private final Queue<Consumer<Window>> actions = new ConcurrentLinkedQueue<>();
	private final List<String> titles = Collections.synchronizedList(new ArrayList<>());
	private final AWTEventListener listener = event -> {
		if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof Dialog) {
			var dialog = (Dialog) event.getSource();
			titles.add(dialog.getTitle());
			var action = actions.poll();
			SwingUtilities.invokeLater(() -> {
				if (action != null) {
					action.accept(dialog);
				} else {
					dialog.dispose();
				}
			});
		}
	};

	DialogDriver() {
		Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.WINDOW_EVENT_MASK);
	}

	/** Answer the next dialog with the action. */
	DialogDriver then(Consumer<Window> action) {
		actions.add(action);
		return this;
	}

	/** @return the titles of the dialogs which were shown, in order */
	List<String> titles() {
		return new ArrayList<>(titles);
	}

	@Override
	public void close() {
		Toolkit.getDefaultToolkit().removeAWTEventListener(listener);
	}

	/** Type the text in the first text field which can be edited, and press OK. */
	static Consumer<Window> type(String text) {
		return window -> {
			find(window, JTextField.class).stream()
					.filter(f -> f.isEditable() && f.isShowing() && !(f instanceof JFormattedTextField))
					.findFirst().orElseThrow(() -> new AssertionError("No text field")).setText(text);
			pressOk().accept(window);
		};
	}

	/** Press OK. */
	static Consumer<Window> pressOk() {
		return press(UIManager.getString("OptionPane.okButtonText"));
	}

	/** Press the button with the text. */
	static Consumer<Window> press(String text) {
		return window -> find(window, AbstractButton.class).stream().filter(b -> text.equals(b.getText()))
				.findFirst().orElseThrow(() -> new AssertionError("No button " + text)).doClick();
	}

	static <T> List<T> find(Container container, Class<T> type) {
		var found = new ArrayList<T>();
		for (Component c : container.getComponents()) {
			if (type.isInstance(c)) {
				found.add(type.cast(c));
			}
			if (c instanceof Container) {
				found.addAll(find((Container) c, type));
			}
		}
		return found;
	}
}
