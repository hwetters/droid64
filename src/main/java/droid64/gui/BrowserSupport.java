package droid64.gui;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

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
 * Support for running DroiD64 in a web browser with CheerpJ, where the page sets the system property droid64.browser.
 * The browser keeps /files between visits. The page puts an uploaded file in /str, which Java can only read and which
 * has no folders, and calls {@link #importUpload(String)} to copy it to /files.<br>
 * The page calls it in CheerpJ's library mode, which shares the file system with the running application but not its
 * objects. So the application finds new files itself: {@link #start(MainPanel)} reloads the panels when the folders
 * they list change.
 */
public final class BrowserSupport {

	/** True when running in a web browser. */
	public static final boolean IN_BROWSER = Boolean.getBoolean("droid64.browser");
	/** Where the page puts uploaded files: CheerpJ's /str, or the system property droid64.browser.incoming. */
	static final File INCOMING = new File(System.getProperty("droid64.browser.incoming", "/str"));
	/** The writable folder which the browser keeps: CheerpJ's /files, or the system property droid64.browser.files. */
	static final File FILES = new File(System.getProperty("droid64.browser.files", "/files"));

	/** Where files to run in the emulator are written, hidden in the listing. */
	static final File RUN_FOLDER = new File(FILES, ".droid64-run");
	/** The command the page handles by starting the emulator in the browser: its arguments are the system and the file. */
	public static final String EMULATOR_COMMAND = "droid64-emulator";
	/** The command the page handles by copying the text in the file which is its argument to the clipboard. */
	public static final String CLIPBOARD_COMMAND = "droid64-clipboard";
	/** Where text to copy to the clipboard is written, hidden in the listing. */
	static final File CLIPBOARD_FILE = new File(FILES, ".droid64-clipboard.txt");
	/** The VICE programs which the browser's emulator can stand in for, and the systems it emulates for them. */
	private static final Map<String, String> EMULATOR_SYSTEMS = Map.of(
			"x64", "c64", "x64sc", "c64", "x128", "c128", "xvic", "vic20", "xpet", "pet", "xplus4", "plus4");

	/** When the application started, as close as this class can tell. */
	private static final long STARTED = System.currentTimeMillis();
	/** The names of the temporary copies Java makes of fonts. */
	private static final String FONT_FILE_PREFIX = "+~JF";

	/** How often the folders listed in the panels are checked for changes. */
	private static final int CHECK_INTERVAL_MS = 2000;

	private static MainPanel mainPanel;
	/** The contents of the folder each panel listed at the last check. */
	private static final Map<DiskPanel, String> listed = new HashMap<>();

	private BrowserSupport() {
	}

	/**
	 * @param panel the main panel, which is refreshed when files are uploaded
	 */
	static void setMainPanel(MainPanel panel) {
		mainPanel = panel;
	}

	/**
	 * Start reloading the panels when the folders they list change, like when files are uploaded.
	 * @param panel the main panel
	 */
	public static void start(MainPanel panel) {
		setMainPanel(panel);
		deleteRunFiles();
		if (deleteOldFontFiles(FILES, STARTED) > 0) {
			// The panels were filled before the files were deleted
			SwingUtilities.invokeLater(() -> {
				listed.clear();
				checkFolders();
				for (var diskPanel : new DiskPanel[] { panel.getLeftDiskPanel(), panel.getRightDiskPanel() }) {
					if (diskPanel != null && !diskPanel.isImageLoaded() && !diskPanel.hasArchiveLoaded() && FILES.equals(diskPanel.getCurrentImagePath())) {
						diskPanel.loadLocalDirectory(FILES, null);
					}
				}
			});
		}
		var timer = new Timer(CHECK_INTERVAL_MS, e -> checkFolders());
		timer.setRepeats(true);
		timer.start();
	}

	/**
	 * Delete the temporary copies of fonts left from earlier visits. CheerpJ puts temporary files in /files, which the
	 * browser keeps, and a page is closed without Java deleting them.
	 * @param folder the folder with the temporary files
	 * @param started when this visit started, as the copies made since are in use
	 * @return the number of files deleted
	 */
	static int deleteOldFontFiles(File folder, long started) {
		var old = folder.listFiles(f -> f.isFile() && f.getName().startsWith(FONT_FILE_PREFIX) && f.getName().endsWith(".tmp")
				&& f.lastModified() < started);
		int count = 0;
		for (var file : old != null ? old : new File[0]) {
			try {
				Files.delete(file.toPath());
				count++;
			} catch (IOException e) {
				// Still in use, or already deleted by another page: tried again on the next visit
			}
		}
		return count;
	}

	private static void checkFolders() {
		for (var panel : new DiskPanel[] { mainPanel.getLeftDiskPanel(), mainPanel.getRightDiskPanel() }) {
			if (panel == null || panel.isImageLoaded() || panel.hasArchiveLoaded() || panel.getCurrentImagePath() == null) {
				listed.remove(panel);
				continue;
			}
			var folder = panel.getCurrentImagePath();
			var contents = describe(folder);
			var previous = listed.put(panel, folder.getPath() + '\n' + contents);
			if (previous != null && previous.startsWith(folder.getPath() + '\n') && !previous.equals(folder.getPath() + '\n' + contents)) {
				panel.loadLocalDirectory(folder, null);
			}
		}
	}

	/**
	 * @return the names, sizes and times of the files in the folder
	 */
	static String describe(File folder) {
		var files = folder.listFiles();
		if (files == null) {
			return "";
		}
		return Arrays.stream(files).map(f -> f.getName() + '/' + f.length() + '/' + f.lastModified()).sorted()
				.collect(Collectors.joining("\n"));
	}

	/**
	 * Copy a file the page has uploaded to /files, replacing a file with the same name,
	 * and show it in the panels which list /files.
	 * @param name the name of the file in /str
	 * @return true when the file was copied
	 */
	public static boolean importUpload(String name) {
		// Only a plain file name, so an upload can't be read or written outside the folders
		if (name == null || name.isEmpty() || name.contains("/") || name.contains(File.separator) || ".".equals(name) || "..".equals(name)) {
			return false;
		}
		return importFile(new File(INCOMING, name), FILES);
	}

	static boolean importFile(File file, File to) {
		try {
			Files.copy(file.toPath(), new File(to, file.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
			log("Uploaded " + file.getName() + " to " + to);
			return true;
		} catch (IOException e) {
			log("Failed to upload " + file.getName() + ": " + e.getMessage());
			return false;
		}
	}

	/**
	 * @param command the command of an external program, like x64 or /usr/bin/x128
	 * @return the system the browser's emulator runs for the command, like c64, or null when it is not an emulator
	 */
	public static String getEmulatorSystem(String command) {
		if (command == null) {
			return null;
		}
		var name = new File(command.trim()).getName().toLowerCase().replaceAll("\\.exe$", "");
		return EMULATOR_SYSTEMS.get(name);
	}

	/**
	 * Get a new file for running in the emulator. Files from earlier runs are deleted.
	 * @param name the name, which is made safe for a file name
	 * @param extension the extension, like .prg, which also tells the emulator what the file is
	 * @return the file
	 * @throws IOException when the folder could not be created
	 */
	public static File newRunFile(String name, String extension) throws IOException {
		deleteRunFiles();
		Files.createDirectories(RUN_FOLDER.toPath());
		var safe = name != null ? name.trim().replaceAll("[^A-Za-z0-9._-]+", "_") : "";
		return new File(RUN_FOLDER, (safe.isEmpty() ? "program" : safe) + extension);
	}

	/**
	 * Copy a file to run in the emulator, with a name the page can handle. CheerpJ can't hand files with names like
	 * "Game (Disk 1).d64" to the page.
	 * @param file the disk image or program file
	 * @return the copy
	 * @throws IOException when the file could not be copied
	 */
	public static File copyToRunFile(File file) throws IOException {
		var name = file.getName();
		int dot = name.lastIndexOf('.');
		var base = dot > 0 ? name.substring(0, dot) : name;
		var extension = dot > 0 ? name.substring(dot).toLowerCase().replaceAll("[^a-z0-9.]", "") : "";
		var copy = newRunFile(base, extension);
		Files.copy(file.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
		return copy;
	}

	private static void deleteRunFiles() {
		var old = RUN_FOLDER.listFiles();
		for (var file : old != null ? old : new File[0]) {
			try {
				Files.delete(file.toPath());
			} catch (IOException e) {
				log("Failed to delete " + file + ": " + e);
			}
		}
	}

	/**
	 * Ask the page to start a file in the browser's emulator. The page handles the command, through CheerpJ.
	 * @param system the system to emulate, see {@link #getEmulatorSystem(String)}
	 * @param file the disk image or program file
	 */
	public static void startEmulator(String system, File file) {
		log("Starting " + file.getName() + " in the " + system.toUpperCase() + " emulator in the browser.");
		var thread = new Thread(() -> {
			try {
				// Nothing to wait for: the emulator runs in the page
				new ProcessBuilder(EMULATOR_COMMAND, system, file.getPath()).start();
			} catch (IOException e) {
				log("Failed to start the emulator: " + e.getMessage());
			}
		}, "emulator");
		thread.setDaemon(true);
		thread.start();
	}

	/**
	 * Copy text to the clipboard of the browser, and so of the computer. Java's clipboard in CheerpJ only works within
	 * DroiD64, so the page copies the text.
	 * @param text the text
	 */
	public static void copyToClipboard(String text) {
		// Also on Java's clipboard, for pasting within DroiD64
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
		var thread = new Thread(() -> {
			try {
				Files.write(CLIPBOARD_FILE.toPath(), text.getBytes(StandardCharsets.UTF_8));
				new ProcessBuilder(CLIPBOARD_COMMAND, CLIPBOARD_FILE.getPath()).start();
			} catch (IOException e) {
				log("Failed to copy to the clipboard: " + e.getMessage());
			}
		}, "clipboard");
		thread.setDaemon(true);
		thread.start();
	}

	private static void log(String message) {
		if (mainPanel != null) {
			SwingUtilities.invokeLater(() -> mainPanel.appendConsole(message));
		}
	}
}
