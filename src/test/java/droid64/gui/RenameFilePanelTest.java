package droid64.gui;

import org.junit.Assert;
import org.junit.Test;

import droid64.d64.ADF;
import droid64.d64.AdfFile;
import droid64.d64.CbmException;
import droid64.d64.CbmFile;
import droid64.d64.FileType;

public class RenameFilePanelTest {

	@Test
	public void test() throws CbmException {
		var panel = new RenameFilePanel(null);
		Assert.assertTrue("components", panel.getComponentCount() > 0);
	}

	/** Each kind of entry has a card with what it has: a file type, a disk ID and size, or protection bits. */
	@Test
	public void testCards() throws CbmException {
		var panel = new RenameFilePanel(null);
		panel.prepare("GAME", FileType.PRG, true, false);
		Assert.assertEquals(RenameFilePanel.CARD_CBM, panel.getCard());
		var result = panel.getResult();
		Assert.assertEquals(FileType.PRG, result.getFileType());
		Assert.assertNull("no protection bits", result.getProtection());
		Assert.assertNull("no comment", result.getComment());

		panel.prepare("", FileType.CBM, true, true);
		Assert.assertEquals(RenameFilePanel.CARD_PARTITION, panel.getCard());
		Assert.assertEquals(FileType.CBM, panel.getResult().getFileType());

		panel.prepare("notes.txt", null, false, false);
		Assert.assertEquals("a local file", RenameFilePanel.CARD_NONE, panel.getCard());

		var cbmFile = new CbmFile();
		cbmFile.setName("GAME");
		Assert.assertFalse("not an Amiga file", panel.prepare(cbmFile));
	}

	/**
	 * An Amiga file has its protection bits as boxes: hold, script, pure and archived checked when their bits are
	 * set, and readable, writable, executable and deletable when their bits are clear. A longer name is kept.
	 */
	@Test
	public void testAmigaProtection() throws CbmException {
		var panel = new RenameFilePanel(null);
		var file = new AdfFile();
		file.setName("Startup-Sequence with a long name");
		file.setFileType(FileType.FILE);
		file.setProtection(0x40);
		file.setComment("An old comment");
		Assert.assertTrue(panel.prepare(file));
		Assert.assertEquals(RenameFilePanel.CARD_AMIGA, panel.getCard());
		var result = panel.getResult();
		Assert.assertEquals("unchanged", Integer.valueOf(0x40), result.getProtection());
		Assert.assertEquals("An old comment", result.getComment());
		panel.setComment("A new comment\twith a tab, which the Amiga can't have");
		Assert.assertEquals("A new commentwith a tab, which the Amiga can't have", panel.getResult().getComment());
		panel.setComment("C".repeat(90));
		Assert.assertEquals("at most 79 characters", 79, panel.getResult().getComment().length());
		Assert.assertEquals("an Amiga name up to 30 characters", "Startup-Sequence with a long n", result.getFileName());
		Assert.assertTrue(result.getFileName().length() <= ADF.MAX_NAME_LENGTH);

		panel.setProtectionBox('d', false);
		panel.setProtectionBox('s', false);
		panel.setProtectionBox('a', true);
		Assert.assertEquals("not deletable, archived, no script", Integer.valueOf(0x11), panel.getResult().getProtection());
		Assert.assertEquals("---arwe-", AdfFile.getProtectionString(panel.getResult().getProtection()));

		var partition = new AdfFile();
		partition.setName("DH0");
		Assert.assertTrue(panel.prepare(partition));
		Assert.assertEquals("a partition has no protection bits", RenameFilePanel.CARD_NONE, panel.getCard());
		Assert.assertNull(panel.getResult().getProtection());
	}
}
