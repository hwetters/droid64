package droid64.gui;

import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import droid64.api.Comparison;
import droid64.api.ListEntry;
import droid64.api.Listing;

public class ComparePanelTest {

	private static ListEntry file(String name, String type, String md5) {
		return new ListEntry(name, type, 1L, 1, null, false, md5);
	}

	private static Listing listing(String type, ListEntry... files) {
		return new Listing("disk." + type.toLowerCase(), "", "DISK", type, 174848L, "01 2A", Listing.Capabilities.FULL, List.of(files));
	}

	/** A row for each entry which differs or is only on one side, and a verdict of how they compare. */
	@Test
	public void testRows() {
		var left = listing("D64", file("SAME", "PRG", "aaaaaaaa11"), file("CHANGED", "PRG", "bbbbbbbb22"), file("LEFT", "SEQ", "cccccccc33"));
		var right = listing("D71", file("SAME", "PRG", "aaaaaaaa11"), file("CHANGED", "USR", "dddddddd44"), file("RIGHT", "PRG", "eeeeeeee55"));
		var panel = new ComparePanel(new Comparison(left, right));
		Assert.assertEquals(3, panel.getRowCount());
		Assert.assertEquals("by their paths", "CHANGED", panel.getValueAt(0, 0));
		Assert.assertEquals("Type, Content", panel.getValueAt(0, 1));
		Assert.assertEquals("PRG 1 bbbbbbbb", panel.getValueAt(0, 2));
		Assert.assertEquals("LEFT", panel.getValueAt(1, 0));
		Assert.assertEquals("Only on the left", panel.getValueAt(1, 1));
		Assert.assertEquals("Only on the right", panel.getValueAt(2, 1));
		Assert.assertEquals("They are of different types, D64 and D71, and 3 entries differ.", panel.getVerdict());

		var identical = new ComparePanel(new Comparison(listing("D64", file("A", "PRG", "aaaaaaaa11")), listing("D64", file("A", "PRG", "aaaaaaaa11"))));
		Assert.assertEquals("They are identical.", identical.getVerdict());
		Assert.assertEquals(0, identical.getRowCount());
		var types = new ComparePanel(new Comparison(listing("D64"), listing("D71")));
		Assert.assertEquals("They are of different types, D64 and D71.", types.getVerdict());

		var entries = new ComparePanel(Comparison.ofEntries(left, left.getFiles().get(0), right, right.getFiles().get(1)));
		Assert.assertEquals("(the entries)", entries.getValueAt(0, 0));
		Assert.assertEquals("Kind of container", ComparePanel.getReasonText("contenttype"));
		Assert.assertEquals("File and container", ComparePanel.getReasonText("container"));
	}
}
