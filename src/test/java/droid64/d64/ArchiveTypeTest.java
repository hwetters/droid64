package droid64.d64;

import org.junit.Assert;
import org.junit.Test;

public class ArchiveTypeTest {

	@Test
	public void testMatch() {
		Assert.assertTrue(Archive.Type.ZIP.match("games.zip"));
		Assert.assertTrue(Archive.Type.RAR.match("GAMES.RAR"));
		Assert.assertTrue(Archive.Type.LHA.match("asmone.lha"));
		// LZH is the same format as LHA
		Assert.assertTrue(Archive.Type.LHA.match("asmpro117.lzh"));
		Assert.assertTrue(Archive.Type.LHA.match("TOOLS.LZH"));
		Assert.assertFalse(Archive.Type.LHA.match("games.zip"));
		Assert.assertFalse(Archive.Type.ZIP.match("asmpro117.lzh"));
	}
}
