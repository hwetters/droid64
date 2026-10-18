package droid64.db;

import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import droid64.d64.DiskImageType;
import droid64.d64.FileType;
import droid64.d64.Utility;

public class DiskDAOImplTest {

	private static final String CLASSNAME = "org.h2.Driver";
	private static final String SQL_FILE = "setup_h2.sql";
	private static final String SQL_URL = "jdbc:h2:mem:test;INIT=RUNSCRIPT FROM '%s';DB_CLOSE_DELAY=-1;TRACE_LEVEL_FILE=4;TRACE_LEVEL_SYSTEM_OUT=3";
	private static final String USER = "unittest";
	private static final String PASSWORD = "secret";
	private static final int MAXROWS = 10;
	private DiskDaoImpl impl = null;

	@Before
	public void setup() throws DatabaseException {
		String sqlFile = null;
		try {
			sqlFile = Paths.get(getClass().getResource(SQL_FILE).toURI()).toString();
		} catch (URISyntaxException e) {
			Assert.fail(e.getMessage());
		}
		Assert.assertNotNull("SQL file is null", sqlFile);		
		String sqlUrl = String.format(SQL_URL,  sqlFile);		
		DaoFactoryImpl.initialize(CLASSNAME, sqlUrl, USER, PASSWORD, MAXROWS, 0);
		impl = new  DiskDaoImpl();
		// The database in memory is kept between tests
		for (var disk : impl.getAllDisks(false).collect(Collectors.toList())) {
			impl.delete(disk);
		}
	}

	@Test
	public void testToString() {
		Assert.assertFalse(new Disk().toString().isEmpty());
		Assert.assertFalse(new DiskFile().toString().isEmpty());
		Assert.assertFalse(new DiskFile().getFileTypeString().isEmpty());
		Assert.assertFalse(new DiskSearchCriteria().toString().isEmpty());
		new Disk().setDiskFiles(new ArrayList<DiskFile>());
	}

	@Test
	public void testSave() throws DatabaseException {
		Assert.assertEquals(0, impl.getAllDisks(false).collect(Collectors.toList()).size());

		Disk disk = createDisk(1L, 3);
		disk.setInsert();
		impl.save(disk);
		Assert.assertEquals(1, impl.getAllDisks(false).collect(Collectors.toList()).size());
		disk.setUpdate();
		impl.save(disk);
		Assert.assertEquals(1, impl.getAllDisks(false).collect(Collectors.toList()).size());
		disk.setDelete();
		impl.save(disk);
		impl.save(null);
	}

	/**
	 * Names stored by versions before 0.98, with \u00a4 for the left arrow and \u00bf for pi, get the names of their
	 * PETSCII bytes. A name which the old way doesn't give from its bytes, like of a CP/M file, is left as it is.
	 */
	@Test
	public void testUpdateOldFileNames() throws DatabaseException {
		var disk = createDisk(0L, 3);
		var petscii = new byte[] { 'C', 'M', 'D', 0x5f, 'M', 'O', 'V', 'E', (byte) 0xff, (byte) 0xa0, (byte) 0xa0, (byte) 0xa0,
				(byte) 0xa0, (byte) 0xa0, (byte) 0xa0, (byte) 0xa0 };
		disk.getDiskFiles().get(0).setName("CMD\u00a4MOVE\u00bf");
		disk.getDiskFiles().get(0).setNameAsBytes(petscii);
		// Not the name of its bytes
		disk.getDiskFiles().get(1).setName("X\u00a4");
		disk.getDiskFiles().get(1).setNameAsBytes(new byte[] { 'X', 'Y' });
		disk.setInsert();
		impl.save(disk);

		Assert.assertEquals("one changed", 1, impl.updateOldFileNames());
		var names = impl.getAllDisks(true).flatMap(d -> d.getDiskFiles().stream()).map(DiskFile::getName).sorted()
				.collect(Collectors.joining(","));
		Assert.assertEquals("names", "CMD_MOVE~,X\u00a4,file002", names);
		Assert.assertEquals("nothing more", 0, impl.updateOldFileNames());
	}

