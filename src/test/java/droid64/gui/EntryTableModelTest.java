package droid64.gui;

import java.io.RandomAccessFile;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.CbmFile;
import droid64.d64.DirEntry;

public class EntryTableModelTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	/** A file of over 2 GB, like the disk of a virtual machine, has its size, and not a negative one */
	@Test
	public void testLargeLocalFile() throws Exception {
		var file = tmp.newFile("Windows11.vdi");
		long size = 66947383296L;
		try (var raf = new RandomAccessFile(file, "rw")) {
			// A sparse file: it uses no room on the disk
			raf.setLength(size);
		}
		var entry = new DirEntry(file, 1, null);
		Assert.assertEquals(size, entry.getSize());
		Assert.assertEquals(size, entry.getLength());
		Assert.assertEquals(Integer.MAX_VALUE, entry.getBlocks());
		var model = new EntryTableModel();
		model.setMode(EntryTableModel.MODE_LOCAL);
		model.updateDirEntry(entry);
		Assert.assertEquals(Long.valueOf(size), model.getValueAt(0, 2));
	}

	@Test
	public void test() {
		var model = new EntryTableModel();
		model.updateDirEntry(new DirEntry(new CbmFile(), 0, null));
		model.getColumnName(0);
		model.getColumnCount();
		model.getValueAt(0, 0);
		model.getValueAt(0, 1);
		model.getValueAt(0, 2);
		model.getValueAt(0, 3);
		model.getValueAt(0, 4);
		model.getValueAt(0, 5);
		model.getValueAt(0, 6);
		model.getValueAt(0, 7);
		model.getDirEntry(0);
		model.setMode(EntryTableModel.MODE_CPM);
		model.getColumnCount();
		model.getColumnName(0);
		model.getValueAt(0, 0);
		model.setMode(EntryTableModel.MODE_LOCAL);
		model.getColumnCount();
		model.getColumnName(0);
		model.getValueAt(0, 0);
		model.getValueAt(0, 1);
		model.getValueAt(0, 2);
		model.getValueAt(0, 3);
		Assert.assertNotNull("getValueAt",model.getValueAt(0, 4));
		model.setMode(-1);
		model.getTableColumnModel();
		Assert.assertNotEquals("getMode", 0, model.getMode());
		model.clear();
		Assert.assertNull("getDirEntry", model.getDirEntry(0));
	}
}
