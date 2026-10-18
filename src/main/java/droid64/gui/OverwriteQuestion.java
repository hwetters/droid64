package droid64.gui;

import java.awt.Component;

import javax.swing.JOptionPane;

import droid64.DroiD64;

/**
 * Asks whether a file which is already where a file is copied to gets overwritten. One question is used for all the
 * files of a copy, so that an answer for all of them is kept, and a cancel stops the rest. Without the
 * {@link Setting#ASK_OVERWRITE} setting, files are overwritten without asking.
 */
final class OverwriteQuestion {

	enum Answer { OVERWRITE, SKIP, CANCEL }

	static final String OVERWRITE = "Overwrite";
	static final String OVERWRITE_ALL = "Overwrite all";
	static final String SKIP = "Skip";
	static final String SKIP_ALL = "Skip all";
	static final String CANCEL = "Cancel";

	private final Component parent;
	private final boolean severalFiles;
	/** The answer for all the files which follow, or null to ask */
	private Answer forAll;

	/**
	 * @param parent the parent of the dialog
	 * @param severalFiles true when several files are copied, to answer for all of them
	 */
	OverwriteQuestion(Component parent, boolean severalFiles) {
		this.parent = parent;
		this.severalFiles = severalFiles;
	}

	/**
	 * @param name the name of the file which is already there
	 * @param where the folder or image which has it
	 * @return whether it gets overwritten, skipped, or the copy is cancelled. Closing the dialog cancels.
	 */
	Answer ask(String name, String where) {
		if (forAll != null) {
			return forAll;
		} else if (!Boolean.TRUE.equals(Setting.ASK_OVERWRITE.getBoolean())) {
			return Answer.OVERWRITE;
		}
		var options = severalFiles ? new String[] { OVERWRITE, OVERWRITE_ALL, SKIP, SKIP_ALL, CANCEL }
				: new String[] { OVERWRITE, SKIP, CANCEL };
		int choice = JOptionPane.showOptionDialog(parent, name + " is already in " + where + ".\nOverwrite it?",
				DroiD64.PROGNAME + " - File exists", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
				options, SKIP);
		var option = choice >= 0 ? options[choice] : CANCEL;
		switch (option) {
		case OVERWRITE:
			return Answer.OVERWRITE;
		case OVERWRITE_ALL:
			forAll = Answer.OVERWRITE;
			return forAll;
		case SKIP:
			return Answer.SKIP;
		case SKIP_ALL:
			forAll = Answer.SKIP;
			return forAll;
		default:
			forAll = Answer.CANCEL;
			return forAll;
		}
	}

	/** @return true when the copy was cancelled */
	boolean isCancelled() {
		return forAll == Answer.CANCEL;
	}
}
