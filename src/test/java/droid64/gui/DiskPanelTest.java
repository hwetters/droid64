package droid64.gui;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.swing.JFrame;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.CbmFile;
import droid64.d64.DirEntry;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FileType;
import droid64.d64.HardDiskPartition;
import droid64.d64.Utility;
import droid64.d64.ValidationError;

public class DiskPanelTest {

	private static final String TEST_SETTINGS_FILE="test.config";
	private MainPanel mainPanel;

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();
	private Boolean useDatabase;

	/** No database in the tests. test.config has one, and tests which load it leave it on for the others. */
	@Before
	public void noDatabase() {
		useDatabase = Setting.USE_DB.getBoolean();
		Setting.USE_DB.set(Boolean.FALSE);
	}

	@After
	public void restoreDatabase() {
		Setting.USE_DB.set(useDatabase);
	}

	@Test
	public void testOpenPath() throws Exception {
		// pack.zip with demos/1990/test.d64, holding HELLO, and more.zip with other.d64
		var d64 = newImage(new File(tmp.getRoot(), "test.d64"));
		var more = new File(tmp.getRoot(), "more.zip");
		zip(more, "other.d64", d64);
		var pack = new File(tmp.getRoot(), "pack.zip");
		// b.d64 before a.d64 in the archive, but after it in the sorted rows
		var empty = new File(tmp.getRoot(), "empty.d64");
		Assert.assertTrue(DiskImageType.D64.getInstance(new StringOutputStream()).saveNewImage(empty, "EMPTY", "01"));
		try (var zip = new ZipOutputStream(new java.io.FileOutputStream(pack))) {
			add(zip, "demos/1990/test.d64", d64);
			add(zip, "more.zip", more);
			add(zip, "pick/b.d64", d64);
			add(zip, "pick/a.d64", empty);
		}
		var diskPanel = createDiskPanel();

		diskPanel.openPath(tmp.getRoot().getPath());
		Assert.assertFalse("a folder", diskPanel.hasArchiveLoaded() || diskPanel.isImageLoaded());

		diskPanel.openPath(pack.getPath() + "/demos");
		Assert.assertTrue("a folder in the archive", diskPanel.hasArchiveLoaded());
		Assert.assertEquals("the folder", pack.getAbsolutePath() + "/demos", diskPanel.getCurrentPath());
		Assert.assertEquals("its entries", "1990", names(diskPanel));

		diskPanel.openPath(pack.getPath() + "/demos/1990/test.d64");
		Assert.assertTrue("an image in the archive", diskPanel.isImageLoaded());
		Assert.assertEquals("its files", "HELLO", names(diskPanel));
		// What a bookmark stores, which opens the image again
		Assert.assertEquals("the image", pack.getAbsolutePath() + "/demos/1990/test.d64", diskPanel.getCurrentPath());

		diskPanel.openPath(pack.getPath() + "/more.zip/other.d64");
		Assert.assertTrue("an image in an archive in the archive", diskPanel.isImageLoaded());
		Assert.assertEquals("its files", "HELLO", names(diskPanel));

		diskPanel.openPath(pack.getPath() + "/pick/b.d64");
		Assert.assertEquals("the entry with the name, not with its number", "HELLO", names(diskPanel));

		diskPanel.openPath(pack.getPath() + "/demos/missing.d64");
		Assert.assertTrue("as far as the path is found", diskPanel.hasArchiveLoaded());
		Assert.assertEquals("the folder", pack.getAbsolutePath() + "/demos", diskPanel.getCurrentPath());
	}

	@Test
	public void testCopyFromArchive() throws Exception {
		var d64 = newImage(new File(tmp.getRoot(), "test.d64"));
		var readme = tmp.newFile("readme.txt");
		java.nio.file.Files.write(readme.toPath(), "Hello".getBytes());
		var pack = new File(tmp.getRoot(), "pack.zip");
		try (var zip = new ZipOutputStream(new java.io.FileOutputStream(pack))) {
			add(zip, "demos/test.d64", d64);
			add(zip, "demos/readme.txt", readme);
		}
		var out = tmp.newFolder("out");
		var left = createDiskPanel();
		var right = mainPanel.getRightDiskPanel();
		left.openPath(pack.getPath() + "/demos");

		// To a folder on the file system
		left.setSelectedRow(left.getRow("test.d64"));
		right.openPath(out.getPath());
		left.copyFile();
		Assert.assertArrayEquals("copied to the folder", java.nio.file.Files.readAllBytes(d64.toPath()),
				java.nio.file.Files.readAllBytes(new File(out, "test.d64").toPath()));

		// Into a disk image
		var target = newImage(new File(out, "target.d64"));
		right.openPath(target.getPath());
		left.setSelectedRow(left.getRow("readme.txt"));
		left.copyFile();
		Assert.assertEquals("copied into the image", "HELLO,README.TXT", names(right).toUpperCase());

		// A whole disk image doesn't fit in one: the copy stops, and the image is not changed
		left.setSelectedRow(left.getRow("test.d64"));
		left.copyFile();
		Assert.assertEquals("not copied", "HELLO,README.TXT", names(right).toUpperCase());
	}

