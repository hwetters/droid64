package droid64.d64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;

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
 * A folder on an FTP server, listed like a folder in an archive, so disk images and archives on the server can be opened.
 * Files are downloaded when they are opened. The server is reached with an URL like
 * <code>ftp://[user[:password]@]host[:port]/path</code>, and anonymously when no user is given.
 */
public class FtpListing extends ArchiveListing {

	private static final String SCHEME = "ftp://";
	private static final int DEFAULT_PORT = 21;
	private static final String ANONYMOUS = "anonymous";
	private static final int TIMEOUT_MS = 30_000;
	/** The connections, one for each server and user. */
	private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();
	/** Runs the work directly. */
	private static final Runner DIRECT = new Runner() {
		@Override
		public <T> T run(Transfer transfer, Work<T> work) throws CbmException {
			return work.call();
		}
	};
	private static final AtomicReference<Runner> RUNNER = new AtomicReference<>(DIRECT);

	private final Session session;
	/** The path of the folder on the server, starting and ending with /. */
	private final String path;
	private final List<DirEntry> entries;

	private FtpListing(Session session, String path, List<DirEntry> entries) {
		super(null, null);
		this.session = session;
		this.path = path;
		this.entries = entries;
	}

	/**
	 * @param text the text
	 * @return true when the text is an FTP URL
	 */
	public static boolean isFtpUrl(String text) {
		return text != null && text.trim().toLowerCase().startsWith(SCHEME);
	}

	/**
	 * Open the folder an FTP URL names. When it names a file, its folder is opened, see {@link #getFileName(String)}.
	 * @param url the URL, like ftp://ftp.zimmers.net/pub/cbm/
	 * @return the listing of the folder
	 * @throws CbmException when the URL is not valid, or the server could not be reached or listed
	 */
	public static FtpListing open(String url) throws CbmException {
		var target = Target.parse(url);
		var session = SESSIONS.computeIfAbsent(target.key(), k -> new Session(target.host, target.port, target.user, target.password));
		if (target.password != null) {
			// A password given again replaces the earlier one
			session.password = target.password;
		}
		return run(session, "Opening " + session.url(target.path), -1, () -> {
			if (session.isFolder(target.path)) {
				return session.list(toFolder(target.path));
			}
			return session.list(toFolder(parentOf(target.path)));
		});
	}

	/**
	 * @param url an FTP URL
	 * @return the name of the file it names, or null when it names a folder
	 * @throws CbmException when the URL is not valid, or the server could not be reached
	 */
	public static String getFileName(String url) throws CbmException {
		var target = Target.parse(url);
		var session = SESSIONS.get(target.key());
		if (session == null || run(session, "Opening " + session.url(target.path), -1, () -> session.isFolder(target.path))) {
			return null;
		}
		var p = stripSlash(target.path);
		return p.substring(p.lastIndexOf('/') + 1);
	}

	@Override
	public List<DirEntry> getEntries() {
		return entries;
	}

	@Override
	public ArchiveListing openFolder(DirEntry folderEntry) {
		var folder = path + folderEntry.getName() + '/';
		try {
			return run(session, "Listing " + session.url(folder), -1, () -> session.list(folder));
		} catch (CbmException e) {
			throw new IllegalStateException(e.getMessage(), e);
		}
	}

	/**
	 * @return the parent folder on the server, or null for the top folder
	 */
	@Override
	public ArchiveListing getParent() {
		if ("/".equals(path)) {
			return null;
		}
		var folder = toFolder(parentOf(path));
		try {
			return run(session, "Listing " + session.url(folder), -1, () -> session.list(folder));
		} catch (CbmException e) {
			throw new IllegalStateException(e.getMessage(), e);
		}
	}

	@Override
	public String getName() {
		var p = stripSlash(path);
		return p.isEmpty() ? session.host : p.substring(p.lastIndexOf('/') + 1);
	}

	/**
	 * @return the URL of the folder, without any password
	 */
	@Override
	public String getTitle() {
		return session.url(path);
	}

	@Override
	public String getLabel() {
		return "FTP " + session.host;
	}

	@Override
	public DirEntry getArchive() {
		var folder = new DirEntry(getTitle(), 1, true, 0, null);
		folder.setLongName(path);
		return folder;
	}

