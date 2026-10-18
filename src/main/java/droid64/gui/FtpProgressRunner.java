package droid64.gui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.KeyAdapter;
import java.awt.event.MouseAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import droid64.DroiD64;
import droid64.d64.CbmException;
import droid64.d64.FtpListing;

/**<pre style='font-family:sans-serif;'>
 * Created on 10.10.2026
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2026 Henrik Wetterstrom
 *
 *   This program is free software; you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation; either version 2 of the License, or
 *   (at your option) any later version.
 *
 *   This program is distributed in the hope that it will be useful,
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *   GNU General Public License for more details.
 *
 *   You should have received a copy of the GNU General Public License
 *   along with this program; if not, write to the Free Software
 *   Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 *
 *   http://droid64.sourceforge.net
 *
 * @author henrik
 * </pre>
 *
 * Runs work on FTP servers in the background, so the window is still drawn. When the work takes more than a few
 * seconds, like on a slow server or with a large file, a dialog shows the progress and lets the user cancel.
 */
public class FtpProgressRunner implements FtpListing.Runner {

	/** How long the work may take before the dialog is shown. */
	static final int DIALOG_DELAY_MS = 5000;
	private static final int UPDATE_MS = 200;

	private final JFrame frame;
	/** True while work runs, when nothing else may be started. */
	private static final AtomicBoolean BUSY = new AtomicBoolean();

	/**
	 * @param frame the main window, which is blocked while the work runs
	 */
	public FtpProgressRunner(JFrame frame) {
		this.frame = frame;
	}

	/**
	 * @return true while work on an FTP server runs, when nothing else may be opened
	 */
	public static boolean isBusy() {
		return BUSY.get();
	}

	@Override
	public <T> T run(FtpListing.Transfer transfer, FtpListing.Work<T> work) throws CbmException {
		if (BUSY.get()) {
			// Something already waits for an FTP server
			throw new CbmException("Wait for the FTP transfer to finish, or cancel it.");
		}
		if (!SwingUtilities.isEventDispatchThread()) {
			// Not from the window: nothing to show
			return work.call();
		}
		var result = new AtomicReference<T>();
		var error = new AtomicReference<Throwable>();
		var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
		var dialog = new ProgressDialog(transfer);
		var thread = new Thread(() -> {
			try {
				result.set(work.call());
			} catch (Throwable e) { //NOSONAR
				error.set(e);
			} finally {
				SwingUtilities.invokeLater(dialog::close);
				loop.exit();
			}
		}, "ftp");
		thread.setDaemon(true);
		BUSY.set(true);
		var blocker = blockInput();
		// Shortcuts like Alt+L work whatever has the focus, so keys to the main window are dropped. The dialog gets its keys.
		KeyEventDispatcher keyBlocker = e -> SwingUtilities.getWindowAncestor(e.getComponent()) == frame || e.getComponent() == frame;
		var focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
		focusManager.addKeyEventDispatcher(keyBlocker);
		var showTimer = new Timer(DIALOG_DELAY_MS, e -> dialog.open());
		showTimer.setRepeats(false);
		try {
			thread.start();
			showTimer.start();
			// Handles the events of the window, and returns when the work is done
			loop.enter();
		} finally {
			showTimer.stop();
			dialog.close();
			focusManager.removeKeyEventDispatcher(keyBlocker);
			unblockInput(blocker);
			BUSY.set(false);
		}
		var e = error.get();
		if (e instanceof CbmException) {
			throw (CbmException) e;
		} else if (e instanceof RuntimeException) {
			throw (RuntimeException) e;
		} else if (e != null) {
			throw new CbmException(e.getMessage(), e);
		}
		return result.get();
	}

	/**
	 * Block mouse and keys in the main window, so nothing else is started while the work runs.
	 * @return the previous glass pane
	 */
	private java.awt.Component blockInput() {
		var previous = frame.getGlassPane();
		var glass = new JPanel();
		glass.setOpaque(false);
		glass.addMouseListener(new MouseAdapter() { });
		glass.addMouseMotionListener(new MouseAdapter() { });
		glass.addKeyListener(new KeyAdapter() { });
		glass.setFocusable(true);
		glass.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
		frame.setGlassPane(glass);
		glass.setVisible(true);
		glass.requestFocusInWindow();
		return previous;
	}

	private void unblockInput(java.awt.Component previous) {
		frame.getGlassPane().setVisible(false);
		frame.setGlassPane(previous);
	}

	/** Shows the progress, with a button to cancel. */
	private final class ProgressDialog {
		private final FtpListing.Transfer transfer;
		private JDialog dialog;
		private Timer updater;
		private JProgressBar bar;
		private JLabel bytes;
		private boolean closed;

		ProgressDialog(FtpListing.Transfer transfer) {
			this.transfer = transfer;
		}

		void open() {
			if (closed) {
				return;
			}
			dialog = new JDialog(frame, DroiD64.PROGNAME + " - FTP", false);
			dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
			dialog.addWindowListener(new WindowAdapter() {
				@Override
				public void windowClosing(WindowEvent e) {
					cancel();
				}
			});
			var panel = new JPanel(new BorderLayout(8, 8));
			panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
			var text = new JPanel(new BorderLayout(4, 4));
			text.add(new JLabel(transfer.getDescription()), BorderLayout.NORTH);
			text.add(new JLabel("DroiD64 waits until it is done, or cancelled."), BorderLayout.SOUTH);
			panel.add(text, BorderLayout.NORTH);
			bar = new JProgressBar(0, 1000);
			bar.setIndeterminate(transfer.getTotal() <= 0);
			bar.setStringPainted(transfer.getTotal() > 0);
			bytes = new JLabel(" ");
			var middle = new JPanel(new BorderLayout(4, 4));
			middle.add(bar, BorderLayout.NORTH);
			middle.add(bytes, BorderLayout.SOUTH);
			panel.add(middle, BorderLayout.CENTER);
			var cancel = new JButton("Cancel");
			cancel.addActionListener(e -> cancel());
			var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
			buttons.add(cancel);
			panel.add(buttons, BorderLayout.SOUTH);
			dialog.setContentPane(panel);
			dialog.getRootPane().setDefaultButton(cancel);
			dialog.pack();
			dialog.setSize(Math.max(dialog.getWidth(), 420), dialog.getHeight());
			dialog.setLocationRelativeTo(frame);
			update();
			updater = new Timer(UPDATE_MS, e -> update());
			updater.start();
			dialog.setVisible(true);
		}

		private void update() {
			long done = transfer.getDone();
			long total = transfer.getTotal();
			if (total > 0) {
				bar.setValue((int) Math.min(1000, done * 1000 / total));
				bar.setString((done * 100 / total) + " %");
				bytes.setText(format(done) + " of " + format(total));
			} else {
				bytes.setText(done > 0 ? format(done) : "Waiting for the server...");
			}
		}

		private void cancel() {
			if (bytes != null) {
				bytes.setText("Cancelling...");
			}
			transfer.cancel();
		}

		void close() {
			closed = true;
			if (updater != null) {
				updater.stop();
			}
			if (dialog != null) {
				dialog.dispose();
				dialog = null;
			}
		}
	}

	static String format(long bytes) {
		if (bytes < 10_000) {
			return bytes + " bytes";
		} else if (bytes < 10_000_000) {
			return (bytes / 1024) + " KB";
		}
		return (bytes / (1024 * 1024)) + " MB";
	}
}
