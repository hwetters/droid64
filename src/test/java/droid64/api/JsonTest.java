package droid64.api;

import org.junit.Assert;
import org.junit.Test;

public class JsonTest {

	/** Names on disks can have any character, also control characters, which JSON strings can't have as they are. */
	@Test
	public void testQuote() {
		Assert.assertEquals("null", Json.quote(null));
		Assert.assertEquals("\"plain\"", Json.quote("plain"));
		Assert.assertEquals("\"a\\\"b\\\\c\"", Json.quote("a\"b\\c"));
		Assert.assertEquals("\"\\n\\r\\t\"", Json.quote("\n\r\t"));
		Assert.assertEquals("\"\\u0000\\u001f\"", Json.quote("\u0000\u001f"));
		Assert.assertEquals("not escaped", "\" π\"", Json.quote(" π"));
	}
}
