package droid64.gui;

import org.junit.Assert;
import org.junit.Test;

import droid64.d64.DiskImageType;
import droid64.d64.FileType;
import droid64.db.Disk;
import droid64.db.DiskFile;
import droid64.db.SearchResultRow;

public class SearchResultTableModelTest {

	@Test
	public void test() {
		var model = new SearchResultTableModel();
		model.updateDirEntry(row("path1", "disk1", "file1", 101));
		model.updateDirEntry(row("path2", "disk2", "file2", 102));
		Assert.assertEquals("",2, model.getRowCount());
		Assert.assertEquals("",7, model.getColumnCount());
		Assert.assertEquals("","path2", model.getValueAt(1, 0));
		model.getValueAt(1, 1);
		model.getValueAt(1, 2);
		model.getValueAt(1, 3);
		model.getValueAt(1, 4);
		model.getValueAt(1, 5);
		model.getValueAt(1, 6);
		model.getValueAt(-1, -1);
		model.getValueAt(1000, 1);
		Assert.assertEquals("", "Disk", model.getColumnHeader(1));
		model.clear();
	}

	private static SearchResultRow row(String path, String diskName, String fileName, int size) {
		var disk = new Disk();
		disk.setFilePath(path);
		disk.setFileName(diskName);
		disk.setLabel("label");
		disk.setHostName("host");
		disk.setImageType(DiskImageType.UNDEFINED);
		var file = new DiskFile();
		file.setName(fileName);
		file.setFileType(FileType.PRG);
		file.setSize(size);
		return new SearchResultRow(disk, file);
	}

}