	@Override
	public byte[] getData(DirEntry entry) throws CbmException {
		checkHeapFor(entry);
		var file = path + entry.getName();
		return run(session, "Downloading " + entry.getName() + " from " + session.host, entry.getLength() > 0 ? entry.getLength() : -1,
				() -> session.retrieve(file));
	}

	/**
	 * Set what runs the work on FTP servers, like a GUI which shows the progress and lets the user cancel.
	 * @param newRunner the runner, or null to run the work directly
	 */
	public static void setRunner(Runner newRunner) {
		RUNNER.set(newRunner != null ? newRunner : DIRECT);
	}

	/**
	 * Run work on a session with the runner, and report a cancel as {@link CancelledException}.
	 */
	private static <T> T run(Session session, String description, long total, Work<T> work) throws CbmException {
		var transfer = new Transfer(description, total, session::abort);
		try {
			return RUNNER.get().run(transfer, () -> {
				if (transfer.isCancelled()) {
					throw new CancelledException(description + " was cancelled.");
				}
				session.transfer.set(transfer);
				try {
					return work.call();
				} finally {
					session.transfer.set(null);
				}
			});
		} catch (CbmException | RuntimeException e) {
			if (transfer.isCancelled()) {
				throw new CancelledException(description + " was cancelled.");
			}
			throw e;
		}
	}

	/** Work on an FTP server. */
	public interface Work<T> {
		/**
		 * @return the result
		 * @throws CbmException when the work failed
		 */
		T call() throws CbmException;
	}

	/** Runs work on FTP servers, see {@link FtpListing#setRunner(Runner)}. */
	public interface Runner {
		/**
		 * Run the work, and return when it is done.
		 * @param transfer the progress of the work, which can be cancelled
		 * @param work the work
		 * @return the result of the work
		 * @throws CbmException when the work failed or was cancelled
		 */
		<T> T run(Transfer transfer, Work<T> work) throws CbmException;
	}

	/** The progress of work on an FTP server. */
	public static final class Transfer {
		private final String description;
		private final long total;
		private final Runnable abort;
		private final AtomicLong done = new AtomicLong();
		private volatile boolean cancelled;

		Transfer(String description, long total, Runnable abort) {
			this.description = description;
			this.total = total;
			this.abort = abort;
		}

		/**
		 * @return what is done, like "Downloading game.d64 from ftp.zimmers.net"
		 */
		public String getDescription() {
			return description;
		}

		/**
		 * @return the number of bytes to transfer, or -1 when not known
		 */
		public long getTotal() {
			return total;
		}

		/**
		 * @return the number of bytes transferred so far
		 */
		public long getDone() {
			return done.get();
		}

		void add(long count) {
			done.addAndGet(count);
		}

		public boolean isCancelled() {
			return cancelled;
		}

		/**
		 * Cancel the work, by closing the connection. This also stops work on a server which doesn't respond. A
		 * download which has stalled ends when the data connection times out.
		 */
		public void cancel() {
			cancelled = true;
			abort.run();
		}
	}

	/** Work on an FTP server which was cancelled. */
	public static class CancelledException extends CbmException {
		private static final long serialVersionUID = 1L;

		public CancelledException(String message) {
			super(message);
		}
	}

	/**
	 * Close all connections to FTP servers.
	 */
	public static void closeAll() {
		SESSIONS.values().forEach(Session::close);
		SESSIONS.clear();
	}

	private static String toFolder(String path) {
		return stripSlash(path) + '/';
	}

	private static String stripSlash(String path) {
		var p = path;
		while (p.endsWith("/")) {
			p = p.substring(0, p.length() - 1);
		}
		return p;
	}

	private static String parentOf(String path) {
		var p = stripSlash(path);
		int slash = p.lastIndexOf('/');
		return slash <= 0 ? "/" : p.substring(0, slash);
	}

	/** An FTP URL taken apart. */
	private static final class Target {
		final String host;
		final int port;
		final String user;
		final String password;
		final String path;

		private Target(String host, int port, String user, String password, String path) {
			this.host = host;
			this.port = port;
			this.user = user;
			this.password = password;
			this.path = path;
		}