	@Test(expected=NotFoundException.class)
	public void testUpdateFail() throws DatabaseException {
		impl.update(createDisk(99L, 3));
	}

	@Test(expected=NotFoundException.class)
	public void testDeleteFail() throws DatabaseException {
		var disk = new Disk();
		disk.setDiskId(99L);
		impl.delete(disk);
	}

	@Test(expected=NotFoundException.class)
	public void testGetFail() throws DatabaseException {
		impl.getDisk(99L);
	}

	@Test
	public void testSearch() throws DatabaseException {
		var criteria = new DiskSearchCriteria();
		criteria.setDiskFileName("diskfilename");
		criteria.setDiskLabel("label");
		criteria.setDiskPath("/some/path");
		criteria.setFileName("filename");
		criteria.setFileSizeMax(10);
		criteria.setFileSizeMin(1);
		criteria.setFileType(FileType.PRG);
		criteria.setImageType(DiskImageType.D64);
		criteria.setHostName(Utility.getHostName());
		Assert.assertTrue(criteria.hasCriteria());
		Assert.assertEquals(0, impl.search(criteria).collect(Collectors.toList()).size());

		Disk disk = createDisk(1L, 3);
		disk.setInsert();
		impl.save(disk);
		Assert.assertEquals(1, impl.getAllDisks(false).collect(Collectors.toList()).size());

		Assert.assertFalse("tostring:", disk.toString().isEmpty());
		criteria.setDiskFileName(disk.getFileName());
		criteria.setDiskLabel(disk.getLabel());
		criteria.setDiskPath(disk.getFilePath());
		criteria.setFileName(disk.getDiskFiles().get(0).getName());
		criteria.setImageType(disk.getImageType());
		criteria.setHostName(disk.getHostName());
		Assert.assertEquals(1, impl.search(criteria).collect(Collectors.toList()).size());
	}

	/** A disk saved again, after files were added to it: the new files are saved too. */
	@Test
	public void testSaveAgainWithMoreFiles() throws DatabaseException {
		impl.save(createDisk(0L, 3));
		impl.save(createDisk(0L, 5));
		var disks = impl.getAllDisks(true).collect(Collectors.toList());
		Assert.assertEquals(1, disks.size());
		var names = disks.get(0).getDiskFiles().stream().map(DiskFile::getName).collect(Collectors.toList());
		Assert.assertEquals(List.of("file000", "file001", "file002", "file003", "file004"), names);
	}

	/** A disk saved again, after files were deleted from it: only its files are left. */
	@Test
	public void testSaveAgainWithFewerFiles() throws DatabaseException {
		impl.save(createDisk(0L, 4));
		var fewer = createDisk(0L, 2);
		fewer.getDiskFiles().get(1).setName("renamed");
		fewer.getDiskFiles().get(1).setNameAsBytes("renamed".getBytes());
		impl.save(fewer);
		var disk = impl.getAllDisks(true).findFirst().orElseThrow();
		var names = disk.getDiskFiles().stream().map(DiskFile::getName).collect(Collectors.toList());
		Assert.assertEquals(List.of("file000", "renamed"), names);
		// Kept as 16 bytes, like a file name on the disk
		Assert.assertArrayEquals("name bytes", "renamed".getBytes(), java.util.Arrays.copyOf(disk.getDiskFiles().get(1).getNameAsBytes(), 7));
	}

