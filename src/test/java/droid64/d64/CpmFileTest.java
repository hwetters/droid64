package droid64.d64;

import org.junit.Assert;
import org.junit.Test;

public class CpmFileTest {

	@Test
	public void test() {
		var cpmFile = new CpmFile();
		cpmFile.setFileScratched(true);
		cpmFile.setFileType(FileType.PRG);
		cpmFile.setFileLocked(false);
		cpmFile.setFileClosed(false);
		cpmFile.setTrack(0);
		cpmFile.setSector(0);
		cpmFile.setName("FILENAME.TXT");
		cpmFile.setRelTrack(0);
		cpmFile.setRelSector(0);
		cpmFile.setSizeInBytes(2);
		cpmFile.setSizeInBlocks(1);
		cpmFile.setDirTrack(1);
		cpmFile.setDirSector(1);
		cpmFile.setDirPosition(1);

		cpmFile.addAllocUnit(1);
		Assert.assertEquals(1, cpmFile.getAllocList().size());
		Assert.assertEquals(cpmFile, new CpmFile(cpmFile));
		Assert.assertEquals("FILENAME.TXT", cpmFile.getCpmNameAndExt());
		cpmFile.setCpmName("AAA");
		cpmFile.setCpmNameExt("BBB");
		// Names are shown as stored in the CP/M directory, which is upper case
		Assert.assertEquals("AAA.BBB", cpmFile.getCpmNameAndExt());
		// The same object, through another variable
		var same = cpmFile;
		Assert.assertEquals(same, cpmFile);
		// Equal files have equal hash codes. The value itself depends on the fields, so it isn't fixed.
		Assert.assertEquals(new CpmFile(cpmFile).hashCode(), cpmFile.hashCode());

		cpmFile.setCpmName(" Mixed  ");
		cpmFile.setCpmNameExt("");
		Assert.assertEquals("case kept, spaces trimmed, no extension", "Mixed", cpmFile.getCpmNameAndExt());

		Assert.assertFalse(new CpmFile().toString().isEmpty());
		Assert.assertFalse(new CpmFile().asDirString().isEmpty());
	}

}