		static Target parse(String url) throws CbmException {
			if (!isFtpUrl(url)) {
				throw new CbmException("Not an FTP URL: " + url);
			}
			try {
				// Spaces are common in file names, and must be escaped in an URI
				var uri = new URI(url.trim().replace(" ", "%20"));
				if (uri.getHost() == null) {
					throw new CbmException("No host in the FTP URL: " + url);
				}
				String user = null;
				String password = null;
				if (uri.getRawUserInfo() != null) {
					var info = uri.getRawUserInfo();
					int colon = info.indexOf(':');
					user = decode(colon >= 0 ? info.substring(0, colon) : info);
					password = colon >= 0 ? decode(info.substring(colon + 1)) : null;
				}
				var path = uri.getPath() == null || uri.getPath().isEmpty() ? "/" : uri.getPath();
				return new Target(uri.getHost(), uri.getPort() > 0 ? uri.getPort() : DEFAULT_PORT,
						user == null || user.isEmpty() ? ANONYMOUS : user, password, path);
			} catch (URISyntaxException e) {
				throw new CbmException("Not a valid FTP URL: " + url + ". " + e.getMessage());
			}
		}

		String key() {
			return user + '@' + host + ':' + port;
		}

		private static String decode(String s) {
			return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
		}
	}

	/** A connection to an FTP server, opened again when it was closed. */
	private static final class Session {
		final String host;
		final int port;
		final String user;
		/** Only kept in memory. */
		volatile String password;
		/** The progress of the current work, or null. */
		final AtomicReference<Transfer> transfer = new AtomicReference<>();
		private final AtomicReference<FTPClient> client = new AtomicReference<>();

		Session(String host, int port, String user, String password) {
			this.host = host;
			this.port = port;
			this.user = user;
			this.password = password;
		}

		/**
		 * @return the URL of a path on the server, without the password
		 */
		String url(String path) {
			var sb = new StringBuilder(SCHEME);
			if (!ANONYMOUS.equals(user)) {
				sb.append(user).append('@');
			}
			sb.append(host);
			if (port != DEFAULT_PORT) {
				sb.append(':').append(port);
			}
			return sb.append(path).toString();
		}

		synchronized FtpListing list(String folder) throws CbmException {
			try {
				var files = listFolder(connected(), folder);
				var list = new ArrayList<DirEntry>();
				var parentEntry = new DirEntry(url(folder), 1, true, 0, null);
				var sorted = Arrays.stream(files).filter(Objects::nonNull)
						.filter(f -> !".".equals(f.getName()) && !"..".equals(f.getName()))
						// Folders first, then files, like the archive listings
						.sorted(Comparator.comparing((FTPFile f) -> !f.isDirectory()).thenComparing(FTPFile::getName, String.CASE_INSENSITIVE_ORDER))
						.toArray(FTPFile[]::new);
				int row = 1;
				for (var file : sorted) {
					// Links to folders are common on public servers. They are opened like folders.
					boolean folderLike = file.isDirectory() || (file.isSymbolicLink() && !hasExtension(file.getName()));
					list.add(new DirEntry(file.getName(), ++row, folderLike, folderLike ? 0 : file.getSize(), parentEntry));
				}
				return new FtpListing(this, folder, List.copyOf(list));
			} catch (IOException e) {
				close();
				throw new CbmException("Failed to list " + url(folder) + ": " + e.getMessage());
			}
		}

		/**
		 * List a folder with MLSD, which gives the types and sizes in a standard form. Servers without it get LIST,
		 * in the folder, as some servers list nothing for LIST with a path.
		 */
		private FTPFile[] listFolder(FTPClient ftp, String folder) throws IOException, CbmException {
			try {
				var files = ftp.mlistDir(folder);
				if (FTPReply.isPositiveCompletion(ftp.getReplyCode())) {
					return files;
				}
			} catch (IOException e) {
				if (!ftp.isConnected()) {
					throw e;
				}
				// Not supported: LIST below
			}
			var files = ftp.listFiles(folder);
			if (files.length == 0 && ftp.changeWorkingDirectory(folder)) {
				files = ftp.listFiles();
			}
			checkReply("list " + folder);
			return files;
		}