	@Test
	public void testCopyFromImageAndFolder() throws Exception {
		var source = newImage(new File(tmp.getRoot(), "source.d64"));
		var out = tmp.newFolder("out");
		var target = new File(out, "target.d64");
		Assert.assertTrue(DiskImageType.D64.getInstance(new StringOutputStream()).saveNewImage(target, "TARGET", "01"));
		var left = createDiskPanel();
		var right = mainPanel.getRightDiskPanel();

		// From an image to a folder: the program with its load address
		left.openPath(source.getPath());
		left.setSelectedRow(left.getRow("HELLO"));
		right.openPath(out.getPath());
		left.copyFile();
		Assert.assertArrayEquals("copied to the folder", new byte[] { 1, 8, 0x60 },
				java.nio.file.Files.readAllBytes(new File(out, "hello.prg").toPath()));

		// From an image into an image
		right.openPath(target.getPath());
		left.setSelectedRow(left.getRow("HELLO"));
		left.copyFile();
		Assert.assertEquals("copied into the image", "HELLO", names(right));

		// From a folder into an image, which asks whether to overwrite HELLO: .prg is the file type, not a part of
		// the name
		left.openPath(out.getPath());
		left.setSelectedRow(left.getRow("hello.prg"));
		right.openPath(target.getPath());
		try (var dialogs = new DialogDriver()) {
			dialogs.then(DialogDriver.press(OverwriteQuestion.OVERWRITE));
			left.copyFile();
			Assert.assertEquals("asked", 1, dialogs.titles().size());
		}
		Assert.assertEquals("copied from the folder over the file", "HELLO", names(right));
	}

	private static String names(DiskPanel diskPanel) {
		return diskPanel.getDirEntries().map(DirEntry::getName).filter(n -> !"..".equals(n)).collect(Collectors.joining(","));
	}