	@Test
	public void testGetDiskAndUpdate() throws DatabaseException {
		impl.save(createDisk(0L, 2));
		var saved = impl.getAllDisks(false).findFirst().orElseThrow();
		Assert.assertEquals("label", saved.getLabel());
		Assert.assertEquals(Integer.valueOf(1), saved.getErrors());
		var byId = impl.getDisk(saved.getDiskId());
		Assert.assertEquals(saved.getFileName(), byId.getFileName());
		byId.setLabel("new label");
		byId.setErrors(null);
		byId.setUpdated(new Date());
		impl.update(byId);
		var updated = impl.getDisk(saved.getDiskId());
		Assert.assertEquals("new label", updated.getLabel());
		Assert.assertNull("no errors", updated.getErrors());
		Assert.assertEquals(DiskImageType.D64, updated.getImageType());
	}

	@Test
	public void testGetDiskByFileName() throws DatabaseException {
		var file = new java.io.File("/some/where/filename");
		var disk = createDisk(0L, 1);
		disk.setFilePath(file.getParentFile().getAbsolutePath());
		impl.save(disk);
		Assert.assertEquals("label", impl.getDiskByFileName(file.getPath()).getLabel());
	}

	@Test
	public void testDelete() throws DatabaseException {
		impl.save(createDisk(0L, 3));
		var disk = impl.getAllDisks(false).findFirst().orElseThrow();
		impl.delete(disk);
		Assert.assertEquals(0, impl.getAllDisks(false).count());
		Assert.assertEquals("its files too", 0, impl.search(new DiskSearchCriteria()).count());
	}

	/** Each criterion on its own finds the disk, and one which doesn't match finds nothing. */
	@Test
	public void testSearchEachCriterion() throws DatabaseException {
		var disk = createDisk(0L, 3);
		disk.setHostName("myhost");
		impl.save(disk);
		var criteria = new DiskSearchCriteria();
		Assert.assertEquals("no criteria: all files", 3, impl.search(criteria).count());
		criteria.setFileName("FILE001");
		Assert.assertEquals("file name, in any case", 1, impl.search(criteria).count());
		criteria = new DiskSearchCriteria();
		criteria.setFileSizeMin(2);
		Assert.assertEquals("size at least 2", 2, impl.search(criteria).count());
		criteria.setFileSizeMax(2);
		Assert.assertEquals("size 2", 1, impl.search(criteria).count());
		criteria = new DiskSearchCriteria();
		criteria.setHostName("MYHOST");
		Assert.assertEquals(3, impl.search(criteria).count());
		criteria.setFileType(FileType.SEQ);
		Assert.assertEquals("no SEQ files", 0, impl.search(criteria).count());
		criteria = new DiskSearchCriteria();
		criteria.setImageType(DiskImageType.D81);
		Assert.assertEquals("not a D81", 0, impl.search(criteria).count());
		var found = impl.search(new DiskSearchCriteria()).findFirst().orElseThrow();
		Assert.assertEquals("filename", found.getFileName());
		Assert.assertEquals("file000", found.getDiskFiles().get(0).getName());
	}

	@Test(expected=DatabaseException.class)
	public void testUpdateNull() throws DatabaseException {
		impl.update(null);
	}

	@Test(expected=DatabaseException.class)
	public void testDeleteNull() throws DatabaseException {
		impl.delete(null);
	}

	@Test(expected=NotFoundException.class)
	public void testGetDiskByFileNameFail() throws DatabaseException {
		impl.getDiskByFileName("filename");
	}

	private Disk createDisk(long diskId, int fileCount) {
		var disk = new Disk();
		disk.setFileName("filename");
		disk.setDiskId(diskId);
		disk.setFilePath("/some/where");
		disk.setWarnings(1);
		disk.setErrors(1);
		disk.setImageType(DiskImageType.D64);
		disk.setUpdated(new Date());
		disk.setLabel("label");

		for (int i=0; i<fileCount; i++) {
			var diskfile = new DiskFile();
			diskfile.setFileId(diskId != 0 ? diskId*1000 + i : 0);
			diskfile.setDiskId(diskId);
			diskfile.setName(String.format("file%03d", i));
			diskfile.setFileType(FileType.PRG);
			diskfile.setSize(i+1);
			disk.getDiskFiles().add(diskfile);
		}
		return disk;
	}
}
