package droid64.gui;

import javax.swing.JTextArea;

public class ConsoleStream extends StringOutputStream {
	private final JTextArea textArea;

	/** Constructor
	 * @param textArea the text field
	 */
	public ConsoleStream(JTextArea textArea) {
		this.textArea = textArea;
	}

	@Override
	public ConsoleStream append(String str) {
		// redirects data to the text area
		textArea.append(str);
		// scrolls the text area to the end of data
		textArea.setCaretPosition(textArea.getDocument().getLength());
		return this;
	}

	@Override
	public ConsoleStream clear() {
		set("");
		return this;
	}

	@Override
	public ConsoleStream set(String str) {
		textArea.setText(str);
		return this;
	}
}