	private static File newImage(File file) throws Exception {
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "TEST", "01"));
		var image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		var cbmFile = new CbmFile();
		cbmFile.setName("HELLO");
		cbmFile.setNameAsBytes("HELLO".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue(image.saveFile(cbmFile, false, new byte[] { 1, 8, 0x60 }));
		Assert.assertTrue(image.save());
		return file;
	}

	private static void zip(File zipFile, String name, File content) throws IOException {
		try (var zip = new ZipOutputStream(new java.io.FileOutputStream(zipFile))) {
			add(zip, name, content);
		}
	}

	private static void add(ZipOutputStream zip, String name, File content) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(java.nio.file.Files.readAllBytes(content.toPath()));
		zip.closeEntry();
	}

	@Test
	public void test() {
		DiskPanel diskPanel = createDiskPanel();

		diskPanel.basicViewFile();
		diskPanel.calcMd5Checksum();
		diskPanel.copyFile();
		diskPanel.deleteFile();
		diskPanel.doExternalProgram(new ExternalProgram(null,null,null,null, false));
		diskPanel.getCurrentImagePath();
		diskPanel.hexViewFile();
		diskPanel.imageViewFile();
		diskPanel.loadLocalDirectory(new File(""), null);
		diskPanel.moveFile(true);
		diskPanel.moveFile(false);
		diskPanel.openDiskImage(null, true);
		diskPanel.reloadDiskImage(true);
		diskPanel.renameDisk();
		diskPanel.renameFile();
		diskPanel.setActive(true);
		diskPanel.setDirectory(new File("."));
		diskPanel.setOtherDiskPanelObject(mainPanel.getRightDiskPanel());
		diskPanel.setRowHeight(10);
		diskPanel.setTableColors();
		diskPanel.showFile();
		diskPanel.sortFiles();
		diskPanel.unloadDisk();
		diskPanel.validateDisk();

		diskPanel.loadLocalDirectory(new File("NoSuchfile"), null);

		Assert.assertTrue("isActive", diskPanel.isActive());
		Assert.assertFalse("isImageLoaded", diskPanel.isImageLoaded());
		Assert.assertFalse("writableImageLoaded", diskPanel.isWritableImageLoaded());

		diskPanel.setActive(false);
		Assert.assertFalse("isActive", diskPanel.isActive());
		diskPanel.repairValidationErrors(new ArrayList<ValidationError.Error>());
	}

	@Test
	public void testCreate() throws Exception {

		String settingsFile = null;
		try {
			settingsFile = Paths.get(getClass().getResource(TEST_SETTINGS_FILE).toURI()).toString();
		} catch (URISyntaxException e) {
			Assert.fail(e.getMessage());
		}
		var sf = new File(settingsFile);
		Assert.assertTrue("Settings file missing", sf.exists());

		Setting.load(sf);
		DiskPanel diskPanel = createDiskPanel();

		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d64.gz"), DiskImageType.D64, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d67.gz"), DiskImageType.D67, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d71.gz"), DiskImageType.D71, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d80.gz"), DiskImageType.D80, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d81.gz"), DiskImageType.D81, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d82.gz"), DiskImageType.D82, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d88.gz"), DiskImageType.D88, true), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".t64.gz"), DiskImageType.T64, true), diskPanel);

		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d64.gz"), DiskImageType.D64, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d67.gz"), DiskImageType.D67, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d71.gz"), DiskImageType.D71, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d80.gz"), DiskImageType.D80, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d81.gz"), DiskImageType.D81, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d82.gz"), DiskImageType.D82, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".d88.gz"), DiskImageType.D88, false), diskPanel);
		createImageTest(getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".t64.gz"), DiskImageType.T64, false), diskPanel);

		// An Amiga hard disk, whose files are written in a partition
		var hardDisk = getRenameResult(File.createTempFile("UnitTest_diskPanelTest", ".hdf"), DiskImageType.RDSK, false);
		hardDisk.setDiskID("FFS");
		hardDisk.setPartitions(HardDiskPartition.parse("DH0:1, DH1:1", 1, "System"));
		Assert.assertTrue(diskPanel.createNewDisk(hardDisk, new File(hardDisk.getFileName())));
		Assert.assertEquals(DiskImageType.RDSK, DiskImage.getDiskImage(new File(hardDisk.getFileName()), new StringOutputStream()).getImageFormat());
		Assert.assertEquals((1 + 8) * 256 * 1024L, new File(hardDisk.getFileName()).length());
		hardDisk.setPartitions(java.util.Arrays.asList(HardDiskPartition.of("DH0", 1, 1, ""), HardDiskPartition.of("dh0", 1, 1, "")));
		Assert.assertFalse("not valid partitions", diskPanel.createNewDisk(hardDisk, new File(hardDisk.getFileName() + "2")));
	}

	@Test
	public void testZip() throws Exception {
		var file = File.createTempFile("UnitTest_DiskPanelZip", ".zip");
		file.deleteOnExit();
		Utility.createNewZipFile(file, "test", getData(64));

		DiskPanel diskPanel = createDiskPanel();
		diskPanel.openDiskImage(file, true);
		diskPanel.loadLocalDirectory(file, null);
	}

	private void createImageTest(RenameResult result, DiskPanel diskPanel) {
		diskPanel.createNewDisk(result, new File(result.getFileName()));
		diskPanel.openDiskImage(new File(result.getFileName()), true);
		Assert.assertTrue("Image was not loaded: ", diskPanel.isImageLoaded());
		diskPanel.newFile(getNewFile("TEST"));
		Assert.assertEquals("validate failed "+diskPanel.getDiskImageType(), Integer.valueOf(0), diskPanel.validateDisk());
		diskPanel.isWritableImageLoaded();
		diskPanel.sortFiles();
	}

	private DiskPanel createDiskPanel() {
		var frame = new JFrame();
		frame.setVisible(false);
		mainPanel = new MainPanel(frame);
		mainPanel.setButtonState();
		mainPanel.setPluginButtonLabel(1, "ONE");
		Assert.assertFalse("", GuiHelper.getLookAndFeels().isEmpty());
		var diskPanel = mainPanel.getLeftDiskPanel();
		diskPanel.setVisible(false);
		return diskPanel;
	}

	private RenameResult getNewFile(String name) {
		var result = new RenameResult();
		result.setFileName(name);
		result.setFileType(FileType.PRG);
		return result;
	}

	private RenameResult getRenameResult(File file, DiskImageType imageType, boolean compressed) {
		file.deleteOnExit();
		var result = new RenameResult();
		result.setCompressedDisk(compressed);
		result.setCpmDisk(false);
		result.setDiskID("t12");
		result.setDiskName("test_"+imageType.id);
		result.setFileName(file.getAbsolutePath());
		result.setDiskType(imageType);
		return result;
	}

	private byte[] getData(int size) {
		var data = new byte[size];
		for (int i=0; i<size; i++) {
			data[i] = (byte) ~i;
		}
		return data;
	}

}
