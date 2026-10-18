package droid64.d64;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockftpserver.fake.FakeFtpServer;
import org.mockftpserver.fake.UserAccount;
import org.mockftpserver.fake.filesystem.DirectoryEntry;
import org.mockftpserver.fake.filesystem.FileEntry;
import org.mockftpserver.fake.filesystem.UnixFakeFileSystem;

import droid64.gui.StringOutputStream;

public class FtpListingTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private FakeFtpServer server;
	private String base;
	private byte[] image;

	@Before
	public void start() throws Exception {
		image = newImage();
		var fs = new UnixFakeFileSystem();
		fs.add(new DirectoryEntry("/pub/games"));
		fs.add(new DirectoryEntry("/pub/games/more"));
		var d64 = new FileEntry("/pub/games/test disk.d64");
		d64.setContents(image);
		fs.add(d64);
		var gz = new FileEntry("/pub/games/packed.d64.gz");
		gz.setContents(gzip(image));
		fs.add(gz);
		var readme = new FileEntry("/pub/games/README.txt");
		readme.setContents("hello");
		fs.add(readme);
		fs.add(new DirectoryEntry("/home/johndoe"));
		server = new FakeFtpServer();
		server.setServerControlPort(0);
		server.setFileSystem(fs);
		server.addUserAccount(new UserAccount("anonymous", "droid64@", "/"));
		var account = new UserAccount("johndoe", "secret pw", "/home/johndoe");
		server.addUserAccount(account);
		server.start();
		base = "ftp://localhost:" + server.getServerControlPort();
	}

	@After
	public void stop() {
		FtpListing.setRunner(null);
		FtpListing.closeAll();
		server.stop();
	}

	@Test
	public void testListFolder() throws Exception {
		var listing = FtpListing.open(base + "/pub/games/");
		Assert.assertEquals("title", base + "/pub/games/", listing.getTitle());
		Assert.assertEquals("name", "games", listing.getName());
		Assert.assertEquals("label", "FTP localhost", listing.getLabel());
		Assert.assertEquals("folders first", "more,packed.d64.gz,README.txt,test disk.d64",
				listing.getEntries().stream().map(DirEntry::getName).collect(Collectors.joining(",")));
		var more = listing.getEntries().get(0);
		Assert.assertTrue("folder", ArchiveListing.isFolder(more));
		var d64 = listing.getEntries().get(3);
		Assert.assertFalse("file", ArchiveListing.isFolder(d64));
		Assert.assertTrue("image", d64.isImageFile());
		Assert.assertEquals("size", image.length, d64.getBlocks());
	}

	@Test
	public void testNavigate() throws Exception {
		var games = FtpListing.open(base + "/pub/games");
		var more = games.openFolder(games.getEntries().get(0));
		Assert.assertEquals("folder", base + "/pub/games/more/", more.getTitle());
		Assert.assertEquals("parent", base + "/pub/games/", more.getParent().getTitle());
		var root = FtpListing.open(base);
		Assert.assertEquals("root", base + "/", root.getTitle());
		Assert.assertNull("no parent above the root", root.getParent());
	}

	@Test
	public void testOpenFileUrl() throws Exception {
		var url = base + "/pub/games/test disk.d64";
		var listing = FtpListing.open(url);
		Assert.assertEquals("its folder", base + "/pub/games/", listing.getTitle());
		Assert.assertEquals("the file", "test disk.d64", FtpListing.getFileName(url));
		Assert.assertNull("a folder", FtpListing.getFileName(base + "/pub/games"));
	}

	@Test
	public void testDownloadImages() throws Exception {
		var listing = FtpListing.open(base + "/pub/games/");
		var d64 = listing.getEntries().get(3);
		Assert.assertArrayEquals("data", image, listing.getData(d64));
		var gz = listing.getEntries().get(1);
		var opened = DiskImage.getDiskImage(new File(gz.getName()), listing.getData(gz), new StringOutputStream());
		opened.readBAM();
		opened.readDirectory();
		Assert.assertTrue("compressed", opened.isCompressed());
		Assert.assertEquals("file in the image", "HELLO", opened.getCbmFile(0).getName());
	}

	@Test
	public void testLoginWithoutShowingPassword() throws Exception {
		var host = base.substring("ftp://".length());
		var listing = FtpListing.open("ftp://johndoe:secret%20pw@" + host + "/home/johndoe/");
		Assert.assertEquals("user but no password", "ftp://johndoe@" + host + "/home/johndoe/", listing.getTitle());
		// The password is remembered for the session
		Assert.assertEquals("again", "ftp://johndoe@" + host + "/home/johndoe/", FtpListing.open("ftp://johndoe@" + host + "/home/johndoe").getTitle());
	}

	@Test(expected = CbmException.class)
	public void testWrongPassword() throws Exception {
		FtpListing.open("ftp://johndoe:wrong@" + base.substring("ftp://".length()) + "/home/johndoe/");
	}

	@Test
	public void testIsFtpUrl() {
		Assert.assertTrue(FtpListing.isFtpUrl("ftp://ftp.zimmers.net/pub/cbm/"));
		Assert.assertTrue(FtpListing.isFtpUrl(" FTP://host"));
		Assert.assertFalse(FtpListing.isFtpUrl("/home/johndoe"));
		Assert.assertFalse(FtpListing.isFtpUrl(null));
	}

	@Test(expected = CbmException.class)
	public void testNoHost() throws Exception {
		FtpListing.open("ftp:///pub");
	}

	@Test
	public void testDownloadProgress() throws Exception {
		var transfers = new java.util.ArrayList<FtpListing.Transfer>();
		FtpListing.setRunner(new FtpListing.Runner() {
			@Override
			public <T> T run(FtpListing.Transfer transfer, FtpListing.Work<T> work) throws CbmException {
				transfers.add(transfer);
				return work.call();
			}
		});
		var listing = FtpListing.open(base + "/pub/games/");
		Assert.assertEquals("listing", "Opening " + base + "/pub/games/", transfers.get(0).getDescription());
		Assert.assertEquals("size unknown", -1, transfers.get(0).getTotal());
		listing.getData(listing.getEntries().get(3));
		var download = transfers.get(1);
		Assert.assertEquals("download", "Downloading test disk.d64 from localhost", download.getDescription());
		Assert.assertEquals("size", image.length, download.getTotal());
		Assert.assertEquals("all bytes counted", image.length, download.getDone());
	}

	@Test
	public void testCancelBeforeStart() throws Exception {
		var listing = FtpListing.open(base + "/pub/games/");
		FtpListing.setRunner(new FtpListing.Runner() {
			@Override
			public <T> T run(FtpListing.Transfer transfer, FtpListing.Work<T> work) throws CbmException {
				transfer.cancel();
				return work.call();
			}
		});
		try {
			listing.getData(listing.getEntries().get(3));
			Assert.fail("cancelled");
		} catch (FtpListing.CancelledException e) {
			Assert.assertEquals("Downloading test disk.d64 from localhost was cancelled.", e.getMessage());
		}
		FtpListing.setRunner(null);
		Assert.assertArrayEquals("works again", image, listing.getData(listing.getEntries().get(3)));
	}

	@Test(timeout = 10_000)
	public void testCancelWhileServerDoesNotRespond() throws Exception {
		// Accepts connections, but never sends the greeting
		try (var silent = new java.net.ServerSocket(0)) {
			var accepted = new AtomicReference<java.net.Socket>();
			var connected = new CountDownLatch(1);
			var acceptor = new Thread(() -> {
				try {
					accepted.set(silent.accept());
					connected.countDown();
				} catch (java.io.IOException e) {
					// closed
				}
			});
			acceptor.start();
			FtpListing.setRunner(new FtpListing.Runner() {
				@Override
				public <T> T run(FtpListing.Transfer transfer, FtpListing.Work<T> work) throws CbmException {
					// Cancels when the client is connected and waits for the greeting
					var canceller = new Thread(() -> {
						try {
							if (connected.await(5, TimeUnit.SECONDS)) {
								transfer.cancel();
							}
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
					});
					canceller.start();
					return work.call();
				}
			});
			long start = System.currentTimeMillis();
			var url = "ftp://localhost:" + silent.getLocalPort() + "/pub/";
			Assert.assertThrows("cancelled", FtpListing.CancelledException.class, () -> FtpListing.open(url));
			Assert.assertTrue("stopped soon after the cancel, not at the timeout", System.currentTimeMillis() - start < 5000);
			if (accepted.get() != null) {
				accepted.get().close();
			}
		}
	}

	private byte[] newImage() throws Exception {
		var file = new File(tmp.getRoot(), "ftp.d64");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "FTP", "01"));
		var d64 = DiskImage.getDiskImage(file, console);
		d64.readBAM();
		d64.readDirectory();
		var cbmFile = new CbmFile();
		cbmFile.setName("HELLO");
		cbmFile.setNameAsBytes("HELLO".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue(d64.saveFile(cbmFile, false, new byte[] { 1, 8, 0x60 }));
		Assert.assertTrue(d64.save());
		return java.nio.file.Files.readAllBytes(file.toPath());
	}

	private static byte[] gzip(byte[] data) throws Exception {
		var out = new ByteArrayOutputStream();
		try (var gz = new GZIPOutputStream(out)) {
			gz.write(data);
		}
		return out.toByteArray();
	}
}
