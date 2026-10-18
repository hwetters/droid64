package droid64.gui;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.HardDiskPartition;

public class RenameDiskImagePanelTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private static String names(List<HardDiskPartition> partitions) {
		return partitions.stream().map(HardDiskPartition::toString).collect(Collectors.joining(","));
	}

	@Test
	public void test() {
		var panel = new RenameDiskImagePanel(null);
		Assert.assertTrue("components", panel.getComponentCount() > 0);
	}

	/** Each type of a new image has a card with what can be given for it, and the result has that. */
	@Test
	public void testCards() {
		var panel = new RenameDiskImagePanel(null);
		panel.prepare(null);
		Assert.assertEquals("D64 first", RenameDiskImagePanel.CARD_CBM, panel.getCard());
		Assert.assertEquals(DiskImageType.D64, panel.getResult().getDiskType());
		panel.selectType(DiskImageType.T64);
		Assert.assertEquals(RenameDiskImagePanel.CARD_TAPE, panel.getCard());
		panel.selectType(DiskImageType.D71_CPM);
		Assert.assertEquals(RenameDiskImagePanel.CARD_CPM, panel.getCard());
		Assert.assertEquals("", panel.getResult().getDiskName());
		panel.selectType(DiskImageType.ADF);
		Assert.assertEquals(RenameDiskImagePanel.CARD_ADF, panel.getCard());
		Assert.assertEquals("OFS by default", "DOS0", panel.getResult().getDiskID());
		panel.selectType(DiskImageType.RDSK);
		Assert.assertEquals(RenameDiskImagePanel.CARD_RDSK, panel.getCard());
		var result = panel.getResult();
		Assert.assertEquals(DiskImageType.RDSK, result.getDiskType());
		Assert.assertEquals("DH0:100:DOS1:Workbench", names(result.getPartitions()));
		Assert.assertEquals("Workbench", result.getDiskName());
		Assert.assertNull("only hard disks have partitions", new RenameResult().getPartitions());
	}

	/** Partitions are added from the fields, changed when selected, and removed. Partitions which aren't valid aren't. */
	@Test
	public void testPartitions() {
		var panel = new RenameDiskImagePanel(null);
		panel.prepare(null);
		panel.selectType(DiskImageType.RDSK);
		panel.setPartitionFields("DH1", 400, 3, "Work");
		panel.addPartition();
		Assert.assertEquals("", panel.getPartitionMessage());
		Assert.assertEquals("DH0:100:DOS1:Workbench,DH1:400:DOS3:Work", names(panel.getPartitions()));
		// The fields are then for a third one, named like its drive
		panel.addPartition();
		Assert.assertEquals("DH0:100:DOS1:Workbench,DH1:400:DOS3:Work,DH2:400:DOS3:DH2", names(panel.getPartitions()));

		panel.selectPartitionRow(1);
		panel.setPartitionFields("dh0", 10, 0, "");
		panel.changePartition();
		Assert.assertTrue(panel.getPartitionMessage(), panel.getPartitionMessage().contains("Two partitions"));
		panel.setPartitionFields("Games", 10, 0, "");
		panel.changePartition();
		Assert.assertEquals("DH0:100:DOS1:Workbench,Games:10:DOS0:Games,DH2:400:DOS3:DH2", names(panel.getPartitions()));
		panel.setPartitionFields("Big", 2000, 1, "");
		panel.addPartition();
		Assert.assertTrue("too large", panel.getPartitionMessage().contains("at most 2047 MB"));
		// AmigaDOS would mix up two volumes of the same name
		panel.setPartitionFields("DH3", 1, 1, "games");
		panel.addPartition();
		Assert.assertTrue(panel.getPartitionMessage(), panel.getPartitionMessage().contains("volume name"));
		panel.setPartitionFields("a/b", 1, 1, "");
		panel.addPartition();
		Assert.assertTrue(panel.getPartitionMessage().contains("drive name"));
		Assert.assertEquals(3, panel.getPartitions().size());

		panel.selectPartitionRow(0);
		panel.removePartition();
		Assert.assertEquals("Games:10:DOS0:Games,DH2:400:DOS3:DH2", names(panel.getPartitions()));
		var result = panel.getResult();
		Assert.assertEquals("the first volume", "Games", result.getDiskName());
		Assert.assertEquals("DOS0", result.getDiskID());
		panel.selectPartitionRow(-1);
		Assert.assertFalse("nothing selected", panel.canRemovePartition());
		panel.removePartition();
		Assert.assertEquals("nothing selected", 2, panel.getPartitions().size());

		// A hard disk needs a partition, so the last one stays
		panel.selectPartitionRow(0);
		Assert.assertTrue(panel.canRemovePartition());
		panel.removePartition();
		panel.selectPartitionRow(0);
		Assert.assertFalse("the only partition", panel.canRemovePartition());
		panel.removePartition();
		Assert.assertEquals("DH2:400:DOS3:DH2", names(panel.getPartitions()));
		panel.setPartitionFields("DH3", 1, 1, "");
		panel.addPartition();
		panel.selectPartitionRow(0);
		Assert.assertTrue("two again", panel.canRemovePartition());
	}

	/** An existing image shows its type, name and ID; an Amiga disk its volume, but its file system can't be changed. */
	@Test
	public void testRename() throws Exception {
		var file = new File(tmp.getRoot(), "a.adf");
		droid64.api.Droid64Api.create(DiskImageType.ADF, file.getPath(), "Work", "FFS");
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		var panel = new RenameDiskImagePanel(null);
		panel.prepare(image);
		Assert.assertEquals(RenameDiskImagePanel.CARD_ADF, panel.getCard());
		var result = panel.getResult();
		Assert.assertEquals("Work", result.getDiskName());
		Assert.assertEquals("DOS1", result.getDiskID());
		Assert.assertEquals("not a new image", DiskImageType.UNDEFINED, result.getDiskType());

		var d64 = new File(tmp.getRoot(), "b.d64");
		droid64.api.Droid64Api.create(DiskImageType.D64, d64.getPath(), "GAMES", "AB");
		var cbm = DiskImage.getDiskImage(d64, new StringOutputStream());
		cbm.readBAM();
		panel.prepare(cbm);
		Assert.assertEquals(RenameDiskImagePanel.CARD_CBM, panel.getCard());
		Assert.assertEquals("GAMES", panel.getResult().getDiskName().replace("\u00a0", "").trim());
	}
}