		synchronized boolean isFolder(String path) throws CbmException {
			if ("/".equals(path) || path.endsWith("/")) {
				return true;
			}
			try {
				var ftp = connected();
				var current = ftp.printWorkingDirectory();
				boolean folder = ftp.changeWorkingDirectory(path);
				if (folder && current != null) {
					ftp.changeWorkingDirectory(current);
				}
				return folder;
			} catch (IOException e) {
				close();
				throw new CbmException("Failed to reach " + url(path) + ": " + e.getMessage());
			}
		}

		synchronized byte[] retrieve(String path) throws CbmException {
			try {
				// Counts the bytes, for the progress
				var out = new ByteArrayOutputStream() {
					@Override
					public synchronized void write(byte[] b, int off, int len) {
						super.write(b, off, len);
						count(len);
					}

					@Override
					public synchronized void write(int b) {
						super.write(b);
						count(1);
					}

					private void count(int len) {
						var t = transfer.get();
						if (t != null) {
							t.add(len);
						}
					}
				};
				var ftp = connected();
				if (!ftp.retrieveFile(path, out)) {
					throw new CbmException("Failed to download " + url(path) + ": " + ftp.getReplyString().trim());
				}
				return out.toByteArray();
			} catch (IOException e) {
				close();
				throw new CbmException("Failed to download " + url(path) + ": " + e.getMessage());
			}
		}

		private FTPClient connected() throws IOException, CbmException {
			var current = client.get();
			if (current != null && current.isConnected()) {
				try {
					if (current.sendNoOp()) {
						return current;
					}
				} catch (IOException e) {
					// Closed by the server after being idle: connect again
				}
				close();
			}
			var ftp = new FTPClient();
			ftp.setConnectTimeout(TIMEOUT_MS);
			ftp.setDefaultTimeout(TIMEOUT_MS);
			// A cancel closes the control connection only, so a stalled download must end by itself
			ftp.setDataTimeout(java.time.Duration.ofMillis(TIMEOUT_MS));
			ftp.setControlEncoding(StandardCharsets.UTF_8.name());
			// Known before connecting, so a cancel can close it while waiting for the server
			client.set(ftp);
			try {
				ftp.connect(host, port);
			} catch (IOException e) {
				client.set(null);
				throw e;
			}
			ftp.setSoTimeout(TIMEOUT_MS);
			if (!FTPReply.isPositiveCompletion(ftp.getReplyCode())) {
				close();
				throw new CbmException("The FTP server " + host + " refused the connection.");
			}
			String loginPassword;
			if (password != null) {
				loginPassword = password;
			} else if (ANONYMOUS.equals(user)) {
				// An anonymous login gives an email address as the password, by custom
				loginPassword = "droid64@";
			} else {
				loginPassword = "";
			}
			if (!ftp.login(user, loginPassword)) {
				close();
				throw new CbmException("Failed to log in to " + host + " as " + user + '.');
			}
			// Behind firewalls and NAT, only passive mode works
			ftp.enterLocalPassiveMode();
			ftp.setFileType(FTP.BINARY_FILE_TYPE);
			return ftp;
		}

		private void checkReply(String action) throws CbmException {
			var ftp = client.get();
			if (ftp == null) {
				throw new CbmException("Failed to " + action + " on " + host + ": the connection was closed.");
			}
			if (!FTPReply.isPositiveCompletion(ftp.getReplyCode())) {
				throw new CbmException("Failed to " + action + " on " + host + ": " + ftp.getReplyString().trim());
			}
		}

		/**
		 * Close the connection from another thread, while work is waiting for the server. The work then fails.
		 */
		void abort() {
			var c = client.get();
			if (c != null) {
				try {
					c.disconnect();
				} catch (IOException e) {
					// Closed anyway
				}
			}
		}

		synchronized void close() {
			var ftp = client.getAndSet(null);
			if (ftp != null) {
				try {
					if (ftp.isConnected()) {
						ftp.logout();
						ftp.disconnect();
					}
				} catch (IOException e) {
					// Closing anyway
				}
			}
		}

		private static boolean hasExtension(String name) {
			int dot = name.lastIndexOf('.');
			return dot > 0 && dot < name.length() - 1;
		}
	}
}
